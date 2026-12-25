//! Voice search. Everything happens on this computer: a small recogniser (sherpa-onnx with
//! OpenAI's Whisper) is fetched once, and it runs only for the moment after someone has
//! spoken. Between two uses there is no process, no memory in use and no open microphone.

use std::io::Read;
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
use std::time::{Duration, Instant};

use anyhow::{Context as _, Result, anyhow, bail};
use parking_lot::Mutex;

const RATE: usize = 16_000;
/// 50 ms of sound.
const FRAME: usize = RATE / 20;

/// What the voice window shows.
#[derive(Clone, PartialEq, Debug)]
pub enum State {
    /// the recogniser isn't here yet
    Setup,
    Fetching(u32),
    Listening,
    Thinking,
    /// what was said, not yet acted on
    Heard(String),
    /// no words
    Nothing,
    Failed(String),
}

static STATE: Mutex<State> = Mutex::new(State::Setup);
/// Counts up with each start and each cancel; work of an older number stops.
static TURN: AtomicU64 = AtomicU64::new(0);
static FINISH: AtomicBool = AtomicBool::new(false);
static FETCHING: AtomicBool = AtomicBool::new(false);
/// Loudness of the last frames, 0 to 1000, for the moving bars.
pub const BARS: usize = 24;
static LEVELS: [AtomicU32; BARS] = [const { AtomicU32::new(0) }; BARS];
static AT: AtomicU64 = AtomicU64::new(0);

pub fn state() -> State {
    STATE.lock().clone()
}

fn set(turn: u64, state: State) {
    if TURN.load(Ordering::SeqCst) == turn {
        *STATE.lock() = state;
    }
}

/// The last loudnesses, oldest first, 0 to 1.
pub fn levels() -> [f32; BARS] {
    let at = AT.load(Ordering::Relaxed) as usize;
    std::array::from_fn(|i| LEVELS[(at + i) % BARS].load(Ordering::Relaxed) as f32 / 1000.)
}

fn push_level(level: f32) {
    let at = AT.fetch_add(1, Ordering::Relaxed) as usize;
    LEVELS[at % BARS].store((level.clamp(0., 1.) * 1000.) as u32, Ordering::Relaxed);
}

// ───────────────────────── the recogniser's files ─────────────────────────

struct Part {
    url: &'static str,
    sha256: &'static str,
    size: u64,
}

const MODEL: Part = Part {
    url: "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
    sha256: "911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de",
    size: 207_557_382,
};

#[cfg(all(target_os = "windows", target_arch = "aarch64"))]
const ENGINE: Option<[Part; 2]> = Some([
    Part { url: "https://files.pythonhosted.org/packages/39/02/8d29ce9cc0fe1946198fe92bb2a49ce74958e8bb47ec8f1a9205bf0c8cbc/sherpa_onnx_bin-2.0.4-py3-none-win_arm64.whl", sha256: "39e09427a7c6d46f106fc67ec92381a6fec620d6b564151f680646ffb23f5923", size: 26_779_756 },
    Part { url: "https://files.pythonhosted.org/packages/3c/de/545af9003993f8e0ba6b282c35dfe3c239e9527a8641ee48c0a28ac8da17/sherpa_onnx_core-2.0.4-py3-none-win_arm64.whl", sha256: "426811f4dccde002b962a422e4baa77e17f4089f3eac018621fc0d8701244d43", size: 17_480_540 },
]);
#[cfg(all(target_os = "windows", target_arch = "x86_64"))]
const ENGINE: Option<[Part; 2]> = Some([
    Part { url: "https://files.pythonhosted.org/packages/5e/bf/f3b28c07d853841d163e5e9a4b4b8fbdf12fae46ac27709b1830ad52ab0b/sherpa_onnx_bin-2.0.4-py3-none-win_amd64.whl", sha256: "9e5f3b53046bcc065a6ea8bd8624b754515b2b7a43c94c66616df0c15488ba3d", size: 28_743_711 },
    Part { url: "https://files.pythonhosted.org/packages/17/1c/c257f40d17c228c627961f7d65fbb2aa4397c7393cb6779b99eeb32f9947/sherpa_onnx_core-2.0.4-py3-none-win_amd64.whl", sha256: "c4ae7a06bedc35b52f1278c2dbddd5d33758ae0573a11357bcf87577c8502574", size: 18_346_926 },
]);
#[cfg(all(target_os = "linux", target_arch = "x86_64"))]
const ENGINE: Option<[Part; 2]> = Some([
    Part { url: "https://files.pythonhosted.org/packages/5f/40/d38c70d2564bc5b272c615e4d5bb1de6b14870ec7833ea5b4cfcf3f0ae69/sherpa_onnx_bin-2.0.4-py3-none-manylinux2014_x86_64.whl", sha256: "6d833cf1226f5686b4a885eb22c774b9ed2c5b708b37cc02fb0e8f6e4219de0e", size: 36_862_472 },
    Part { url: "https://files.pythonhosted.org/packages/eb/49/72fc824414b42d3f0729f9b6ed7f43c1c506b085b0f927f6217ebcbe6c02/sherpa_onnx_core-2.0.4-py3-none-manylinux2014_x86_64.whl", sha256: "085a997fd0d12f1b0dcc98c72dfeed8127be31d88399fb28122c524cb4585698", size: 11_797_675 },
]);
#[cfg(not(any(target_os = "windows", all(target_os = "linux", target_arch = "x86_64"))))]
const ENGINE: Option<[Part; 2]> = None;

const PROGRAM: &str = if cfg!(windows) { "sherpa-onnx-offline.exe" } else { "sherpa-onnx-offline" };
const LIBRARY: &str = if cfg!(windows) { "onnxruntime.dll" } else { "libonnxruntime.so" };
const ENCODER: &str = "base-encoder.int8.onnx";
const DECODER: &str = "base-decoder.int8.onnx";
const TOKENS: &str = "base-tokens.txt";

/// About how much is fetched, and how much stays on the disk, in MB.
pub const FETCH_MB: u64 = 250;
pub const DISK_MB: u64 = 190;

fn dir() -> PathBuf {
    crate::store::data_dir().join("voice")
}

pub fn ready() -> bool {
    dir().join(TOKENS).is_file() // the folder is put in place whole
}

pub fn remove() {
    TURN.fetch_add(1, Ordering::SeqCst);
    let _ = std::fs::remove_dir_all(dir());
}

/// Fetches and unpacks the recogniser; with [`State::Fetching`] on the way.
fn fetch(turn: u64) -> Result<()> {
    if FETCHING.swap(true, Ordering::SeqCst) {
        bail!("The voice files are already being fetched");
    }
    let new = crate::store::data_dir().join("voice-new");
    let _ = std::fs::remove_dir_all(&new);
    let result = fetch_into(&new, turn).and_then(|()| {
        let _ = std::fs::remove_dir_all(dir());
        std::fs::rename(&new, dir()).context("could not keep the voice files")
    });
    let _ = std::fs::remove_dir_all(&new);
    FETCHING.store(false, Ordering::SeqCst);
    result
}

fn fetch_into(new: &Path, turn: u64) -> Result<()> {
    std::fs::create_dir_all(new)?;
    let Some([program, library]) = ENGINE else { bail!("Voice search isn't available for this system") };
    let all = program.size + library.size + MODEL.size;
    let mut before = 0;
    let archive = new.join("download");
    for (i, part) in [program, library, MODEL].iter().enumerate() {
        {
            let mut file = std::fs::File::create(&archive)?;
            let fetched = crate::api::http::download_to(part.url, &mut file, |done, _| {
                // unpacking takes the last few per cent
                set(turn, State::Fetching(((before + done) * 97 / all).min(97) as u32));
                TURN.load(Ordering::SeqCst) == turn
            });
            if let Err(e) = fetched {
                eprintln!("voice: {e}");
                bail!("The voice files couldn't be fetched. Check your connection and try again.");
            }
        }
        if crate::updater::file_sha256(&archive)? != part.sha256 {
            bail!("The voice files arrived damaged. Try again.");
        }
        let wanted: &[&str] = match i {
            0 => &[PROGRAM],
            1 => &[LIBRARY],
            _ => &[ENCODER, DECODER, TOKENS],
        };
        let found = if i < 2 { unzip(&archive, new, wanted)? } else { untar(&archive, new, wanted)? };
        if found != wanted.len() {
            bail!("The voice files arrived damaged. Try again.");
        }
        before += part.size;
    }
    std::fs::remove_file(&archive)?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        std::fs::set_permissions(new.join(PROGRAM), std::fs::Permissions::from_mode(0o755))?;
    }
    Ok(())
}

/// Takes only the files [wanted] by name; paths inside an archive are never used.
fn unzip(archive: &Path, to: &Path, wanted: &[&str]) -> Result<usize> {
    let mut zip = zip::ZipArchive::new(std::io::BufReader::new(std::fs::File::open(archive)?))?;
    let mut found = 0;
    for name in wanted {
        let Some(i) = (0..zip.len()).find(|i| zip.name_for_index(*i).is_some_and(|n| n.rsplit('/').next() == Some(name))) else { continue };
        std::io::copy(&mut zip.by_index(i)?, &mut std::fs::File::create(to.join(name))?)?;
        found += 1;
    }
    Ok(found)
}

fn untar(archive: &Path, to: &Path, wanted: &[&str]) -> Result<usize> {
    let plain = bzip2::read::BzDecoder::new(std::io::BufReader::with_capacity(1 << 20, std::fs::File::open(archive)?));
    let mut found = 0;
    for entry in tar::Archive::new(plain).entries()? {
        let mut entry = entry?;
        let path = entry.path()?.into_owned();
        let Some(name) = path.file_name().and_then(|n| n.to_str()).and_then(|n| wanted.iter().find(|w| **w == n)) else { continue };
        std::io::copy(&mut entry, &mut std::fs::File::create(to.join(name))?)?;
        found += 1;
        if found == wanted.len() {
            break;
        }
    }
    Ok(found)
}

// ───────────────────────── hearing the end of a sentence ─────────────────────────

/// Finds where speech begins and ends by its loudness against the room's own noise.
struct Ears {
    sound: Vec<i16>,
    /// loudness of the room, learnt while nobody speaks
    room: f32,
    loud: usize,
    quiet: usize,
    began: Option<usize>,
}

#[derive(PartialEq, Debug)]
enum Heard {
    More,
    Sentence,
    Silence,
}

impl Ears {
    fn new() -> Self {
        Self { sound: Vec::with_capacity(RATE * 16), room: 0., loud: 0, quiet: 0, began: None }
    }

    fn frame(&mut self, frame: &[i16]) -> Heard {
        let start = self.sound.len();
        self.sound.extend_from_slice(frame);
        let rms = (frame.iter().map(|s| (*s as f32).powi(2)).sum::<f32>() / frame.len().max(1) as f32).sqrt();
        push_level(((rms.max(1.).log10() - 1.8) / 2.).clamp(0., 1.));
        if self.room == 0. {
            self.room = rms.clamp(20., 600.);
        }
        let speech = rms > (self.room * 2.6).max(160.);
        if !speech {
            // falls quickly to a quieter room, rises slowly
            self.room += (rms - self.room) * if rms < self.room { 0.3 } else { 0.05 };
            self.room = self.room.max(20.);
        }
        if speech {
            self.loud += 1;
            self.quiet = 0;
            if self.loud >= 3 && self.began.is_none() {
                // half a second before it, so that a soft first sound is not cut off
                self.began = Some(start.saturating_sub(RATE / 2 + 2 * FRAME));
            }
        } else {
            self.quiet += 1;
            if self.quiet >= 3 {
                self.loud = 0;
            }
        }
        let length = self.sound.len();
        match self.began {
            None if length > RATE * 7 => Heard::Silence,
            Some(_) if self.quiet >= 20 || length > RATE * 15 => Heard::Sentence,
            _ => Heard::More,
        }
    }

    fn sentence(&self) -> Option<&[i16]> {
        self.began.map(|b| &self.sound[b..])
    }
}

// ───────────────────────── the microphone ─────────────────────────

/// The programs that record on Linux, in the order they are tried: PulseAudio's and
/// PipeWire's shared one, ALSA's, PipeWire's own.
#[cfg(not(windows))]
const RECORDERS: &[(&str, &[&str])] = &[
    ("parec", &["--raw", "--format=s16le", "--rate=16000", "--channels=1", "--latency-msec=50", "--client-name=BBM-Tube"]),
    ("arecord", &["-q", "-t", "raw", "-f", "S16_LE", "-r", "16000", "-c", "1"]),
    ("pw-record", &["--rate=16000", "--channels=1", "--format=s16", "--raw", "-"]),
];

/// Gives the microphone's sound to [each], frame by frame, until that says to stop.
#[cfg(not(windows))]
fn record(mut each: impl FnMut(&[i16]) -> bool) -> Result<()> {
    let mut found = false;
    for (program, args) in RECORDERS {
        let Ok(mut child) = Command::new(program).args(*args).stdin(Stdio::null()).stdout(Stdio::piped()).stderr(Stdio::null()).spawn() else { continue };
        found = true;
        let mut out = child.stdout.take().ok_or_else(|| anyhow!("no sound"))?;
        // read on a thread of its own: a recorder that gives nothing must not hold up a cancel
        let (tx, rx) = std::sync::mpsc::sync_channel::<Vec<i16>>(200);
        std::thread::spawn(move || {
            let mut bytes = [0u8; FRAME * 2];
            while out.read_exact(&mut bytes).is_ok() {
                if tx.send(bytes.chunks_exact(2).map(|b| i16::from_le_bytes([b[0], b[1]])).collect()).is_err() {
                    break;
                }
            }
        });
        let mut any = false;
        let since = Instant::now();
        let ended = loop {
            match rx.recv_timeout(Duration::from_millis(200)) {
                Ok(frame) => {
                    any = true;
                    if !each(&frame) {
                        break true;
                    }
                }
                Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => break false,
                Err(_) if !any && since.elapsed() > Duration::from_secs(4) => break false,
                Err(_) => {
                    if !each(&[]) {
                        break true;
                    }
                }
            }
        };
        let _ = child.kill();
        let _ = child.wait();
        if ended {
            return Ok(());
        }
        if any {
            bail!("The microphone stopped");
        }
    }
    if found { bail!("No microphone was found") } else { bail!("Recording needs the pulseaudio-utils or alsa-utils package") }
}

#[cfg(windows)]
fn record(mut each: impl FnMut(&[i16]) -> bool) -> Result<()> {
    use windows::Win32::Media::Audio::*;
    const BUFFERS: usize = 6;
    const HEADER: u32 = std::mem::size_of::<WAVEHDR>() as u32;

    /// Closes the microphone however this ends; the buffers live longer than it.
    struct Open(HWAVEIN);
    impl Drop for Open {
        fn drop(&mut self) {
            unsafe {
                let _ = waveInReset(self.0);
                let _ = waveInClose(self.0);
            }
        }
    }

    let format = WAVEFORMATEX {
        wFormatTag: WAVE_FORMAT_PCM as u16,
        nChannels: 1,
        nSamplesPerSec: RATE as u32,
        nAvgBytesPerSec: (RATE * 2) as u32,
        nBlockAlign: 2,
        wBitsPerSample: 16,
        cbSize: 0,
    };
    let mut sound = vec![[0i16; FRAME]; BUFFERS];
    let mut headers: Vec<WAVEHDR> = sound
        .iter_mut()
        .map(|b| WAVEHDR { lpData: windows::core::PSTR(b.as_mut_ptr().cast()), dwBufferLength: (FRAME * 2) as u32, ..Default::default() })
        .collect();
    let mut handle = HWAVEIN::default();
    // Windows converts from whatever the microphone gives.
    let opened = unsafe { waveInOpen(Some(&mut handle), WAVE_MAPPER, &format, None, None, MIDI_WAVE_OPEN_TYPE(0)) };
    if opened != 0 {
        bail!("No microphone was found, or Windows doesn't let apps use it (Settings, Privacy, Microphone)");
    }
    let mic = Open(handle);
    unsafe {
        for h in headers.iter_mut() {
            if waveInPrepareHeader(mic.0, h, HEADER) != 0 || waveInAddBuffer(mic.0, h, HEADER) != 0 {
                bail!("The microphone can't be used");
            }
        }
        if waveInStart(mic.0) != 0 {
            bail!("The microphone can't be used");
        }
    }
    let mut next = 0;
    let mut last = Instant::now();
    loop {
        // the driver writes these flags
        let flags = unsafe { std::ptr::read_volatile(&raw const headers[next].dwFlags) };
        if flags & WHDR_DONE == 0 {
            if last.elapsed() > Duration::from_secs(4) {
                bail!("The microphone gives no sound");
            }
            if !each(&[]) {
                return Ok(());
            }
            std::thread::sleep(Duration::from_millis(15));
            continue;
        }
        last = Instant::now();
        let frame = unsafe { std::ptr::read_volatile(&raw const sound[next]) };
        if !each(&frame[..(headers[next].dwBytesRecorded as usize / 2).min(FRAME)]) {
            return Ok(());
        }
        if unsafe { waveInAddBuffer(mic.0, &mut headers[next], HEADER) } != 0 {
            bail!("The microphone stopped");
        }
        next = (next + 1) % BUFFERS;
    }
}

// ───────────────────────── from sound to words ─────────────────────────

fn write_wav(path: &Path, sound: &[i16]) -> Result<()> {
    let bytes = (sound.len() * 2) as u32;
    let mut wav = Vec::with_capacity(44 + bytes as usize);
    wav.extend_from_slice(b"RIFF");
    wav.extend_from_slice(&(36 + bytes).to_le_bytes());
    wav.extend_from_slice(b"WAVEfmt ");
    wav.extend_from_slice(&16u32.to_le_bytes());
    wav.extend_from_slice(&1u16.to_le_bytes());
    wav.extend_from_slice(&1u16.to_le_bytes());
    wav.extend_from_slice(&(RATE as u32).to_le_bytes());
    wav.extend_from_slice(&(RATE as u32 * 2).to_le_bytes());
    wav.extend_from_slice(&2u16.to_le_bytes());
    wav.extend_from_slice(&16u16.to_le_bytes());
    wav.extend_from_slice(b"data");
    wav.extend_from_slice(&bytes.to_le_bytes());
    for s in sound {
        wav.extend_from_slice(&s.to_le_bytes());
    }
    std::fs::write(path, wav)?;
    Ok(())
}

/// Runs the recogniser once. It ends with the answer, or when [going] says no.
fn transcribe(sound: &[i16], going: impl Fn() -> bool) -> Result<String> {
    let dir = dir();
    // even speech that is quiet reaches the level the recogniser was taught with
    let peak = sound.iter().map(|s| s.unsigned_abs()).max().unwrap_or(0).max(1) as f32;
    let gain = (26_000. / peak).clamp(1., 12.);
    let louder: Vec<i16> = sound.iter().map(|s| (*s as f32 * gain) as i16).collect();
    let wav = dir.join(format!("said-{}.wav", std::process::id()));
    write_wav(&wav, &louder)?;
    let threads = std::thread::available_parallelism().map_or(2, |n| (n.get() / 2).clamp(1, 4));
    let mut c = Command::new(dir.join(PROGRAM));
    c.arg(format!("--num-threads={threads}"))
        .arg(format!("--whisper-encoder={}", dir.join(ENCODER).display()))
        .arg(format!("--whisper-decoder={}", dir.join(DECODER).display()))
        .arg(format!("--tokens={}", dir.join(TOKENS).display()))
        .arg(&wav)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::null());
    crate::api::streams::hide_window(&mut c);
    let result = (|| {
        let mut child = c.spawn().context("the recogniser doesn't start")?;
        let mut out = child.stdout.take().ok_or_else(|| anyhow!("no answer"))?;
        let reader = std::thread::spawn(move || {
            let mut text = String::new();
            let _ = out.read_to_string(&mut text);
            text
        });
        let since = Instant::now();
        let status = loop {
            if let Some(status) = child.try_wait()? {
                break status;
            }
            if !going() || since.elapsed() > Duration::from_secs(40) {
                let _ = child.kill();
                let _ = child.wait();
                bail!("cancelled");
            }
            std::thread::sleep(Duration::from_millis(15));
        };
        let text = reader.join().unwrap_or_default();
        if !status.success() {
            bail!("The recogniser stopped");
        }
        words(&text).ok_or_else(|| anyhow!("The recogniser gave no answer"))
    })();
    // what was said doesn't stay on the disk
    let _ = std::fs::remove_file(&wav);
    result
}

/// The words in the recogniser's answer, without its notes on sounds: "[Music]", "(laughs)".
fn words(answer: &str) -> Option<String> {
    let text = answer.lines().rev().filter(|l| l.starts_with('{')).find_map(|l| Some(serde_json::from_str::<serde_json::Value>(l).ok()?.get("text")?.as_str()?.to_string()))?;
    let mut depth = 0;
    let kept: String = text
        .chars()
        .filter(|c| {
            match c {
                '[' | '(' => depth += 1,
                ']' | ')' if depth > 0 => {
                    depth -= 1;
                    return false;
                }
                _ => {}
            }
            depth == 0 && !matches!(c, '♪' | '*')
        })
        .collect();
    Some(kept.split_whitespace().collect::<Vec<_>>().join(" "))
}

// ───────────────────────── one turn ─────────────────────────

/// Starts to listen, or fetches the recogniser first when [fetch_first].
pub fn start(fetch_first: bool) {
    let turn = TURN.fetch_add(1, Ordering::SeqCst) + 1;
    FINISH.store(false, Ordering::SeqCst);
    for l in &LEVELS {
        l.store(0, Ordering::Relaxed);
    }
    if !ready() && !fetch_first {
        return set(turn, State::Setup);
    }
    set(turn, if ready() { State::Listening } else { State::Fetching(0) });
    std::thread::spawn(move || {
        let end = turn_of(turn).unwrap_or_else(|e| {
            let text = e.to_string();
            State::Failed(text)
        });
        set(turn, end);
    });
}

fn turn_of(turn: u64) -> Result<State> {
    let going = || TURN.load(Ordering::SeqCst) == turn;
    if !ready() {
        fetch(turn)?;
        set(turn, State::Listening);
    }
    let mut ears = Ears::new();
    record(|frame| {
        if !going() || FINISH.load(Ordering::SeqCst) {
            return false;
        }
        frame.is_empty() || ears.frame(frame) == Heard::More
    })?;
    if !going() {
        bail!("cancelled");
    }
    let Some(sentence) = ears.sentence() else { return Ok(State::Nothing) };
    set(turn, State::Thinking);
    let text = transcribe(sentence, going)?;
    Ok(if text.is_empty() { State::Nothing } else { State::Heard(text) })
}

/// Takes what was said so far.
pub fn finish() {
    FINISH.store(true, Ordering::SeqCst);
}

/// Lets go of the microphone and the recogniser at once.
pub fn cancel() {
    TURN.fetch_add(1, Ordering::SeqCst);
    *STATE.lock() = State::Setup;
}

// ───────────────────────── what was meant ─────────────────────────

#[derive(Clone, Copy, PartialEq, Debug)]
pub enum Page {
    Home,
    Shorts,
    Subscriptions,
    Library,
    History,
    Downloads,
    Settings,
}

#[derive(Clone, PartialEq, Debug)]
pub enum Ask {
    Search(String),
    /// find it and play the first video
    Play(String),
    Open(Page),
    Skip(i32),
    Pause,
    Resume,
    Next,
    Previous,
    Stop,
}

/// The same word but for one letter, as in "download" or a misheard "town loads".
fn near(said: &str, word: &str) -> bool {
    let (a, b): (Vec<char>, Vec<char>) = (said.chars().filter(|c| *c != ' ').collect(), word.chars().filter(|c| *c != ' ').collect());
    let start = a.iter().zip(&b).take_while(|(x, y)| x == y).count();
    let (a, b) = (&a[start..], &b[start..]);
    let end = a.iter().rev().zip(b.iter().rev()).take_while(|(x, y)| x == y).count();
    a.len() - end <= 1 && b.len() - end <= 1
}

/// The controls count only while something is [playing]; otherwise "next" is a search
/// like any other. The Android app has the same words in `VoiceWords.kt`.
pub fn meant(said: &str, playing: bool) -> Option<Ask> {
    let edge = |c: char| c.is_whitespace() || ".,!?\"“”।".contains(c);
    let mut kept = said.trim_matches(edge);
    // politeness around it
    loop {
        let before = kept;
        for start in ["please", "hey", "okay", "ok", "can you", "could you"] {
            if let Some(rest) = strip_start(kept, start) {
                kept = rest.trim_matches(edge);
            }
        }
        for end in [" please", " for me"] {
            let cut = kept.len().saturating_sub(end.len());
            if kept.is_char_boundary(cut) && kept[cut..].eq_ignore_ascii_case(end) {
                kept = kept[..cut].trim_matches(edge);
            }
        }
        if kept == before {
            break;
        }
    }
    if kept.is_empty() {
        return None;
    }
    let plain = kept.split_whitespace().collect::<Vec<_>>().join(" ").to_lowercase();
    if playing {
        match plain.as_str() {
            "pause" | "pause video" | "pause the video" | "pause it" => return Some(Ask::Pause),
            "play" | "resume" | "continue" | "unpause" | "play video" | "play the video" | "continue playing" => return Some(Ask::Resume),
            "next" | "next video" | "play next" | "play the next video" | "skip" => return Some(Ask::Next),
            "previous" | "previous video" | "play previous" | "last video" => return Some(Ask::Previous),
            "stop" | "stop video" | "stop the video" | "stop playing" | "close video" => return Some(Ask::Stop),
            _ => {}
        }
        if let Some(seconds) = skipping(&plain) {
            return Some(Ask::Skip(seconds));
        }
    }
    for start in ["open", "go to", "show me", "show"] {
        if let Some(rest) = strip_start(&plain, start) {
            let name = rest.strip_prefix("my ").or(rest.strip_prefix("the ")).unwrap_or(rest);
            let page = match name {
                "home" | "home page" => Page::Home,
                "shorts" => Page::Shorts,
                _ if near(name, "subscriptions") => Page::Subscriptions,
                _ if near(name, "library") || near(name, "playlists") => Page::Library,
                _ if near(name, "history") || near(name, "watch history") => Page::History,
                _ if near(name, "downloads") => Page::Downloads,
                _ if near(name, "settings") => Page::Settings,
                _ => continue,
            };
            return Some(Ask::Open(page));
        }
    }
    for start in ["search youtube for", "search for", "search", "find", "look for", "look up"] {
        if let Some(rest) = strip_start(kept, start) {
            return Some(Ask::Search(rest.into()));
        }
    }
    if let Some(rest) = strip_start(kept, "play") {
        return Some(Ask::Play(rest.into()));
    }
    Some(Ask::Search(kept.into()))
}

/// [text] after the words [start], which something else must follow.
fn strip_start<'a>(text: &'a str, start: &str) -> Option<&'a str> {
    let head = text.get(..start.len())?;
    let rest = &text[start.len()..];
    let trimmed = rest.trim_start_matches([' ', ',']);
    (head.eq_ignore_ascii_case(start) && trimmed.len() < rest.len() && !trimmed.is_empty()).then_some(trimmed)
}

/// "go back ten seconds", "skip forward 30 seconds", "jump 2 minutes ahead".
fn skipping(plain: &str) -> Option<i32> {
    let mut words: Vec<&str> = plain.split(' ').filter(|w| *w != "by").collect();
    let verb = matches!(words.first(), Some(&"go" | &"skip" | &"jump" | &"seek" | &"move"));
    if verb {
        words.remove(0);
    }
    let sign = |w: &str| match w {
        "forward" | "forwards" | "ahead" => Some(1),
        "back" | "backward" | "backwards" => Some(-1),
        _ => None,
    };
    let (sign, number, unit) = match words[..] {
        [way, n, unit] if sign(way).is_some() => (sign(way)?, n, unit),
        [n, unit, way] if verb => (sign(way)?, n, unit),
        _ => return None,
    };
    let number = number.parse::<i32>().ok().or(match number {
        "a" | "one" => Some(1),
        "two" => Some(2),
        "three" => Some(3),
        "five" => Some(5),
        "ten" => Some(10),
        "fifteen" => Some(15),
        "twenty" => Some(20),
        "thirty" => Some(30),
        "forty" => Some(40),
        "sixty" => Some(60),
        _ => None,
    })?;
    let unit = match unit {
        "second" | "seconds" => 1,
        "minute" | "minutes" => 60,
        _ => return None,
    };
    Some(sign * number.clamp(0, 600) * unit)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn controls_need_a_video() {
        assert_eq!(meant("Pause.", true), Some(Ask::Pause));
        assert_eq!(meant("please play the next video", true), Some(Ask::Next));
        assert_eq!(meant("Stop the video please", true), Some(Ask::Stop));
        assert_eq!(meant("Skip forward 30 seconds.", true), Some(Ask::Skip(30)));
        assert_eq!(meant("go back ten seconds", true), Some(Ask::Skip(-10)));
        assert_eq!(meant("jump 2 minutes ahead", true), Some(Ask::Skip(120)));
        assert_eq!(meant("Pause.", false), Some(Ask::Search("Pause".into())));
    }

    #[test]
    fn pages_and_searches() {
        assert_eq!(meant("Open downloads.", false), Some(Ask::Open(Page::Downloads)));
        assert_eq!(meant("Open Townloads.", false), Some(Ask::Open(Page::Downloads)));
        assert_eq!(meant("Open Town Loads", false), Some(Ask::Open(Page::Downloads)));
        assert_eq!(meant("show watch history", false), Some(Ask::Open(Page::History)));
        assert_eq!(meant("open setting", false), Some(Ask::Open(Page::Settings)));
        assert_eq!(meant("open the downfall", false), Some(Ask::Search("open the downfall".into())));
        assert_eq!(meant("show me my history", false), Some(Ask::Open(Page::History)));
        assert_eq!(meant("history of Rome", false), Some(Ask::Search("history of Rome".into())));
        assert_eq!(meant("Open mic night", false), Some(Ask::Search("Open mic night".into())));
        assert_eq!(meant("Hey, play Coldplay Yellow, please.", false), Some(Ask::Play("Coldplay Yellow".into())));
        assert_eq!(meant("Search for cat videos", false), Some(Ask::Search("cat videos".into())));
        assert_eq!(meant("अरिजीत सिंह।", false), Some(Ask::Search("अरिजीत सिंह".into())));
        assert_eq!(meant("Playground songs", false), Some(Ask::Search("Playground songs".into())));
        assert_eq!(meant(" . ", false), None);
    }

    #[test]
    fn notes_on_sounds_are_no_words() {
        assert_eq!(words("x\n{\"text\": \" [Music] Hello there. (laughs)\"}\n").as_deref(), Some("Hello there."));
        assert_eq!(words("{\"text\": \" ♪♪\"}").as_deref(), Some(""));
        assert_eq!(words("nothing"), None);
    }

    fn noise(frames: usize, size: i16, seed: &mut u32) -> Vec<i16> {
        (0..frames * FRAME)
            .map(|_| {
                *seed = seed.wrapping_mul(1_103_515_245).wrapping_add(12_345);
                ((*seed >> 16) as i32 % (2 * size as i32 + 1) - size as i32) as i16
            })
            .collect()
    }

    fn hear(sound: &[i16]) -> (Ears, Heard, usize) {
        let mut ears = Ears::new();
        for (i, f) in sound.chunks_exact(FRAME).enumerate() {
            let h = ears.frame(f);
            if h != Heard::More {
                return (ears, h, i);
            }
        }
        (ears, Heard::More, sound.len() / FRAME)
    }

    #[test]
    fn a_sentence_ends_by_itself() {
        let mut seed = 7;
        // a second of a noisy room, one and a half of speech with a short pause, then quiet
        let mut sound = noise(20, 300, &mut seed);
        sound.extend(noise(15, 6000, &mut seed));
        sound.extend(noise(8, 300, &mut seed));
        sound.extend(noise(15, 5000, &mut seed));
        sound.extend(noise(60, 300, &mut seed));
        let (ears, heard, at) = hear(&sound);
        assert_eq!(heard, Heard::Sentence);
        assert_eq!(at, 20 + 15 + 8 + 15 + 19);
        assert!(ears.began.is_some_and(|b| b < 20 * FRAME));
        let (ears, heard, _) = hear(&noise(200, 300, &mut seed));
        assert_eq!(heard, Heard::Silence);
        assert!(ears.sentence().is_none());
    }

    /// Fetches the real recogniser and gives it a recording: run by hand and by the builds.
    #[test]
    #[ignore = "downloads 250 MB"]
    fn the_recogniser_understands_a_recording() {
        assert!(std::env::var_os("BBMTUBE_DATA_DIR").is_some(), "use a dedicated test profile");
        let turn = TURN.fetch_add(1, Ordering::SeqCst) + 1;
        std::fs::create_dir_all(crate::store::data_dir()).unwrap();
        if !ready() {
            fetch(turn).unwrap();
        }
        assert!(ready());
        // A computer voice saying "open downloads", made for this test.
        let wav = include_bytes!("../tests/data/open-downloads.wav");
        let sound: Vec<i16> = wav[44..].chunks_exact(2).map(|b| i16::from_le_bytes([b[0], b[1]])).collect();
        let since = Instant::now();
        let text = transcribe(&sound, || true).unwrap();
        println!("HEARD in {:?}: {text}", since.elapsed());
        assert!(matches!(meant(&text, false), Some(Ask::Open(Page::Downloads))), "{text}");
        assert_eq!(std::fs::read_dir(dir()).unwrap().count(), 5);
    }
}
