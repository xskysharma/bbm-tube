//! Finding the addresses of servers. Some networks hide YouTube's addresses or give
//! out wrong ones; the lookup is then made over HTTPS (DNS over HTTPS) instead.
use std::collections::HashMap;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::sync::{LazyLock, OnceLock};
use std::time::{Duration, Instant};
use parking_lot::Mutex;
use ureq::config::{Config, IpFamily};
use ureq::http::Uri;
use ureq::unversioned::resolver::{DefaultResolver, ResolvedSocketAddrs, Resolver};
use ureq::unversioned::transport::NextTimeout;

const LOOKUP_TIMEOUT: Duration = Duration::from_secs(8);
const KEEP: Duration = Duration::from_secs(300);

/// Reached by address, so nothing has to be looked up first.
const CLOUDFLARE: &str = "https://1.1.1.1/dns-query";
const GOOGLE: &str = "https://8.8.8.8/resolve";

/// The choices of the "Encrypted DNS" setting.
pub const MODES: [(&str, &str); 5] = [("dns4eu", "DNS4EU Protective"), ("auto", "When needed"), ("cloudflare", "Cloudflare"), ("google", "Google"), ("off", "Off")];

#[derive(Debug, Default)]
pub struct SettingsResolver(DefaultResolver);

impl Resolver for SettingsResolver {
    fn resolve(&self, uri: &Uri, config: &Config, timeout: NextTimeout) -> Result<ResolvedSocketAddrs, ureq::Error> {
        let settings = crate::store::settings_snapshot();
        let host = uri.host().unwrap_or_default().trim_matches(['[', ']']).to_ascii_lowercase();
        // a proxy finds the addresses itself, and local names are no business of a DNS provider
        if crate::store::proxy_setting().is_some() || !is_public_name(&host) || settings.secure_dns == "off" {
            return self.0.resolve(uri, config, timeout);
        }
        let port = uri.port_u16().unwrap_or(if uri.scheme_str() == Some("http") { 80 } else { 443 });
        let providers: &[&str] = match settings.secure_dns.as_str() {
            "cloudflare" => &[CLOUDFLARE],
            "google" => &[GOOGLE],
            "dns4eu" => &[DNS4EU],
            _ => {
                let found = self.0.resolve(uri, config, timeout);
                match &found {
                    Ok(list) if !is_youtube(&host) || !list.iter().any(|a| is_fake(a.ip())) => return found,
                    Err(ureq::Error::Timeout(_)) => return found,
                    _ => &[CLOUDFLARE, GOOGLE],
                }
            }
        };
        let addresses = lookup(&host, config.ip_family(), providers);
        let mut result = self.empty();
        for ip in addresses.into_iter().take(16) {
            result.push(SocketAddr::new(ip, port));
        }
        if result.is_empty() { Err(ureq::Error::HostNotFound) } else { Ok(result) }
    }
}

/// Whether a name can be asked for outside this network.
fn is_public_name(host: &str) -> bool {
    host.contains('.') && host.parse::<IpAddr>().is_err() && ![".local", ".lan", ".home", ".internal", ".localhost", ".home.arpa"].iter().any(|end| host.ends_with(end))
}

fn is_youtube(host: &str) -> bool {
    ["youtube.com", "googlevideo.com", "ytimg.com", "ggpht.com", "googleusercontent.com", "googleapis.com", "youtu.be"]
        .iter()
        .any(|d| host == *d || host.strip_suffix(d).is_some_and(|rest| rest.ends_with('.')))
}

/// An address no public server has: what blocking networks answer with.
fn is_fake(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => v4.is_private() || v4.is_loopback() || v4.is_unspecified() || v4.is_link_local() || v4.is_broadcast() || v4.is_documentation(),
        // fc00::/7 and fe80::/10; IPv4 addresses written as IPv6 count as the former
        IpAddr::V6(v6) => match v6.to_ipv4_mapped() {
            Some(v4) => is_fake(IpAddr::V4(v4)),
            None => v6.is_loopback() || v6.is_unspecified() || v6.segments()[0] & 0xfe00 == 0xfc00 || v6.segments()[0] & 0xffc0 == 0xfe80,
        },
    }
}

fn lookup(host: &str, family: IpFamily, providers: &[&str]) -> Vec<IpAddr> {
    type Known = HashMap<(String, bool, String), (Vec<IpAddr>, Instant)>;
    static KNOWN: LazyLock<Mutex<Known>> = LazyLock::new(Mutex::default);
    let kinds: &[bool] = match family {
        IpFamily::Ipv4Only => &[false],
        IpFamily::Ipv6Only => &[true],
        IpFamily::Any => &[false, true],
    };
    let mut all = Vec::new();
    for &v6 in kinds {
        for provider in providers {
            let key = (host.to_string(), v6, provider.to_string());
            if let Some((ips, since)) = KNOWN.lock().get(&key) {
                if since.elapsed() < KEEP {
                    all.extend(ips);
                    break;
                }
            }
            let Some(ips) = ask(provider, host, v6) else { continue };
            let mut known = KNOWN.lock();
            known.retain(|_, (_, since)| since.elapsed() < KEEP);
            known.insert(key, (ips.clone(), Instant::now()));
            all.extend(ips);
            break;
        }
    }
    all
}

/// None when the provider can't be reached.
fn ask(provider: &str, host: &str, v6: bool) -> Option<Vec<IpAddr>> {
    static AGENT: OnceLock<ureq::Agent> = OnceLock::new();
    let agent = AGENT.get_or_init(|| ureq::Agent::config_builder().timeout_global(Some(LOOKUP_TIMEOUT)).https_only(true).build().new_agent());
    if provider == DNS4EU {
        let mut wire = vec![0u8,0,1,0,0,1,0,0,0,0,0,0];
        for label in host.split('.') {
            if label.is_empty() || label.len() > 63 { return None; }
            wire.push(label.len() as u8);
            wire.extend_from_slice(label.as_bytes());
        }
        let kind = if v6 {28u8} else {1};
        wire.extend_from_slice(&[0,0,kind,0,1]);
        let mut response = agent.post(DNS4EU).header("content-type","application/dns-message")
            .header("accept","application/dns-message").send(wire.as_slice()).ok()?;
        let msg = response.body_mut().with_config().limit(65535).read_to_vec().ok()?;
        return parse_eu(&msg, &wire, kind);
    }
    let answer: serde_json::Value = agent
        .get(provider)
        .query("name", host)
        .query("type", if v6 { "AAAA" } else { "A" })
        .header("accept", "application/dns-json")
        .call()
        .ok()?
        .body_mut()
        .read_json()
        .ok()?;
    Some(addresses(&answer, v6))
}

fn addresses(answer: &serde_json::Value, v6: bool) -> Vec<IpAddr> {
    let wanted = if v6 { 28 } else { 1 };
    answer["Answer"]
        .as_array()
        .into_iter()
        .flatten()
        .filter(|a| a["type"].as_u64() == Some(wanted))
        .filter_map(|a| a["data"].as_str()?.parse().ok())
        .filter(|ip| *ip != IpAddr::V4(Ipv4Addr::UNSPECIFIED))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_the_addresses_of_an_answer() {
        let answer = serde_json::json!({"Status": 0, "Answer": [
            {"name": "www.youtube.com", "type": 5, "TTL": 300, "data": "youtube-ui.l.google.com."},
            {"name": "youtube-ui.l.google.com", "type": 1, "TTL": 300, "data": "142.250.74.14"},
            {"name": "youtube-ui.l.google.com", "type": 28, "TTL": 300, "data": "2a00:1450:400f:80d::200e"}]});
        assert_eq!(addresses(&answer, false), ["142.250.74.14".parse::<IpAddr>().unwrap()]);
        assert_eq!(addresses(&answer, true), ["2a00:1450:400f:80d::200e".parse::<IpAddr>().unwrap()]);
        assert!(addresses(&serde_json::json!({"Status": 3}), false).is_empty());
    }

    #[test]
    fn knows_the_answers_of_blocking_networks() {
        for fake in ["0.0.0.0", "127.0.0.1", "10.10.34.35", "192.168.1.1", "::1", "::", "fe80::1", "::ffff:10.0.0.1"] {
            assert!(is_fake(fake.parse().unwrap()), "{fake}");
        }
        for real in ["142.250.74.14", "2a00:1450:400f:80d::200e"] {
            assert!(!is_fake(real.parse().unwrap()), "{real}");
        }
    }

    #[test]
    fn asks_only_for_public_names() {
        assert!(is_public_name("www.youtube.com"));
        for name in ["localhost", "nas.local", "router.lan", "127.0.0.1", "::1"] {
            assert!(!is_public_name(name), "{name}");
        }
        assert!(is_youtube("rr1---sn-x.googlevideo.com") && is_youtube("youtube.com") && !is_youtube("notyoutube.com"));
    }

    #[test]
    #[ignore = "asks the real DNS providers"]
    fn finds_youtube() {
        for provider in [CLOUDFLARE, GOOGLE] {
            assert!(!ask(provider, "www.youtube.com", false).expect(provider).is_empty());
        }
    }
}

const DNS4EU: &str = "https://protective.joindns4.eu/dns-query";

// DNS4EU uses RFC 8484 wire format. Skip compressed names without chasing pointers.
fn parse_eu(msg: &[u8], query: &[u8], kind: u8) -> Option<Vec<IpAddr>> {
    if msg.len() < query.len() || query.len()<12 || msg[..2]!=query[..2] ||
       msg[2]&0xfa != 0x80 || msg[3]&15 != 0 || msg[4..6]!=[0,1] ||
       msg[12..query.len()]!=query[12..] {return None;}
    let mut at=query.len();
    let mut result=Vec::new();
    for _ in 0..u16::from_be_bytes([msg[6],msg[7]]) {
        loop {
            let len=*msg.get(at)?; at+=1;
            if len==0 {break;}
            if len>=192 { at+=1; break; }
            if len>63 {return None;}
            at+=len as usize;
        }
        let rr=msg.get(at..at+10)?;
        at+=10;
        let len=u16::from_be_bytes([rr[8],rr[9]]) as usize;
        let bytes=msg.get(at..at+len)?;
        at+=len;
        if rr[..4]!=[0,kind,0,1] {continue;}
        let ip=match (kind,len) {
            (1,4)=>IpAddr::from(<[u8;4]>::try_from(bytes).ok()?),
            (28,16)=>IpAddr::from(<[u8;16]>::try_from(bytes).ok()?),
            _=>continue
        };
        if !is_fake(ip) {result.push(ip);}
    }
    Some(result)
}
#[test]
fn dns4eu_reply() {
    let q=[0,0,1,0,0,1,0,0,0,0,0,0,1,97,0,0,1,0,1];
    let mut m=q.to_vec(); m[2]=129; m[7]=1;
    m.extend_from_slice(&[192,12,0,1,0,1,0,0,0,20,0,4,1,1,1,1]);
    assert_eq!(parse_eu(&m,&q,1).unwrap().len(),1);
    m.pop(); assert!(parse_eu(&m,&q,1).is_none());
}
