//! Moves subscriptions between two devices on the same network, without an account or a server.
//!
//! One device shows a code: its address on the network and a key made for this once. The other one
//! scans or types it, connects, and both sides encrypt everything with that key (AES-256-GCM), so
//! nobody else on the network can read or change it. Channels are only ever added. The Android app
//! speaks the same: app/src/main/java/com/streamtube/app/data/transfer/Transfer.kt.
use crate::store::Subscription;
use anyhow::{Context as _, Result, anyhow, ensure};
use ring::aead::{AES_256_GCM, Aad, LessSafeKey, Nonce, UnboundKey};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::io::{Read, Write};
use std::net::{Ipv4Addr, SocketAddr, TcpListener, TcpStream, UdpSocket};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::time::{Duration, Instant};

pub const LINK: &str = "streamtube://pair/";
const LETTERS: &[u8; 32] = b"0123456789ABCDEFGHJKMNPQRSTVWXYZ";
const KEY_BYTES: usize = 10;
const MAX_BYTES: usize = 4 * 1024 * 1024;
const MOST: usize = 10_000;
const GUEST: &str = "guest";
const HOST: &str = "host";

/// What the QR code holds: 4 bytes of address, 2 of port and 10 of key, as 26 letters that can also be typed.
#[derive(Clone, Debug, PartialEq)]
pub struct Code {
    pub address: Ipv4Addr,
    pub port: u16,
    pub key: [u8; KEY_BYTES],
}

impl Code {
    pub fn text(&self) -> String {
        let mut b = self.address.octets().to_vec();
        b.extend(self.port.to_be_bytes());
        b.extend(self.key);
        let (mut out, mut held, mut bits) = (String::new(), 0u32, 0);
        for x in b {
            held = (held << 8) | x as u32;
            bits += 8;
            while bits >= 5 {
                out.push(LETTERS[(held >> (bits - 5)) as usize & 31] as char);
                bits -= 5;
            }
            held &= (1 << bits) - 1;
        }
        if bits > 0 {
            out.push(LETTERS[(held << (5 - bits)) as usize & 31] as char);
        }
        out
    }

    pub fn link(&self) -> String {
        format!("{LINK}{}", self.text())
    }

    /// In groups, for reading it out or typing it.
    pub fn typed(&self) -> String {
        self.text().as_bytes().chunks(4).map(|c| String::from_utf8_lossy(c).into_owned()).collect::<Vec<_>>().join(" ")
    }

    /// Reads a link or typed letters; None when it is something else, or points outside the home network.
    pub fn read(text: &str) -> Option<Self> {
        Self::parse(text).filter(|c| (c.address.is_private() || c.address.is_link_local()) && c.port >= 1024)
    }

    fn parse(text: &str) -> Option<Self> {
        let text = text.trim();
        let text = match text.get(..LINK.len()) {
            Some(head) if head.eq_ignore_ascii_case(LINK) => &text[LINK.len()..],
            _ => text,
        };
        let (mut out, mut held, mut bits) = (Vec::new(), 0u32, 0);
        for ch in text.chars().map(|c| c.to_ascii_uppercase()).filter(|c| !matches!(c, ' ' | '-')) {
            let ch = match ch {
                'O' => '0',
                'I' | 'L' => '1',
                c => c,
            };
            let v = LETTERS.iter().position(|l| *l as char == ch)? as u32;
            held = (held << 5) | v;
            bits += 5;
            if bits >= 8 {
                out.push((held >> (bits - 8)) as u8);
                bits -= 8;
                held &= (1 << bits) - 1;
            }
            if out.len() > 6 + KEY_BYTES {
                return None;
            }
        }
        (out.len() == 6 + KEY_BYTES).then(|| Self {
            address: Ipv4Addr::new(out[0], out[1], out[2], out[3]),
            port: u16::from_be_bytes([out[4], out[5]]),
            key: out[6..].try_into().unwrap(),
        })
    }
}

#[derive(Serialize, Deserialize)]
struct SentChannel {
    id: String,
    #[serde(default)]
    name: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    avatar: Option<String>,
    /// Seconds since 1970
    #[serde(default)]
    at: i64,
}

#[derive(Default, Serialize, Deserialize)]
struct Message {
    /// "hello", "add" or "took" from the device that scanned; "ok" in every answer
    op: String,
    #[serde(default)]
    name: String,
    #[serde(default)]
    tv: bool,
    #[serde(default)]
    subs: Vec<SentChannel>,
    #[serde(default)]
    added: usize,
}

struct Wire(LessSafeKey);

impl Wire {
    fn new(key: &[u8; KEY_BYTES]) -> Self {
        let secret = Sha256::new().chain_update(b"bbm-tube transfer 1").chain_update(key).finalize();
        Self(LessSafeKey::new(UnboundKey::new(&AES_256_GCM, &secret).expect("a key of 32 bytes")))
    }

    fn lock(&self, plain: &[u8], from: &str, nonce: [u8; 12]) -> Vec<u8> {
        let mut b = plain.to_vec();
        self.0.seal_in_place_append_tag(Nonce::assume_unique_for_key(nonce), Aad::from(from.as_bytes()), &mut b).expect("a short message");
        [nonce.as_slice(), &b].concat()
    }

    fn unlock(&self, sealed: &[u8], from: &str) -> Result<Vec<u8>> {
        ensure!(sealed.len() > 28, "too short");
        let mut b = sealed[12..].to_vec();
        let nonce = Nonce::try_assume_unique_for_key(&sealed[..12]).map_err(|_| anyhow!("no nonce"))?;
        let n = self.0.open_in_place(nonce, Aad::from(from.as_bytes()), &mut b).map_err(|_| anyhow!("wrong code"))?.len();
        b.truncate(n);
        Ok(b)
    }

    fn send(&self, to: &mut TcpStream, m: &Message, from: &str) -> Result<()> {
        let b = self.lock(&serde_json::to_vec(m)?, from, rand::random());
        to.write_all(&[(b.len() as u32).to_be_bytes().as_slice(), &b].concat())?;
        Ok(to.flush()?)
    }

    fn receive(&self, socket: &mut TcpStream, from: &str, within: Duration) -> Result<Message> {
        let until = Instant::now() + within;
        let mut read = |size: usize| -> Result<Vec<u8>> {
            // Bit by bit: a stranger's large number must not reserve memory for something never sent.
            let (mut out, mut part) = (Vec::new(), [0u8; 16 * 1024]);
            while out.len() < size {
                let left = until.saturating_duration_since(Instant::now());
                ensure!(!left.is_zero(), "too slow");
                socket.set_read_timeout(Some(left))?;
                let most = part.len().min(size - out.len());
                let n = socket.read(&mut part[..most])?;
                ensure!(n > 0, "the connection ended");
                out.extend_from_slice(&part[..n]);
            }
            Ok(out)
        };
        let size = u32::from_be_bytes(read(4)?.try_into().unwrap()) as usize;
        ensure!((29..=MAX_BYTES).contains(&size), "not a BBM-Tube device");
        Ok(serde_json::from_slice(&self.unlock(&read(size)?, from)?)?)
    }
}

fn is_channel(id: &str) -> bool {
    id.len() == 24 && id.starts_with("UC") && id.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'_' || c == b'-')
}

fn pack(subs: &[Subscription]) -> Vec<SentChannel> {
    subs.iter().filter(|s| is_channel(&s.channel_id)).take(MOST).map(|s| SentChannel { id: s.channel_id.clone(), name: s.name.clone(), avatar: s.avatar.clone(), at: s.added_at }).collect()
}

fn from_youtube(picture: &str) -> bool {
    picture.len() < 500
        && url::Url::parse(picture).is_ok_and(|u| {
            u.scheme() == "https" && u.host_str().is_some_and(|h| [".ggpht.com", ".googleusercontent.com", ".ytimg.com"].iter().any(|d| h.ends_with(d)))
        })
}

fn clean(name: &str, most: usize) -> String {
    name.chars().filter(|c| !c.is_control()).collect::<String>().trim().chars().take(most).collect()
}

fn device(name: &str) -> String {
    let name = clean(name, 40);
    if name.is_empty() { "The other device".into() } else { name }
}

/// Only what is really a channel gets in, with a picture only from YouTube's own servers.
fn unpack(sent: Vec<SentChannel>, now: i64) -> Vec<Subscription> {
    let mut seen = HashSet::new();
    sent.into_iter()
        .take(MOST)
        .filter(|c| is_channel(&c.id) && seen.insert(c.id.clone()))
        .map(|c| {
            let name = clean(&c.name, 200);
            Subscription {
                name: if name.is_empty() { c.id.clone() } else { name },
                avatar: c.avatar.filter(|a| from_youtube(a)),
                added_at: if c.at > 0 { c.at.min(now) } else { now },
                channel_id: c.id,
            }
        })
        .collect()
}

/// The channels of `a` that are not in `b`.
pub fn missing(a: &[Subscription], b: &[Subscription]) -> Vec<Subscription> {
    let have: HashSet<&str> = b.iter().map(|s| s.channel_id.as_str()).collect();
    a.iter().filter(|s| !have.contains(s.channel_id.as_str())).cloned().collect()
}

/// What the other device did, for the window that shows the code.
#[derive(Clone, Debug, PartialEq)]
pub enum Event {
    Joined(String),
    Received(String, usize),
    Given(String, usize),
}

type Mine = Arc<dyn Fn() -> Vec<Subscription> + Send + Sync>;
type Add = Arc<dyn Fn(Vec<Subscription>) -> usize + Send + Sync>;

/// The device that shows the code. It listens only while this is kept.
pub struct Host {
    pub code: Code,
    pub events: std::sync::mpsc::Receiver<Event>,
    stopped: Arc<AtomicBool>,
}

impl Drop for Host {
    fn drop(&mut self) {
        self.stopped.store(true, Ordering::Relaxed);
    }
}

impl Host {
    pub fn start(address: Ipv4Addr, name: String, mine: Mine, add: Add) -> Result<Self> {
        let listener = TcpListener::bind((address, 0))?;
        listener.set_nonblocking(true)?;
        let code = Code { address, port: listener.local_addr()?.port(), key: rand::random() };
        let stopped = Arc::new(AtomicBool::new(false));
        let (send, events) = std::sync::mpsc::channel();
        let (off, wire) = (stopped.clone(), Arc::new(Wire::new(&code.key)));
        std::thread::Builder::new().name("transfer".into()).spawn(move || {
            let busy = Arc::new(AtomicUsize::new(0));
            while !off.load(Ordering::Relaxed) {
                let Ok((mut socket, _)) = listener.accept() else {
                    std::thread::sleep(Duration::from_millis(80));
                    continue;
                };
                if busy.load(Ordering::Relaxed) >= 4 {
                    continue;
                }
                busy.fetch_add(1, Ordering::Relaxed);
                let (busy, wire, mine, add, name, send) = (busy.clone(), wire.clone(), mine.clone(), add.clone(), name.clone(), send.clone());
                std::thread::spawn(move || {
                    // A failure here is another app knocking, or the wrong code.
                    if let Ok(event) = answer(&mut socket, &wire, &name, &mine, &add) {
                        let _ = send.send(event);
                    }
                    busy.fetch_sub(1, Ordering::Relaxed);
                });
            }
        })?;
        Ok(Self { code, events, stopped })
    }
}

fn answer(socket: &mut TcpStream, wire: &Wire, name: &str, mine: &Mine, add: &Add) -> Result<Event> {
    socket.set_nonblocking(false)?;
    socket.set_write_timeout(Some(Duration::from_secs(10)))?;
    let m = wire.receive(socket, GUEST, Duration::from_secs(10))?;
    let who = device(&m.name);
    let mut reply = Message { op: "ok".into(), name: name.into(), ..Default::default() };
    let event = match m.op.as_str() {
        "hello" => {
            reply.subs = pack(&mine());
            Event::Joined(who)
        }
        "add" => {
            reply.added = add(unpack(m.subs, crate::api::json::now()));
            Event::Received(who, reply.added)
        }
        "took" => Event::Given(who, m.added.min(100_000)),
        _ => return Err(anyhow!("unknown request")),
    };
    wire.send(socket, &reply, HOST)?;
    Ok(event)
}

/// What was found at the other end of a code.
#[derive(Clone)]
pub struct Peer {
    pub name: String,
    pub tv: bool,
    pub subs: Vec<Subscription>,
}

/// The device that typed the code.
#[derive(Clone)]
pub struct Guest {
    pub code: Code,
    pub name: String,
}

impl Guest {
    fn ask(&self, m: Message) -> Result<Message> {
        let wire = Wire::new(&self.code.key);
        let mut s = TcpStream::connect_timeout(&SocketAddr::from((self.code.address, self.code.port)), Duration::from_secs(6)).context("no connection")?;
        s.set_write_timeout(Some(Duration::from_secs(10)))?;
        wire.send(&mut s, &m, GUEST)?;
        wire.receive(&mut s, HOST, Duration::from_secs(15))
    }

    pub fn hello(&self) -> Result<Peer> {
        let m = self.ask(Message { op: "hello".into(), name: self.name.clone(), ..Default::default() })?;
        Ok(Peer { name: device(&m.name), tv: m.tv, subs: unpack(m.subs, crate::api::json::now()) })
    }

    pub fn give(&self, subs: &[Subscription]) -> Result<usize> {
        Ok(self.ask(Message { op: "add".into(), name: self.name.clone(), subs: pack(subs), ..Default::default() })?.added)
    }

    pub fn took(&self, added: usize) -> Result<()> {
        self.ask(Message { op: "took".into(), name: self.name.clone(), added, ..Default::default() }).map(|_| ())
    }
}

/// The address others at home reach this computer at: that of the way to the internet, unless it is
/// a VPN's; then the first real network card's.
pub fn home_address() -> Option<Ipv4Addr> {
    let cards: Vec<(String, Ipv4Addr)> = if_addrs::get_if_addrs()
        .ok()?
        .into_iter()
        .filter(|i| i.is_oper_up() && !i.is_p2p() && !i.is_loopback())
        .filter(|i| {
            // Networks that only exist inside this computer
            let n = i.name.to_lowercase();
            !["docker", "br-", "veth", "virbr", "vmnet", "vethernet", "virtualbox", "vmware", "tun", "tap", "wg", "tailscale", "zt"].iter().any(|v| n.starts_with(v) || (v.len() > 4 && n.contains(v)))
        })
        .filter_map(|i| match i.ip() {
            std::net::IpAddr::V4(ip) if ip.is_private() => Some((i.name, ip)),
            _ => None,
        })
        .collect();
    // Nothing is sent: this only asks the system which way it would go.
    let main = UdpSocket::bind("0.0.0.0:0").and_then(|s| s.connect("192.0.2.1:9").and_then(|_| s.local_addr())).ok().map(|a| a.ip());
    cards.iter().find(|(_, ip)| Some(std::net::IpAddr::V4(*ip)) == main).or(cards.first()).map(|(_, ip)| *ip)
}

pub fn computer_name() -> String {
    let name = std::env::var("COMPUTERNAME").ok().or_else(|| std::fs::read_to_string("/etc/hostname").ok()).unwrap_or_default();
    let name = clean(&name, 40);
    if !name.is_empty() { name } else if cfg!(windows) { "Windows PC".into() } else { "Linux PC".into() }
}

/// Where the window for it stands.
#[derive(Default)]
pub enum Phase {
    #[default]
    Waiting,
    Connecting,
    Found(Guest, Peer),
    Moving,
    Done { name: String, came: usize, went: usize },
    Failed(String),
}

#[derive(Default)]
pub struct State {
    pub host: Option<Host>,
    pub news: Option<Event>,
    pub phase: Phase,
    /// Counts the windows opened, so an old one's answer is left alone
    pub round: u64,
}

#[cfg(test)]
mod tests {
    use super::*;
    use parking_lot::Mutex;

    fn channel(n: usize) -> Subscription {
        Subscription { channel_id: format!("UC{n:a>22}"), name: format!("Channel {n}"), avatar: None, added_at: 1_700_000_000 + n as i64 }
    }

    fn host(list: &Arc<Mutex<Vec<Subscription>>>) -> Host {
        let (a, b) = (list.clone(), list.clone());
        Host::start(
            Ipv4Addr::LOCALHOST,
            "Desk".into(),
            Arc::new(move || a.lock().clone()),
            Arc::new(move |new| {
                let mut l = b.lock();
                let new = missing(&new, &l);
                l.extend(new.iter().cloned());
                new.len()
            }),
        )
        .unwrap()
    }

    #[test]
    fn channels_move_both_ways() {
        let list = Arc::new(Mutex::new(vec![channel(1), channel(2)]));
        let h = host(&list);
        let guest = Guest { code: Code::parse(&h.code.link()).unwrap(), name: "Phone".into() };
        let peer = guest.hello().unwrap();
        assert_eq!((peer.name.as_str(), &peer.subs), ("Desk", &vec![channel(1), channel(2)]));
        assert_eq!(guest.give(&[channel(2), channel(3)]).unwrap(), 1);
        guest.took(1).unwrap();
        assert_eq!(list.lock().len(), 3);
        let events: Vec<_> = (0..3).map(|_| h.events.recv_timeout(Duration::from_secs(5)).unwrap()).collect();
        assert_eq!(events, [Event::Joined("Phone".into()), Event::Received("Phone".into(), 1), Event::Given("Phone".into(), 1)]);
    }

    #[test]
    fn a_stranger_gets_nothing() {
        let list = Arc::new(Mutex::new(vec![channel(1)]));
        let h = host(&list);
        let mut code = h.code.clone();
        code.key[0] ^= 1;
        assert!(Guest { code, name: "X".into() }.give(&[channel(9)]).is_err());
        assert_eq!(list.lock().len(), 1);
        assert!(Guest { code: h.code.clone(), name: "Phone".into() }.hello().is_ok());
    }

    /// The Android app has the same numbers in its own test: TransferTest.kt.
    #[test]
    fn code_and_lock_are_the_same_as_on_android() {
        let code = Code { address: Ipv4Addr::new(192, 168, 1, 20), port: 40123, key: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10] };
        assert_eq!(code.text(), "R2M0254WQC0G40R40M30E20918");
        assert_eq!(Code::read(&code.typed().to_lowercase()), Some(code.clone()));
        let sealed = Wire::new(&code.key).lock(b"hello", GUEST, [0; 12]);
        assert_eq!(sealed.iter().map(|b| format!("{b:02x}")).collect::<String>(), "000000000000000000000000881106fd215e5eb78249aece9052b6e4579757a9c5");
        assert_eq!(Wire::new(&code.key).unlock(&sealed, GUEST).unwrap(), b"hello");
        assert!(Wire::new(&code.key).unlock(&sealed, HOST).is_err());
    }

    #[test]
    fn only_codes_from_home_are_read() {
        let at = |a| Code { address: a, port: 40123, key: [7; 10] }.link();
        assert!(Code::read(&at(Ipv4Addr::new(10, 0, 0, 2))).is_some());
        assert!(Code::read(&at(Ipv4Addr::new(8, 8, 8, 8))).is_none());
        assert!(Code::read(&at(Ipv4Addr::LOCALHOST)).is_none());
        assert!(Code::read("https://example.com").is_none() && Code::read("").is_none() && Code::read("ééééééééééééééééé").is_none());
    }

    #[test]
    fn only_real_channels_get_in() {
        let sent = |id: &str, avatar: &str| SentChannel { id: id.into(), name: "A\0\nB".into(), avatar: Some(avatar.into()), at: i64::MAX };
        let id = channel(1).channel_id;
        let got = unpack(vec![sent("../x", ""), sent(&id, "https://evil.example/yt3.ggpht.com/"), sent(&id, ""), sent(&channel(2).channel_id, "https://yt3.ggpht.com/a")], 50);
        assert_eq!(got.len(), 2);
        assert_eq!((got[0].name.as_str(), &got[0].avatar, got[0].added_at), ("AB", &None, 50));
        assert_eq!(got[1].avatar.as_deref(), Some("https://yt3.ggpht.com/a"));
    }
}
