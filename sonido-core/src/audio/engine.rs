use std::f32::consts::PI;
use std::fs::File;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
use std::sync::{mpsc, Arc, Mutex};
use std::thread;
use std::time::Duration;

use ringbuf::traits::{Consumer, Observer, Producer, Split};
use ringbuf::{HeapCons, HeapProd, HeapRb};
use symphonia::core::audio::SampleBuffer;
use symphonia::core::codecs::{
    CodecType, DecoderOptions, CODEC_TYPE_AAC, CODEC_TYPE_ALAC, CODEC_TYPE_FLAC, CODEC_TYPE_MP3,
    CODEC_TYPE_NULL, CODEC_TYPE_OPUS, CODEC_TYPE_PCM_F32LE, CODEC_TYPE_PCM_F64LE,
    CODEC_TYPE_PCM_S16BE, CODEC_TYPE_PCM_S16LE, CODEC_TYPE_PCM_S24BE, CODEC_TYPE_PCM_S24LE,
    CODEC_TYPE_PCM_S32BE, CODEC_TYPE_PCM_S32LE, CODEC_TYPE_PCM_U8, CODEC_TYPE_VORBIS,
};
use symphonia::core::errors::Error as SymphoniaError;
use symphonia::core::formats::{FormatOptions, SeekMode, SeekTo};
use symphonia::core::io::{MediaSource, MediaSourceStream};
use symphonia::core::meta::MetadataOptions;
use symphonia::core::probe::Hint;
use symphonia::core::units::Time;

use crate::audio::dsp::{
    build_eq_state_response, EqConfig, EqProcessor, EqRuntimeParams, EqStateResponse,
};
use crate::audio::fft::FftAnalyzer;
use crate::models::{AudioFrame, PlaybackSnapshot, TrackInfo};

pub trait AudioEventSink: Send + Sync {
    fn on_audio_frame(&self, frame: AudioFrame);
    fn on_playback_ended(&self);
    fn on_playback_error(&self, message: String);
}

const RING_SECONDS: usize = 2;
const FFT_RING_SAMPLES: usize = 16384;

enum EngineCommand {
    LoadFile {
        path: PathBuf,
        track: TrackInfo,
        autoplay: bool,
        ack: mpsc::SyncSender<Result<(), String>>,
    },
    LoadStream {
        source: Box<dyn MediaSource>,
        ext: String,
        fallback_path: Option<PathBuf>,
        track: TrackInfo,
        autoplay: bool,
        ack: mpsc::SyncSender<Result<(), String>>,
    },
    LoadDemo {
        track: TrackInfo,
        autoplay: bool,
        ack: mpsc::SyncSender<Result<(), String>>,
    },
    SeekMs {
        target_ms: u64,
        ack: mpsc::SyncSender<Result<(), String>>,
    },
    Stop,
}

pub struct SharedAudioState {
    pub is_playing: AtomicBool,
    pub has_source: AtomicBool,
    pub volume_bits: AtomicU32,
    pub frames_played: AtomicU64,
    pub seek_base_ms: AtomicU64,
    pub duration_ms: AtomicU64,
    pub ended_count: AtomicU64,
    pub decoder_finished: AtomicBool,
    pub sample_rate: AtomicU32,
    pub audio_quality: Mutex<Option<String>>,
    pub current_track: Mutex<Option<TrackInfo>>,
    pub playback_error: Mutex<Option<String>>,
    pub eq_config: Mutex<EqConfig>,
}

impl SharedAudioState {
    pub fn position_ms(&self) -> u64 {
        let base = self.seek_base_ms.load(Ordering::Relaxed);
        let frames = self.frames_played.load(Ordering::Relaxed);
        let sr = self.sample_rate.load(Ordering::Relaxed).max(1) as u64;
        let pos = base.saturating_add(frames.saturating_mul(1000) / sr);
        let dur = self.duration_ms.load(Ordering::Relaxed);
        if dur > 0 {
            pos.min(dur)
        } else {
            pos
        }
    }

    pub fn snapshot(&self) -> PlaybackSnapshot {
        PlaybackSnapshot {
            is_playing: self.is_playing.load(Ordering::Relaxed),
            has_source: self.has_source.load(Ordering::Relaxed),
            position_ms: self.position_ms(),
            duration_ms: self.duration_ms.load(Ordering::Relaxed),
            volume: f32::from_bits(self.volume_bits.load(Ordering::Relaxed)),
            current_track: self.current_track.lock().ok().and_then(|g| g.clone()),
            sample_rate: self.sample_rate.load(Ordering::Relaxed),
            audio_quality: self.audio_quality.lock().ok().and_then(|g| g.clone()),
            ended_count: self.ended_count.load(Ordering::Relaxed),
            playback_error: self.playback_error.lock().ok().and_then(|g| g.clone()),
        }
    }
}

struct OutputPipe {
    active_cons: HeapCons<f32>,
    swap_cons: HeapCons<HeapCons<f32>>,
    fft_prod: HeapProd<f32>,
    dsp: EqProcessor,
    eq_swap_cons: HeapCons<EqRuntimeParams>,
}

pub struct AudioEngine {
    shared: Arc<SharedAudioState>,
    cmd_tx: mpsc::Sender<EngineCommand>,
    event_sink: Arc<Mutex<Option<Arc<dyn AudioEventSink>>>>,
    pipe: Arc<Mutex<OutputPipe>>,
    eq_swap_prod: Mutex<HeapProd<EqRuntimeParams>>,
}

unsafe impl Send for AudioEngine {}
unsafe impl Sync for AudioEngine {}

impl AudioEngine {
    pub fn new(sample_rate: u32) -> Result<Self, String> {
        let sample_rate = sample_rate.clamp(8_000, 192_000);

        let shared = Arc::new(SharedAudioState {
            is_playing: AtomicBool::new(false),
            has_source: AtomicBool::new(false),
            volume_bits: AtomicU32::new(0.8_f32.to_bits()),
            frames_played: AtomicU64::new(0),
            seek_base_ms: AtomicU64::new(0),
            duration_ms: AtomicU64::new(0),
            ended_count: AtomicU64::new(0),
            decoder_finished: AtomicBool::new(false),
            sample_rate: AtomicU32::new(sample_rate),
            audio_quality: Mutex::new(None),
            current_track: Mutex::new(None),
            playback_error: Mutex::new(None),
            eq_config: Mutex::new(EqConfig::default()),
        });

        let swap_rb = HeapRb::<HeapCons<f32>>::new(8);
        let (swap_prod, swap_cons) = swap_rb.split();

        let fft_rb = HeapRb::<f32>::new(FFT_RING_SAMPLES);
        let (fft_prod, fft_cons) = fft_rb.split();

        let eq_rb = HeapRb::<EqRuntimeParams>::new(64);
        let (eq_swap_prod, eq_swap_cons) = eq_rb.split();
        let initial_eq = EqRuntimeParams::from_config(&EqConfig::default(), sample_rate);

        let initial_rb = HeapRb::<f32>::new(sample_rate as usize * 2 * RING_SECONDS);
        let (_init_prod, init_cons) = initial_rb.split();

        let pipe = Arc::new(Mutex::new(OutputPipe {
            active_cons: init_cons,
            swap_cons,
            fft_prod,
            dsp: EqProcessor::new(initial_eq),
            eq_swap_cons,
        }));

        let (cmd_tx, cmd_rx) = mpsc::channel::<EngineCommand>();
        let decoder_shared = Arc::clone(&shared);
        thread::Builder::new()
            .name(String::from("sonido-audio-decoder"))
            .spawn(move || decoder_thread_loop(cmd_rx, decoder_shared, swap_prod, sample_rate))
            .map_err(|e| format!("Failed to spawn decoder thread: {e}"))?;

        let event_sink: Arc<Mutex<Option<Arc<dyn AudioEventSink>>>> = Arc::new(Mutex::new(None));
        let fft_shared = Arc::clone(&shared);
        let fft_sink = Arc::clone(&event_sink);
        thread::Builder::new()
            .name(String::from("sonido-fft-broadcaster"))
            .spawn(move || fft_broadcaster_loop(fft_cons, fft_shared, fft_sink))
            .map_err(|e| format!("Failed to spawn FFT thread: {e}"))?;

        Ok(Self {
            shared,
            cmd_tx,
            event_sink,
            pipe,
            eq_swap_prod: Mutex::new(eq_swap_prod),
        })
    }

    pub fn set_event_sink(&self, sink: Option<Arc<dyn AudioEventSink>>) {
        if let Ok(mut guard) = self.event_sink.lock() {
            *guard = sink;
        }
    }

    pub fn set_output_sample_rate(&self, sample_rate: u32) {
        let sr = sample_rate.clamp(8_000, 192_000);
        let prev = self.shared.sample_rate.swap(sr, Ordering::Relaxed);
        if prev != sr {
            if let Ok(cfg_guard) = self.shared.eq_config.lock() {
                let runtime = EqRuntimeParams::from_config(&cfg_guard, sr);
                if let Ok(mut prod) = self.eq_swap_prod.lock() {
                    let _ = prod.try_push(runtime);
                }
            }
        }
    }

    /// Pulls `frame_count` stereo frames (2 * frame_count `i16` samples) through the
    /// 64-bit AutoEQ DSP & FFT analyzer. Suitable for Android `AudioTrack.write(...)`.
    pub fn render_pcm_i16(&self, frame_count: u32) -> Vec<i16> {
        let frames = frame_count.min(32_768) as usize;
        let mut out = vec![0_i16; frames * 2];
        self.render_pcm_internal(frames, |idx, sl, sr| {
            out[idx * 2] = (sl * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
            out[idx * 2 + 1] = (sr * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
        });
        out
    }

    /// Pulls `frame_count` stereo frames (2 * frame_count `f32` samples) through the
    /// 64-bit AutoEQ DSP & FFT analyzer. Suitable for float AudioTrack or iOS CoreAudio.
    pub fn render_pcm_f32(&self, frame_count: u32) -> Vec<f32> {
        let frames = frame_count.min(32_768) as usize;
        let mut out = vec![0.0_f32; frames * 2];
        self.render_pcm_internal(frames, |idx, sl, sr| {
            out[idx * 2] = sl;
            out[idx * 2 + 1] = sr;
        });
        out
    }

    fn render_pcm_internal<F>(&self, frames: usize, mut write_frame: F)
    where
        F: FnMut(usize, f32, f32),
    {
        let Ok(mut p) = self.pipe.lock() else {
            return;
        };

        while let Some(new_cons) = p.swap_cons.try_pop() {
            p.active_cons = new_cons;
            p.dsp.reset_states();
        }

        while let Some(next_eq) = p.eq_swap_cons.try_pop() {
            p.dsp.apply_params(next_eq);
        }

        if !self.shared.is_playing.load(Ordering::Relaxed) {
            return;
        }

        let volume = f32::from_bits(self.shared.volume_bits.load(Ordering::Relaxed));
        let mut frames_consumed = 0_u64;
        let mut fft_batch = [0.0_f32; 256];
        let mut fft_idx = 0_usize;

        for idx in 0..frames {
            let l = p.active_cons.try_pop();
            let r = p.active_cons.try_pop();

            match (l, r) {
                (Some(left), Some(right)) => {
                    frames_consumed += 1;
                    let (eq_l, eq_r) = p.dsp.process_stereo(left, right);
                    let sl = (eq_l * volume).clamp(-1.0, 1.0);
                    let sr = (eq_r * volume).clamp(-1.0, 1.0);
                    write_frame(idx, sl, sr);

                    if fft_idx + 1 >= fft_batch.len() {
                        let _ = p.fft_prod.push_slice(&fft_batch[..fft_idx]);
                        fft_idx = 0;
                    }
                    fft_batch[fft_idx] = sl;
                    fft_batch[fft_idx + 1] = sr;
                    fft_idx += 2;
                }
                _ => break,
            }
        }

        if fft_idx > 0 {
            let _ = p.fft_prod.push_slice(&fft_batch[..fft_idx]);
        }

        if frames_consumed > 0 {
            self.shared
                .frames_played
                .fetch_add(frames_consumed, Ordering::Relaxed);
        } else if self.shared.decoder_finished.load(Ordering::Relaxed)
            && p.active_cons.occupied_len() < 2
        {
            self.shared.is_playing.store(false, Ordering::Relaxed);
            self.shared.has_source.store(false, Ordering::Relaxed);
            self.shared.decoder_finished.store(false, Ordering::Relaxed);
            self.shared.ended_count.fetch_add(1, Ordering::Relaxed);
        }
    }

    pub fn load_and_play_file(&self, path: PathBuf, track: TrackInfo) -> Result<PlaybackSnapshot, String> {
        let (ack_tx, ack_rx) = mpsc::sync_channel(1);
        self.cmd_tx
            .send(EngineCommand::LoadFile {
                path,
                track,
                autoplay: true,
                ack: ack_tx,
            })
            .map_err(|e| format!("Audio engine channel closed: {e}"))?;
        ack_rx
            .recv()
            .map_err(|e| format!("Audio decoder dropped ACK: {e}"))??;
        Ok(self.shared.snapshot())
    }

    pub fn load_and_play_stream(
        &self,
        source: Box<dyn MediaSource>,
        ext: String,
        fallback_path: Option<PathBuf>,
        track: TrackInfo,
    ) -> Result<PlaybackSnapshot, String> {
        let (ack_tx, ack_rx) = mpsc::sync_channel(1);
        self.cmd_tx
            .send(EngineCommand::LoadStream {
                source,
                ext,
                fallback_path,
                track,
                autoplay: true,
                ack: ack_tx,
            })
            .map_err(|e| format!("Audio engine channel closed: {e}"))?;
        ack_rx
            .recv()
            .map_err(|e| format!("Audio decoder dropped ACK: {e}"))??;
        Ok(self.shared.snapshot())
    }

    pub fn play_demo(&self, track: TrackInfo) -> Result<PlaybackSnapshot, String> {
        let (ack_tx, ack_rx) = mpsc::sync_channel(1);
        self.cmd_tx
            .send(EngineCommand::LoadDemo {
                track,
                autoplay: true,
                ack: ack_tx,
            })
            .map_err(|e| format!("Audio engine channel closed: {e}"))?;
        ack_rx
            .recv()
            .map_err(|e| format!("Audio decoder dropped ACK: {e}"))??;
        Ok(self.shared.snapshot())
    }

    pub fn set_playing(&self, playing: bool) -> PlaybackSnapshot {
        let can_play = playing && self.shared.has_source.load(Ordering::Relaxed);
        self.shared.is_playing.store(can_play, Ordering::Relaxed);
        self.shared.snapshot()
    }

    pub fn toggle_play_pause(&self) -> PlaybackSnapshot {
        let was_playing = self.shared.is_playing.load(Ordering::Relaxed);
        let next = !was_playing && self.shared.has_source.load(Ordering::Relaxed);
        self.shared.is_playing.store(next, Ordering::Relaxed);
        self.shared.snapshot()
    }

    pub fn seek_to(&self, position_ms: u64) -> Result<PlaybackSnapshot, String> {
        let (ack_tx, ack_rx) = mpsc::sync_channel(1);
        self.cmd_tx
            .send(EngineCommand::SeekMs {
                target_ms: position_ms,
                ack: ack_tx,
            })
            .map_err(|e| format!("Audio engine channel closed: {e}"))?;
        ack_rx
            .recv()
            .map_err(|e| format!("Audio decoder dropped ACK: {e}"))??;
        Ok(self.shared.snapshot())
    }

    pub fn stop(&self) -> PlaybackSnapshot {
        self.shared.is_playing.store(false, Ordering::Relaxed);
        self.shared.has_source.store(false, Ordering::Relaxed);
        self.shared.frames_played.store(0, Ordering::Relaxed);
        self.shared.seek_base_ms.store(0, Ordering::Relaxed);
        self.shared.decoder_finished.store(false, Ordering::Relaxed);
        let _ = self.cmd_tx.send(EngineCommand::Stop);
        self.shared.snapshot()
    }

    /// Immediately silences output, resets the seekbar/clock, and clears the old source
    /// before resolving the next track over the network.
    pub fn prepare_track_switch(&self, next_track: TrackInfo) {
        self.shared.is_playing.store(false, Ordering::Relaxed);
        self.shared.has_source.store(false, Ordering::Relaxed);
        self.shared.frames_played.store(0, Ordering::Relaxed);
        self.shared.seek_base_ms.store(0, Ordering::Relaxed);
        self.shared
            .duration_ms
            .store(next_track.duration_ms, Ordering::Relaxed);
        self.shared.decoder_finished.store(false, Ordering::Relaxed);
        if let Ok(mut guard) = self.shared.current_track.lock() {
            *guard = Some(next_track);
        }
        if let Ok(mut guard) = self.shared.playback_error.lock() {
            *guard = None;
        }
        let _ = self.cmd_tx.send(EngineCommand::Stop);
    }

    pub fn set_volume(&self, volume: f32) -> PlaybackSnapshot {
        let clamped = volume.clamp(0.0, 1.0);
        self.shared
            .volume_bits
            .store(clamped.to_bits(), Ordering::Relaxed);
        self.shared.snapshot()
    }

    pub fn snapshot(&self) -> PlaybackSnapshot {
        self.shared.snapshot()
    }

    pub fn get_eq_state(&self) -> EqStateResponse {
        let cfg = self
            .shared
            .eq_config
            .lock()
            .map(|g| g.clone())
            .unwrap_or_default();
        let sr = self.shared.sample_rate.load(Ordering::Relaxed).max(8000);
        build_eq_state_response(&cfg, sr)
    }

    pub fn set_eq_config(&self, config: EqConfig) -> EqStateResponse {
        let norm = config.normalized();
        if let Ok(mut guard) = self.shared.eq_config.lock() {
            *guard = norm.clone();
        }
        let sr = self.shared.sample_rate.load(Ordering::Relaxed).max(8000);
        let runtime = EqRuntimeParams::from_config(&norm, sr);
        if let Ok(mut prod) = self.eq_swap_prod.lock() {
            let _ = prod.try_push(runtime);
        }
        build_eq_state_response(&norm, sr)
    }
}

fn _removed_cpal_placeholder() {}

enum ActiveSource {
    None,
    File(Box<FileSourceState>),
    Demo(DemoSynthState),
}

struct FileSourceState {
    path: Option<PathBuf>,
    format: Box<dyn symphonia::core::formats::FormatReader>,
    decoder: Box<dyn symphonia::core::codecs::Decoder>,
    track_id: u32,
    src_channels: usize,
    codec_name: &'static str,
    is_lossless: bool,
    src_sample_rate: u32,
    bits_per_sample: Option<u32>,
    resampler: StereoResampler,
    pending_stereo: Vec<f32>,
    pending_offset: usize,
}

impl FileSourceState {
    fn honest_quality_label(&self, source: &str) -> String {
        let sr_khz = format!("{:.1} kHz", self.src_sample_rate as f32 / 1000.0);
        if self.is_lossless {
            let hi_res = self.bits_per_sample.unwrap_or(16) >= 24 || self.src_sample_rate > 48_000;
            let tier = if hi_res { "Lossless Hi-Res" } else { "Lossless" };
            match self.bits_per_sample {
                Some(b) => format!("{} · {b}-bit / {sr_khz} ({tier})", self.codec_name),
                None => format!("{} · {sr_khz} ({tier})", self.codec_name),
            }
        } else {
            let origin = match source {
                "local" => "Lossy",
                "spotify" => "Spotify Match · YouTube Lossy",
                _ => "YouTube Stream · Lossy",
            };
            format!("{} · {sr_khz} ({origin})", self.codec_name)
        }
    }
}

fn describe_symphonia_codec(codec: CodecType, ext_hint: Option<&str>) -> (&'static str, bool) {
    match codec {
        CODEC_TYPE_FLAC => ("FLAC", true),
        CODEC_TYPE_ALAC => ("ALAC", true),
        CODEC_TYPE_PCM_S16LE
        | CODEC_TYPE_PCM_S16BE
        | CODEC_TYPE_PCM_S24LE
        | CODEC_TYPE_PCM_S24BE
        | CODEC_TYPE_PCM_S32LE
        | CODEC_TYPE_PCM_S32BE
        | CODEC_TYPE_PCM_F32LE
        | CODEC_TYPE_PCM_F64LE
        | CODEC_TYPE_PCM_U8 => ("PCM / WAV", true),
        CODEC_TYPE_AAC => ("AAC", false),
        CODEC_TYPE_MP3 => ("MP3", false),
        CODEC_TYPE_OPUS => ("Opus", false),
        CODEC_TYPE_VORBIS => ("Ogg Vorbis", false),
        _ => match ext_hint.map(|e| e.to_ascii_lowercase()).as_deref() {
            Some("flac") => ("FLAC", true),
            Some("wav") => ("WAV", true),
            Some("alac") => ("ALAC", true),
            Some("m4a") | Some("aac") => ("AAC", false),
            Some("mp3") => ("MP3", false),
            Some("opus") => ("Opus", false),
            Some("ogg") => ("Ogg Vorbis", false),
            _ => ("Compressed Audio", false),
        },
    }
}

struct DemoSynthState {
    sample_idx: u64,
    total_samples: u64,
    device_sample_rate: u32,
}

struct StereoResampler {
    in_rate: u32,
    out_rate: u32,
    pos: f64,
    prev_l: f32,
    prev_r: f32,
}

impl StereoResampler {
    fn new(in_rate: u32, out_rate: u32) -> Self {
        Self {
            in_rate: in_rate.max(1),
            out_rate: out_rate.max(1),
            pos: 0.0,
            prev_l: 0.0,
            prev_r: 0.0,
        }
    }

    fn reset(&mut self) {
        self.pos = 0.0;
        self.prev_l = 0.0;
        self.prev_r = 0.0;
    }

    fn process_interleaved_to_stereo(
        &mut self,
        input: &[f32],
        src_channels: usize,
        out: &mut Vec<f32>,
    ) {
        out.clear();
        if src_channels == 0 || input.is_empty() {
            return;
        }

        let in_frames = input.len() / src_channels;
        if in_frames == 0 {
            return;
        }

        let get_lr = |frame_idx: usize| -> (f32, f32) {
            let base = frame_idx * src_channels;
            if src_channels == 1 {
                let m = input[base];
                (m, m)
            } else {
                (input[base], input[base + 1])
            }
        };

        if self.in_rate == self.out_rate {
            out.reserve(in_frames * 2);
            for i in 0..in_frames {
                let (l, r) = get_lr(i);
                out.push(l);
                out.push(r);
            }
            return;
        }

        let step = self.in_rate as f64 / self.out_rate as f64;
        while self.pos < (in_frames - 1) as f64 {
            let idx = self.pos.floor() as usize;
            let frac = (self.pos - idx as f64) as f32;
            let (l0, r0) = if idx == 0 && self.pos < 1.0 {
                get_lr(0)
            } else {
                get_lr(idx)
            };
            let (l1, r1) = get_lr((idx + 1).min(in_frames - 1));
            out.push(l0 + (l1 - l0) * frac);
            out.push(r0 + (r1 - r0) * frac);
            self.pos += step;
        }
        self.pos -= (in_frames - 1) as f64;
        let (last_l, last_r) = get_lr(in_frames - 1);
        self.prev_l = last_l;
        self.prev_r = last_r;
    }
}

fn open_file_source(path: &PathBuf, out_sample_rate: u32) -> Result<(FileSourceState, u64), String> {
    let file = File::open(path).map_err(|e| format!("Failed to open audio file: {e}"))?;
    let ext = path.extension().and_then(|e| e.to_str());
    open_media_source(Box::new(file), Some(path.clone()), ext, out_sample_rate)
}

fn open_media_source(
    source: Box<dyn MediaSource>,
    path: Option<PathBuf>,
    ext_hint: Option<&str>,
    out_sample_rate: u32,
) -> Result<(FileSourceState, u64), String> {
    let mss = MediaSourceStream::new(source, Default::default());

    let mut hint = Hint::new();
    if let Some(ext) = ext_hint {
        hint.with_extension(ext);
    }

    let probed = symphonia::default::get_probe()
        .format(&hint, mss, &FormatOptions::default(), &MetadataOptions::default())
        .map_err(|e| format!("Unsupported or invalid audio format: {e}"))?;

    let format = probed.format;
    let track = format
        .tracks()
        .iter()
        .find(|t| t.codec_params.codec != CODEC_TYPE_NULL)
        .ok_or_else(|| String::from("No playable audio track found in source"))?;

    let track_id = track.id;
    let codec_params = track.codec_params.clone();
    let src_sample_rate = codec_params.sample_rate.unwrap_or(out_sample_rate);
    let src_channels = codec_params.channels.map(|c| c.count()).unwrap_or(2);

    let duration_ms = match (codec_params.n_frames, codec_params.sample_rate) {
        (Some(n_frames), Some(sr)) if sr > 0 => n_frames.saturating_mul(1000) / sr as u64,
        _ => 0,
    };

    let decoder = symphonia::default::get_codecs()
        .make(&codec_params, &DecoderOptions::default())
        .map_err(|e| format!("Failed to create audio decoder: {e}"))?;

    let (codec_name, is_lossless) = describe_symphonia_codec(codec_params.codec, ext_hint);
    let state = FileSourceState {
        path,
        format,
        decoder,
        track_id,
        src_channels,
        codec_name,
        is_lossless,
        src_sample_rate,
        bits_per_sample: codec_params.bits_per_sample,
        resampler: StereoResampler::new(src_sample_rate, out_sample_rate),
        pending_stereo: Vec::new(),
        pending_offset: 0,
    };

    Ok((state, duration_ms))
}

fn fresh_ring_buffer(
    sample_rate: u32,
    swap_prod: &mut HeapProd<HeapCons<f32>>,
) -> HeapProd<f32> {
    let rb = HeapRb::<f32>::new(sample_rate as usize * 2 * RING_SECONDS);
    let (prod, cons) = rb.split();
    let _ = swap_prod.try_push(cons);
    prod
}

fn decoder_thread_loop(
    cmd_rx: mpsc::Receiver<EngineCommand>,
    shared: Arc<SharedAudioState>,
    mut swap_prod: HeapProd<HeapCons<f32>>,
    _initial_sample_rate: u32,
) {
    let mut source = ActiveSource::None;
    let mut current_sr = shared.sample_rate.load(Ordering::Relaxed).max(1);
    let mut rb_prod = fresh_ring_buffer(current_sr, &mut swap_prod);
    let mut sample_buf: Option<SampleBuffer<f32>> = None;
    let mut resampled_scratch = Vec::<f32>::with_capacity(4096);

    loop {
        let out_sample_rate = shared.sample_rate.load(Ordering::Relaxed).max(1);
        if out_sample_rate != current_sr {
            current_sr = out_sample_rate;
            if let ActiveSource::File(ref mut fs) = source {
                fs.resampler.out_rate = out_sample_rate;
            } else if let ActiveSource::Demo(ref mut demo) = source {
                demo.device_sample_rate = out_sample_rate;
            }
        }
        // Drain pending commands; block if nothing is playing/loaded
        let should_block = matches!(source, ActiveSource::None)
            || !shared.is_playing.load(Ordering::Relaxed)
            || shared.decoder_finished.load(Ordering::Relaxed);

        let cmd_opt = if should_block {
            match cmd_rx.recv_timeout(Duration::from_millis(40)) {
                Ok(cmd) => Some(cmd),
                Err(mpsc::RecvTimeoutError::Timeout) => None,
                Err(mpsc::RecvTimeoutError::Disconnected) => break,
            }
        } else {
            match cmd_rx.try_recv() {
                Ok(cmd) => Some(cmd),
                Err(mpsc::TryRecvError::Empty) => None,
                Err(mpsc::TryRecvError::Disconnected) => break,
            }
        };

        if let Some(cmd) = cmd_opt {
            match cmd {
                EngineCommand::LoadFile {
                    path,
                    mut track,
                    autoplay,
                    ack,
                } => {
                    match open_file_source(&path, out_sample_rate) {
                        Ok((file_state, probed_dur)) => {
                            if track.duration_ms == 0 && probed_dur > 0 {
                                track.duration_ms = probed_dur;
                            }
                            let quality = file_state.honest_quality_label(&track.source);
                            shared.duration_ms.store(track.duration_ms, Ordering::Relaxed);
                            shared.frames_played.store(0, Ordering::Relaxed);
                            shared.seek_base_ms.store(0, Ordering::Relaxed);
                            shared.decoder_finished.store(false, Ordering::Relaxed);
                            if let Ok(mut guard) = shared.audio_quality.lock() {
                                *guard = Some(quality);
                            }
                            if let Ok(mut guard) = shared.current_track.lock() {
                                *guard = Some(track);
                            }
                            if let Ok(mut guard) = shared.playback_error.lock() {
                                *guard = None;
                            }
                            rb_prod = fresh_ring_buffer(out_sample_rate, &mut swap_prod);
                            sample_buf = None;
                            source = ActiveSource::File(Box::new(file_state));
                            shared.has_source.store(true, Ordering::Relaxed);
                            shared.is_playing.store(autoplay, Ordering::Relaxed);
                            let _ = ack.send(Ok(()));
                        }
                        Err(err) => {
                            let _ = ack.send(Err(err));
                        }
                    }
                    continue;
                }
                EngineCommand::LoadStream {
                    source: media_src,
                    ext,
                    fallback_path,
                    mut track,
                    autoplay,
                    ack,
                } => {
                    match open_media_source(media_src, fallback_path, Some(ext.as_str()), out_sample_rate) {
                        Ok((file_state, probed_dur)) => {
                            if track.duration_ms == 0 && probed_dur > 0 {
                                track.duration_ms = probed_dur;
                            }
                            let quality = file_state.honest_quality_label(&track.source);
                            shared.duration_ms.store(track.duration_ms, Ordering::Relaxed);
                            shared.frames_played.store(0, Ordering::Relaxed);
                            shared.seek_base_ms.store(0, Ordering::Relaxed);
                            shared.decoder_finished.store(false, Ordering::Relaxed);
                            if let Ok(mut guard) = shared.audio_quality.lock() {
                                *guard = Some(quality);
                            }
                            if let Ok(mut guard) = shared.current_track.lock() {
                                *guard = Some(track);
                            }
                            if let Ok(mut guard) = shared.playback_error.lock() {
                                *guard = None;
                            }
                            rb_prod = fresh_ring_buffer(out_sample_rate, &mut swap_prod);
                            sample_buf = None;
                            source = ActiveSource::File(Box::new(file_state));
                            shared.has_source.store(true, Ordering::Relaxed);
                            shared.is_playing.store(autoplay, Ordering::Relaxed);
                            let _ = ack.send(Ok(()));
                        }
                        Err(err) => {
                            let _ = ack.send(Err(err));
                        }
                    }
                    continue;
                }
                EngineCommand::LoadDemo { track, autoplay, ack } => {
                    let total_samples = (track.duration_ms.max(1000) * out_sample_rate as u64) / 1000;
                    let quality = format!(
                        "Synthesized Demo · {:.1} kHz",
                        out_sample_rate as f32 / 1000.0
                    );
                    shared.duration_ms.store(track.duration_ms, Ordering::Relaxed);
                    shared.frames_played.store(0, Ordering::Relaxed);
                    shared.seek_base_ms.store(0, Ordering::Relaxed);
                    shared.decoder_finished.store(false, Ordering::Relaxed);
                    if let Ok(mut guard) = shared.audio_quality.lock() {
                        *guard = Some(quality);
                    }
                    if let Ok(mut guard) = shared.current_track.lock() {
                        *guard = Some(track);
                    }
                    if let Ok(mut guard) = shared.playback_error.lock() {
                        *guard = None;
                    }
                    rb_prod = fresh_ring_buffer(out_sample_rate, &mut swap_prod);
                    source = ActiveSource::Demo(DemoSynthState {
                        sample_idx: 0,
                        total_samples,
                        device_sample_rate: out_sample_rate,
                    });
                    shared.has_source.store(true, Ordering::Relaxed);
                    shared.is_playing.store(autoplay, Ordering::Relaxed);
                    let _ = ack.send(Ok(()));
                    continue;
                }
                EngineCommand::SeekMs { target_ms, ack } => {
                    let dur = shared.duration_ms.load(Ordering::Relaxed);
                    let clamped_ms = if dur > 0 { target_ms.min(dur) } else { target_ms };
                    match &mut source {
                        ActiveSource::File(ref mut fs) => {
                            let secs = clamped_ms / 1000;
                            let frac = (clamped_ms % 1000) as f64 / 1000.0;
                            let seek_to = SeekTo::Time {
                                time: Time::new(secs, frac),
                                track_id: Some(fs.track_id),
                            };
                            if fs.format.seek(SeekMode::Accurate, seek_to).is_err() {
                                // If opened as an unseekable progressive stream and full cached file is now ready, reopen and seek
                                if let Some(ref local_path) = fs.path {
                                    if local_path.is_file() {
                                        if let Ok((mut reopened, _)) = open_file_source(local_path, out_sample_rate) {
                                            let retry_seek = SeekTo::Time {
                                                time: Time::new(secs, frac),
                                                track_id: Some(reopened.track_id),
                                            };
                                            let _ = reopened.format.seek(SeekMode::Accurate, retry_seek);
                                            reopened.decoder.reset();
                                            **fs = reopened;
                                        }
                                    }
                                }
                            } else {
                                fs.decoder.reset();
                            }
                            fs.resampler.reset();
                            fs.pending_stereo.clear();
                            fs.pending_offset = 0;
                            shared.frames_played.store(0, Ordering::Relaxed);
                            shared.seek_base_ms.store(clamped_ms, Ordering::Relaxed);
                            shared.decoder_finished.store(false, Ordering::Relaxed);
                            rb_prod = fresh_ring_buffer(out_sample_rate, &mut swap_prod);
                        }
                        ActiveSource::Demo(ref mut demo) => {
                            demo.sample_idx =
                                clamped_ms.saturating_mul(demo.device_sample_rate as u64) / 1000;
                            shared.frames_played.store(0, Ordering::Relaxed);
                            shared.seek_base_ms.store(clamped_ms, Ordering::Relaxed);
                            shared.decoder_finished.store(false, Ordering::Relaxed);
                            rb_prod = fresh_ring_buffer(out_sample_rate, &mut swap_prod);
                        }
                        ActiveSource::None => {}
                    }
                    let _ = ack.send(Ok(()));
                    continue;
                }
                EngineCommand::Stop => {
                    source = ActiveSource::None;
                    shared.is_playing.store(false, Ordering::Relaxed);
                    shared.has_source.store(false, Ordering::Relaxed);
                    shared.frames_played.store(0, Ordering::Relaxed);
                    shared.seek_base_ms.store(0, Ordering::Relaxed);
                    shared.decoder_finished.store(false, Ordering::Relaxed);
                    if let Ok(mut guard) = shared.audio_quality.lock() {
                        *guard = None;
                    }
                    rb_prod = fresh_ring_buffer(out_sample_rate, &mut swap_prod);
                    continue;
                }
            }
        }

        if !shared.is_playing.load(Ordering::Relaxed) || shared.decoder_finished.load(Ordering::Relaxed) {
            continue;
        }

        // Fill ring buffer while it has plenty of space
        if rb_prod.vacant_len() < 1024 {
            thread::sleep(Duration::from_millis(8));
            continue;
        }

        match &mut source {
            ActiveSource::None => {
                thread::sleep(Duration::from_millis(20));
            }
            ActiveSource::Demo(demo) => {
                let mut chunk = [0.0_f32; 1024];
                let frames = chunk.len() / 2;
                let sr = demo.device_sample_rate as f32;
                let mut produced = 0_usize;

                for i in 0..frames {
                    if demo.sample_idx >= demo.total_samples {
                        shared.decoder_finished.store(true, Ordering::Relaxed);
                        break;
                    }
                    let t = demo.sample_idx as f32 / sr;
                    // 112 BPM pulse + warm ambient minor9 pad progression
                    let beat_hz = 112.0 / 60.0;
                    let beat_phase = (t * beat_hz).fract();
                    let kick_env = (-beat_phase * 11.0).exp();
                    let kick = (2.0 * PI * (52.0 + 90.0 * (-beat_phase * 28.0).exp()) * t).sin()
                        * kick_env
                        * 0.42;

                    let bar = ((t * beat_hz / 4.0) as usize) % 4;
                    let roots = [110.0_f32, 87.31, 98.0, 82.41]; // A2, F2, G2, E2
                    let r = roots[bar];
                    let pad_l = (2.0 * PI * r * t).sin() * 0.14
                        + (2.0 * PI * (r * 1.5) * t).sin() * 0.10
                        + (2.0 * PI * (r * 2.378) * t).sin() * 0.08
                        + (2.0 * PI * (r * 4.5 + 0.3) * t).sin() * 0.04;
                    let pad_r = (2.0 * PI * (r * 1.002) * t).sin() * 0.14
                        + (2.0 * PI * (r * 1.498) * t).sin() * 0.10
                        + (2.0 * PI * (r * 2.382) * t).sin() * 0.08
                        + (2.0 * PI * (r * 4.5 - 0.3) * t).sin() * 0.04;

                    let shimmer = (2.0 * PI * 880.0 * t).sin() * (1.0 - beat_phase).powi(4) * 0.04;
                    chunk[i * 2] = (kick + pad_l + shimmer).clamp(-0.95, 0.95);
                    chunk[i * 2 + 1] = (kick + pad_r + shimmer * 0.7).clamp(-0.95, 0.95);
                    demo.sample_idx += 1;
                    produced += 2;
                }

                if produced > 0 {
                    let pushed = rb_prod.push_slice(&chunk[..produced]);
                    if pushed < produced {
                        thread::sleep(Duration::from_millis(5));
                    }
                }
            }
            ActiveSource::File(fs) => {
                // Flush leftover resampled stereo samples first
                if fs.pending_offset < fs.pending_stereo.len() {
                    let remaining = &fs.pending_stereo[fs.pending_offset..];
                    let pushed = rb_prod.push_slice(remaining);
                    fs.pending_offset += pushed;
                    if fs.pending_offset < fs.pending_stereo.len() {
                        thread::sleep(Duration::from_millis(6));
                        continue;
                    }
                    fs.pending_stereo.clear();
                    fs.pending_offset = 0;
                }

                match fs.format.next_packet() {
                    Ok(packet) => {
                        if packet.track_id() != fs.track_id {
                            continue;
                        }
                        match fs.decoder.decode(&packet) {
                            Ok(decoded) => {
                                let spec = *decoded.spec();
                                let frames = decoded.frames();
                                if frames == 0 {
                                    continue;
                                }
                                let buf = sample_buf.get_or_insert_with(|| {
                                    SampleBuffer::<f32>::new(decoded.capacity() as u64, spec)
                                });
                                if buf.capacity() < frames {
                                    *buf = SampleBuffer::<f32>::new(decoded.capacity() as u64, spec);
                                }
                                buf.copy_interleaved_ref(decoded);
                                fs.resampler.process_interleaved_to_stereo(
                                    buf.samples(),
                                    fs.src_channels,
                                    &mut resampled_scratch,
                                );
                                let pushed = rb_prod.push_slice(&resampled_scratch);
                                if pushed < resampled_scratch.len() {
                                    fs.pending_stereo.clear();
                                    fs.pending_stereo
                                        .extend_from_slice(&resampled_scratch[pushed..]);
                                    fs.pending_offset = 0;
                                }
                            }
                            Err(SymphoniaError::DecodeError(_)) => continue,
                            Err(_) => {
                                shared.decoder_finished.store(true, Ordering::Relaxed);
                            }
                        }
                    }
                    Err(SymphoniaError::IoError(err))
                        if err.kind() == std::io::ErrorKind::Interrupted =>
                    {
                        source = ActiveSource::None;
                    }
                    Err(SymphoniaError::IoError(err))
                        if err.kind() == std::io::ErrorKind::UnexpectedEof =>
                    {
                        shared.decoder_finished.store(true, Ordering::Relaxed);
                    }
                    Err(SymphoniaError::IoError(err)) => {
                        if let Ok(mut guard) = shared.playback_error.lock() {
                            *guard = Some(format!("Audio stream interrupted: {err}"));
                        }
                        shared.decoder_finished.store(true, Ordering::Relaxed);
                    }
                    Err(_) => {
                        shared.decoder_finished.store(true, Ordering::Relaxed);
                    }
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn resampler_upsamples_mono_44100_to_stereo_48000() {
        let mut resampler = StereoResampler::new(44_100, 48_000);
        let input: Vec<f32> = (0..441).map(|i| (i as f32 / 441.0).sin()).collect();
        let mut out = Vec::new();
        resampler.process_interleaved_to_stereo(&input, 1, &mut out);
        // ~480 stereo frames = ~960 f32 samples
        let out_frames = out.len() / 2;
        assert!(
            (475..=485).contains(&out_frames),
            "Expected ~480 resampled frames, got {out_frames}"
        );
        // Mono -> identical L/R channels
        assert!((out[0] - out[1]).abs() < 1e-6);
    }

    #[test]
    fn symphonia_decodes_generated_wav_file() {
        let mut wav_path = std::env::temp_dir();
        wav_path.push("sonido_phase1_test_tone.wav");

        // Write a minimal 0.1s 440Hz mono PCM16 WAV file
        let sample_rate = 44_100_u32;
        let num_samples = 4410_u32;
        let data_size = num_samples * 2;
        let mut bytes = Vec::with_capacity(44 + data_size as usize);
        bytes.extend_from_slice(b"RIFF");
        bytes.extend_from_slice(&(36 + data_size).to_le_bytes());
        bytes.extend_from_slice(b"WAVEfmt ");
        bytes.extend_from_slice(&16_u32.to_le_bytes());
        bytes.extend_from_slice(&1_u16.to_le_bytes()); // PCM
        bytes.extend_from_slice(&1_u16.to_le_bytes()); // mono
        bytes.extend_from_slice(&sample_rate.to_le_bytes());
        bytes.extend_from_slice(&(sample_rate * 2).to_le_bytes());
        bytes.extend_from_slice(&2_u16.to_le_bytes());
        bytes.extend_from_slice(&16_u16.to_le_bytes());
        bytes.extend_from_slice(b"data");
        bytes.extend_from_slice(&data_size.to_le_bytes());
        for i in 0..num_samples {
            let s = ((2.0 * PI * 440.0 * i as f32 / sample_rate as f32).sin() * 12000.0) as i16;
            bytes.extend_from_slice(&s.to_le_bytes());
        }
        std::fs::write(&wav_path, &bytes).expect("write temp wav");

        let (mut state, dur_ms) = open_file_source(&wav_path, 48_000).expect("open wav");
        assert!((95..=105).contains(&dur_ms), "Expected ~100ms, got {dur_ms}");
        let packet = state.format.next_packet().expect("read wav packet");
        let decoded = state.decoder.decode(&packet).expect("decode wav packet");
        assert!(decoded.frames() > 0);

        let _ = std::fs::remove_file(&wav_path);
    }

    #[test]
    fn symphonia_probes_m4a_without_eof_seek_when_unseekable() {
        let test_path = std::env::temp_dir().join("sonido_test_blinding.m4a");
        if !test_path.exists() {
            return;
        }
        struct PrefixOnlyReader {
            data: Vec<u8>,
            pos: usize,
        }
        impl std::io::Read for PrefixOnlyReader {
            fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
                let avail = self.data.len().saturating_sub(self.pos);
                let n = avail.min(buf.len());
                buf[..n].copy_from_slice(&self.data[self.pos..self.pos + n]);
                self.pos += n;
                Ok(n)
            }
        }
        impl std::io::Seek for PrefixOnlyReader {
            fn seek(&mut self, _: std::io::SeekFrom) -> std::io::Result<u64> {
                Err(std::io::Error::new(
                    std::io::ErrorKind::Unsupported,
                    "unseekable stream",
                ))
            }
        }
        impl symphonia::core::io::MediaSource for PrefixOnlyReader {
            fn is_seekable(&self) -> bool {
                false
            }
            fn byte_len(&self) -> Option<u64> {
                None
            }
        }

        // Only give the FIRST 256 KB of the 3.26 MB M4A file!
        let full = std::fs::read(&test_path).unwrap();
        let prefix = full[..262_144.min(full.len())].to_vec();
        let src = Box::new(PrefixOnlyReader { data: prefix, pos: 0 });
        let (mut fs, _dur) = open_media_source(src, None, Some("m4a"), 48_000)
            .expect("should probe M4A using only first 256KB!");
        let pkt = fs.format.next_packet().expect("should read first audio packet");
        let decoded = fs.decoder.decode(&pkt).expect("should decode first audio frame");
        assert!(decoded.frames() > 0);
    }

    #[test]
    fn pull_audio_engine_renders_pcm_and_advances_clock() {
        let engine = AudioEngine::new(48_000).expect("AudioEngine::new");
        let demo = TrackInfo {
            id: String::from("__sonido_demo_synth__"),
            path: String::from("__sonido_demo_synth__"),
            title: String::from("Sonido Synth Pulse (Demo)"),
            artist: String::from("Built-in Rust Synthesizer"),
            album: String::from("Phase 1 Verification"),
            duration_ms: 120_000,
            cover_data_url: None,
            cover_url: None,
            source: String::from("demo"),
            source_id: None,
            is_demo: true,
            cached: true,
        };
        engine.set_volume(0.25);
        let s0 = engine.play_demo(demo).expect("play_demo");
        assert!(s0.is_playing);
        std::thread::sleep(Duration::from_millis(40));
        let pcm = engine.render_pcm_i16(2048);
        assert_eq!(pcm.len(), 4096);
        assert!(pcm.iter().any(|&s| s != 0), "Expected non-zero demo PCM output");
        let s1 = engine.snapshot();
        assert!(s1.position_ms > 0, "Expected position_ms > 0, got {}", s1.position_ms);
    }
}

fn fft_broadcaster_loop(
    mut fft_cons: HeapCons<f32>,
    shared: Arc<SharedAudioState>,
    event_sink: Arc<Mutex<Option<Arc<dyn AudioEventSink>>>>,
) {
    let mut analyzer = FftAnalyzer::new();
    let mut scratch = [0.0_f32; 2048];
    let mut was_playing = false;
    let mut last_ended_count = shared.ended_count.load(Ordering::Relaxed);
    let mut last_error: Option<String> = None;

    loop {
        thread::sleep(Duration::from_millis(16)); // ~60 Hz

        let sink_opt = event_sink.lock().ok().and_then(|g| g.clone());

        let cur_ended = shared.ended_count.load(Ordering::Relaxed);
        if cur_ended != last_ended_count {
            last_ended_count = cur_ended;
            if let Some(ref sink) = sink_opt {
                sink.on_playback_ended();
            }
        }

        let cur_error = shared.playback_error.lock().ok().and_then(|g| g.clone());
        if cur_error != last_error {
            last_error = cur_error.clone();
            if let (Some(err_msg), Some(ref sink)) = (cur_error, &sink_opt) {
                sink.on_playback_error(err_msg);
            }
        }

        let is_playing = shared.is_playing.load(Ordering::Relaxed);
        let popped = fft_cons.pop_slice(&mut scratch);

        if is_playing && popped >= 2 {
            let even_len = popped - (popped % 2);
            let sr = shared.sample_rate.load(Ordering::Relaxed);
            analyzer.push_stereo_interleaved(&scratch[..even_len]);
            let metrics = analyzer.compute(sr);
            was_playing = true;

            if let Some(ref sink) = sink_opt {
                let track_id = shared
                    .current_track
                    .lock()
                    .ok()
                    .and_then(|g| g.as_ref().map(|t| t.id.clone()));
                sink.on_audio_frame(AudioFrame {
                    track_id,
                    position_ms: shared.position_ms(),
                    duration_ms: shared.duration_ms.load(Ordering::Relaxed),
                    is_playing: true,
                    sub_bass: metrics.sub_bass,
                    bass: metrics.bass,
                    mid: metrics.mid,
                    high: metrics.high,
                    energy: metrics.energy,
                    beat: metrics.beat,
                    spectrum: metrics.spectrum,
                });
            }
        } else if !is_playing && was_playing {
            analyzer.decay();
            let metrics = analyzer.snapshot();
            if metrics.energy < 0.01 {
                was_playing = false;
            }
            if let Some(ref sink) = sink_opt {
                let track_id = shared
                    .current_track
                    .lock()
                    .ok()
                    .and_then(|g| g.as_ref().map(|t| t.id.clone()));
                sink.on_audio_frame(AudioFrame {
                    track_id,
                    position_ms: shared.position_ms(),
                    duration_ms: shared.duration_ms.load(Ordering::Relaxed),
                    is_playing: false,
                    sub_bass: metrics.sub_bass,
                    bass: metrics.bass,
                    mid: metrics.mid,
                    high: metrics.high,
                    energy: metrics.energy,
                    beat: metrics.beat,
                    spectrum: metrics.spectrum,
                });
            }
        }
    }
}
