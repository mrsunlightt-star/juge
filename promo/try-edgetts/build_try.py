#!/usr/bin/env python3
"""Edge TTS tryout: align Edge voices to the existing 42s promo, remix, and mux.
Does not modify the main promo deliverables."""
from pathlib import Path
import json, re, subprocess, wave, math, shutil
import numpy as np
from scipy import signal
from scipy.ndimage import gaussian_filter1d, minimum_filter1d

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
RAW = HERE / "raw"
AUDIO_OUT = HERE / "audio"
MIX_OUT = AUDIO_OUT / "mixes"
MIX_OUT.mkdir(parents=True, exist_ok=True)
VIDEO_SRC = ROOT / "promo/juge-promo-1080x1920.mp4"

SR = 48000
T = 42.0
N = int(round(T * SR))
SEGS = ["01_hook","02_brand","03_library","04_styles","05_widget","06_trust","07_price","08_outro"]
STARTS = [0.45, 3.65, 8.20, 13.25, 19.74, 25.95, 31.55, 36.65]
MAX_ENDS = [3.02, 7.72, 12.82, 19.40, 25.52, 31.30, 36.24, 41.45]
VARIANTS = {
    "xiaoxiao": {"voice":"zh-CN-XiaoxiaoNeural", "rate":"+18%", "pitch":"-2Hz", "label":"晓晓 · 温暖女声"},
    "xiaoyi":   {"voice":"zh-CN-XiaoyiNeural",   "rate":"+20%", "pitch":"-3Hz", "label":"晓伊 · 清亮女声"},
    "yunxi":    {"voice":"zh-CN-YunxiNeural",    "rate":"+20%", "pitch":"-2Hz", "label":"云希 · 阳光男声"},
    "yunyang":  {"voice":"zh-CN-YunyangNeural",  "rate":"+22%", "pitch":"+0Hz", "label":"云扬 · 播音男声"},
}

def run(cmd):
    p = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if p.returncode != 0:
        raise RuntimeError(f"cmd failed: {' '.join(map(str,cmd))}\n{p.stderr[-2000:]}")
    return p

def load_stereo(path):
    raw = subprocess.check_output(["ffmpeg","-v","error","-i",str(path),"-ar",str(SR),"-ac","2","-f","f32le","-"])
    return np.frombuffer(raw, dtype=np.float32).reshape(-1, 2).astype(np.float64)

def load_mono(path):
    raw = subprocess.check_output(["ffmpeg","-v","error","-i",str(path),"-ar",str(SR),"-ac","1","-f","f32le","-"])
    return np.frombuffer(raw, dtype=np.float32).astype(np.float64)

def save_wav(path, x, sr=SR):
    x = np.asarray(x, dtype=np.float64)
    if x.ndim == 1: x = np.stack([x, x], axis=1)
    x = np.clip(x, -1.0, 1.0)
    pcm = (x * 32767.0).astype(np.int16)
    with wave.open(str(path), "wb") as w:
        w.setnchannels(x.shape[1]); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes(pcm.tobytes())

def trim_silence(x, sr=SR, thr=0.005, pad_start=0.035, pad_end=0.07):
    idx = np.where(np.abs(x) > thr)[0]
    if len(idx) == 0: return x
    s = max(0, idx[0] / sr - pad_start)
    e = min(len(x) / sr, idx[-1] / sr + pad_end)
    y = x[int(round(s * sr)):int(round(e * sr))].copy()
    nf = min(int(0.012 * sr), len(y) // 2)
    if nf:
        y[:nf] *= np.linspace(0, 1, nf)
        y[-nf:] *= np.linspace(1, 0, nf)
    return y

def stretch_atempo(x, factor, tmp_in, tmp_out):
    """Time-compress with ffmpeg atempo (factor > 1 = faster), pitch preserved."""
    if factor <= 1.005: return x
    save_wav(tmp_in, x, SR)
    run(["ffmpeg","-y","-loglevel","error","-i",str(tmp_in),"-af",f"atempo={factor:.4f}","-ar",str(SR),"-ac","1",str(tmp_out)])
    return load_mono(tmp_out)

def soft_limit(x, ceiling=0.94, look_ms=4.0, smooth_ms=1.8):
    """Transparent peak limiter: only pulls down rare transients above the ceiling."""
    needed = np.minimum(1.0, ceiling / (np.abs(x) + 1e-12))
    k = max(1, int(look_ms * 1e-3 * SR))
    gr = minimum_filter1d(needed, size=2 * k + 1, mode="nearest")
    gr = gaussian_filter1d(gr, sigma=smooth_ms * 1e-3 * SR, mode="nearest")
    y = x * np.minimum(gr, 1.0)
    over = np.abs(y) > ceiling
    y[over] = np.sign(y[over]) * ceiling
    return y

def process_voice_track(raw_voice_path, out_path, name):
    # EQ / de-ess / gentle compression / EBU-normalize for consistent levels across Edge voices.
    af = (
        "highpass=f=85,"
        "equalizer=f=250:t=q:w=1.0:g=-1.5,"
        "equalizer=f=850:t=q:w=1.2:g=-1.0,"
        "equalizer=f=3200:t=q:w=1.0:g=1.8,"
        "highshelf=f=7800:t=q:w=0.7:g=-1.8,"
        "deesser=i=0.35:m=0.5:f=0.42,"
        "acompressor=threshold=-17dB:ratio=2.6:attack=5:release=95:knee=5:makeup=2.0,"
        "loudnorm=I=-18:TP=-2.5:LRA=7"
    )
    run(["ffmpeg","-y","-loglevel","error","-i",str(raw_voice_path),"-af",af,"-ar",str(SR),"-ac","1",str(out_path)])
    y = load_mono(out_path)
    # normalize active speech RMS to the original promo's level, taming only rare peaks
    active = y[np.abs(y) > 0.004]
    rms = np.sqrt(np.mean(active ** 2)) + 1e-9
    y = y * (0.155 / rms)
    y = soft_limit(y, ceiling=0.94)
    # tiny, subtle room glue (synthetic short IR)
    rng = np.random.default_rng(22)
    n_ir = int(0.9 * SR); t_ir = np.arange(n_ir) / SR
    ir = rng.normal(0, 1, n_ir) * np.exp(-t_ir / 0.20)
    ir = signal.sosfilt(signal.butter(2, [350, 5200], btype="bandpass", fs=SR, output="sos"), ir)
    ir[:int(0.018 * SR)] *= np.linspace(0, 1, int(0.018 * SR))
    ir /= np.sqrt(np.sum(ir ** 2)) + 1e-9
    wet = signal.fftconvolve(y, ir, mode="full")[:len(y)]
    y = y + 0.025 * wet
    y = soft_limit(y, ceiling=0.95)
    save_wav(out_path, y, SR)
    return y

def build_voice(variant):
    meta = json.loads((HERE / "candidates.json").read_text())[variant]
    track = np.zeros(N, dtype=np.float64)
    active = np.zeros(N, dtype=np.float64)
    seg_info = []
    tmp_in = RAW / f"_tmp_atempo_{variant}_in.wav"
    tmp_out = RAW / f"_tmp_atempo_{variant}_out.wav"
    for i, name in enumerate(SEGS):
        wav = RAW / f"{variant}_{name}.wav"
        x = load_mono(wav)
        x = trim_silence(x)
        dur = len(x) / SR
        max_dur = MAX_ENDS[i] - STARTS[i]
        applied = 1.0
        if dur > max_dur - 0.02:
            applied = min(1.10, dur / (max_dur - 0.02))
            x = stretch_atempo(x, applied, tmp_in, tmp_out)
            dur = len(x) / SR
        # safety second pass
        if dur > max_dur:
            applied *= dur / (max_dur - 0.01)
            x = stretch_atempo(x, applied, tmp_in, tmp_out)
            dur = len(x) / SR
        i0 = int(round(STARTS[i] * SR)); i1 = min(N, i0 + len(x))
        track[i0:i1] += x[:i1 - i0]
        active[i0:i1] = 1.0
        seg_info.append({"name": name, "start": STARTS[i], "end": round(STARTS[i] + dur, 2), "dur": round(dur, 2), "atempo": round(applied, 3)})
    tmp_in.unlink(missing_ok=True)
    tmp_out.unlink(missing_ok=True)
    # avoid 16-bit hard clipping before the voice-processing chain
    pk = np.max(np.abs(track)) + 1e-9
    if pk > 0.98: track *= 0.98 / pk
    save_wav(RAW / f"{variant}_voice_rawtrack.wav", track, SR)
    v = process_voice_track(RAW / f"{variant}_voice_rawtrack.wav", AUDIO_OUT / f"{variant}_voice_processed.wav", variant)
    return v, active, seg_info

def loudness_stats(path):
    p = subprocess.run(["ffmpeg","-hide_banner","-i",str(path),"-filter_complex","ebur128=peak=true","-f","null","-"], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    txt = p.stderr
    I = float(re.findall(r"Integrated loudness:\s+I:\s+(-?[\d.]+) LUFS", txt)[-1])
    TP = float(re.findall(r"True peak:\s+Peak:\s+(-?[\d.]+) dBFS", txt)[-1])
    LRA = float(re.findall(r"Loudness range:\s+LRA:\s+(-?[\d.]+) LU", txt)[-1])
    return I, TP, LRA

def normalize_loudness(x, target=-14.0, tp=-1.2):
    """Linear-gain loudness normalization to target LUFS, respecting true-peak ceiling."""
    tmp = MIX_OUT / "_tmp_norm.wav"
    save_wav(tmp, x, SR)
    I, TP, LRA = loudness_stats(tmp)
    gain_db = target - I
    # Keep some safety margin under true peak; ffmpeg true peak is approximate.
    if TP + gain_db > tp:
        gain_db = tp - TP
    x = x * (10 ** (gain_db / 20.0))
    tmp.unlink(missing_ok=True)
    return x, gain_db

def build_real_music(duck_env, variant=None):
    # Mixkit "Piano Reflections" — downloaded as an excerpt and shaped for this 42s cut.
    src = AUDIO_OUT / "mixkit_piano_reflections.mp3"
    if not src.exists():
        raise FileNotFoundError(src)
    proc = AUDIO_OUT / "_mixkit_22_42s.wav"
    run(["ffmpeg","-y","-loglevel","error","-ss","0","-t",str(T),"-i",src,
         "-af","highpass=f=90,equalizer=f=260:t=q:w=1.0:g=-1.2,equalizer=f=3000:t=q:w=1.0:g=-0.8,"
              "acompressor=threshold=-15dB:ratio=1.8:attack=15:release=180:makeup=1,"
              "afade=t=in:st=0:d=0.8,afade=t=out:st=39.2:d=2.8",
         "-ar",str(SR),"-ac","2",str(proc)])
    m = load_stereo(proc)
    if len(m) < N: m = np.vstack([m, np.zeros((N-len(m),2))])
    m = m[:N]
    duck_gain = 1.0 - 0.46 * duck_env
    m_duck = m * duck_gain[:, None]
    rms = np.sqrt(np.mean(m_duck ** 2)) + 1e-9
    m_duck *= 0.056 / rms
    return m_duck

def mix_voice_music(voice, music, out_wav, label=""):
    if voice.ndim == 1:
        voice = np.stack([voice, voice], axis=1)
    mix = (voice + music) * 0.98
    # gentle edge fades before loudness mastering
    nf_in = int(0.20 * SR); nf_out = int(1.0 * SR)
    mix[:nf_in] *= np.linspace(0, 1, nf_in)[:, None] ** 1.3
    mix[-nf_out:] *= np.linspace(1, 0, nf_out)[:, None] ** 1.3
    # Iterative linear gain + true-peak limiter to land on -14.0 LUFS / <= -1.2 dBTP.
    target, ceil_db = -14.0, -1.2
    ceiling = 10 ** (ceil_db / 20.0)
    tmp_pre = MIX_OUT / "_premaster.wav"
    gain_db_total = 0.0
    for it in range(4):
        save_wav(tmp_pre, mix, SR)
        I, TP, LRA = loudness_stats(tmp_pre)
        delta = target - I
        if abs(delta) < 0.12 and TP <= ceil_db + 0.15:
            break
        # apply the needed gain; limiter handles peaks
        g = 10 ** (min(delta, 4.0) / 20.0)
        mix = mix * g
        gain_db_total += 20 * np.log10(g)
        save_wav(tmp_pre, mix, SR)
        run(["ffmpeg","-y","-loglevel","error","-i",str(tmp_pre),"-af",
             f"alimiter=level_in=1:level_out=1:limit={ceiling:.4f}:attack=5:release=50:asc=1:level=0:latency=1",
             "-ar",str(SR),"-ac","2",str(out_wav)])
        mix = load_stereo(out_wav)
    save_wav(out_wav, mix, SR)
    I, TP, LRA = loudness_stats(out_wav)
    print(f"MIX {label}: {I:.1f} LUFS, TP {TP:.1f} dBFS, LRA {LRA:.1f} LU (gain {gain_db_total:+.1f} dB)")
    tmp_pre.unlink(missing_ok=True)
    return mix, (I, TP, LRA)

def encode_mp3(wav, mp3):
    run(["ffmpeg","-y","-loglevel","error","-i",str(wav),"-codec:a","libmp3lame","-b:a","256k","-ar","48000",str(mp3)])

def mux_video(wav, out_mp4):
    run(["ffmpeg","-y","-loglevel","error","-i",str(VIDEO_SRC),"-i",str(wav),"-map","0:v:0","-map","1:a:0",
         "-c:v","copy","-c:a","aac","-b:a","256k","-ar","48000","-ac","2","-shortest","-movflags","+faststart",str(out_mp4)])

def main():
    synth_music = load_stereo(AUDIO_OUT / "music_synth_ducked.wav")
    if len(synth_music) < N: synth_music = np.vstack([synth_music, np.zeros((N-len(synth_music),2))])
    synth_music = synth_music[:N].copy()

    results = {}
    for variant in VARIANTS:
        voice, active, seg_info = build_voice(variant)
        # voice envelope for ducking real music
        duck_env = gaussian_filter1d(active, sigma=0.18 * SR, mode="constant")
        duck_env = np.clip(duck_env * 1.15, 0, 1)
        print(f"\n{variant} {VARIANTS[variant]['label']}")
        for s in seg_info: print(" ", s)
        # 1) synth BGM (already ducked; add tiny extra safety)
        m_synth = synth_music * (1.0 - 0.10 * duck_env)[:, None]
        wav1 = MIX_OUT / f"{variant}_synth.wav"
        mix1, stats1 = mix_voice_music(voice, m_synth, wav1, f"{variant}+synth")
        encode_mp3(wav1, AUDIO_OUT / f"audition_{variant}_synth.mp3")
        # 2) real stock BGM
        m_real = build_real_music(duck_env)
        wav2 = MIX_OUT / f"{variant}_mixkit.wav"
        mix2, stats2 = mix_voice_music(voice, m_real, wav2, f"{variant}+mixkit")
        encode_mp3(wav2, AUDIO_OUT / f"audition_{variant}_mixkit.mp3")
        results[variant] = {"label": VARIANTS[variant]["label"], "segments": seg_info,
                            "synth": {"I": stats1[0], "TP": stats1[1], "LRA": stats1[2]},
                            "mixkit": {"I": stats2[0], "TP": stats2[1], "LRA": stats2[2]}}
        # mux selected full videos
        if variant == "xiaoxiao":
            mux_video(wav1, HERE / "juge-edgetts-xiaoxiao-synth.mp4")
            mux_video(wav2, HERE / "juge-edgetts-xiaoxiao-mixkit.mp4")
        if variant == "xiaoyi":
            mux_video(wav2, HERE / "juge-edgetts-xiaoyi-mixkit.mp4")
        if variant == "yunxi":
            mux_video(wav2, HERE / "juge-edgetts-yunxi-mixkit.mp4")
    (HERE / "mix_report.json").write_text(json.dumps(results, ensure_ascii=False, indent=2))
    print("\nwrote mixes and report")

if __name__ == "__main__":
    main()
