#!/usr/bin/env python3
"""Build the promo soundtrack: warm piano/pad bed, UI foley, Chinese voiceover."""
from pathlib import Path
import math, wave
import numpy as np
from scipy import signal
from scipy.ndimage import gaussian_filter1d

ROOT = Path(__file__).resolve().parents[2]
AUDIO = ROOT / "promo/audio"
SR = 48000
T = 42.0
N = int(T * SR)

VO_START = [0.45, 3.65, 8.20, 13.25, 19.85, 25.95, 31.75, 36.65]
VO_FILES = ["01_hook.wav","02_brand.wav","03_library.wav","04_styles.wav","05_widget.wav","06_trust.wav","07_price.wav","08_outro.wav"]
CUTS = [3.2, 7.8, 12.9, 19.5, 25.6, 31.4, 36.3]

rng = np.random.default_rng(20261226)

def midi_hz(m): return 440.0 * 2 ** ((m - 69) / 12)

def read_wav_mono(path):
    with wave.open(str(path), 'rb') as w:
        assert w.getframerate() == SR and w.getnchannels() == 1 and w.getsampwidth() == 2, (path, w.getparams())
        x = np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float64) / 32768.0
    return x

def write_wav(path, x):
    x = np.asarray(x)
    if x.ndim == 1: x = np.stack([x, x], axis=1)
    pcm = (np.clip(x, -1, 1) * 32767.0).astype(np.int16)
    with wave.open(str(path), 'wb') as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(pcm.tobytes())

def add_stereo(buf, x, start, gain=1.0, pan=0.0):
    i = int(round(start * SR))
    if i >= len(buf): return
    if i < 0:
        x = x[-i:]; i = 0
    n = min(len(x), len(buf) - i)
    if n <= 0: return
    # Edge fades prevent truncation clicks in one-shot instruments and foley.
    seg = x[:n].astype(np.float64, copy=True)
    nf = min(int(0.022 * SR), n // 2)
    if nf > 0:
        seg[:nf] *= np.linspace(0, 1, nf) ** 2
        seg[-nf:] *= np.linspace(1, 0, nf) ** 2
    # equal-power pan, pan in [-1,1]
    a = (pan + 1) * math.pi / 4
    l = math.cos(a) * gain
    r = math.sin(a) * gain
    buf[i:i+n, 0] += seg * l
    buf[i:i+n, 1] += seg * r

def env_ad(n, a, r):
    e = np.ones(n)
    na = max(1, int(a * SR)); nr = max(1, int(r * SR))
    na = min(na, n); nr = min(nr, n)
    e[:na] *= np.linspace(0, 1, na) ** 1.5
    e[n - nr:] *= np.linspace(1, 0, nr) ** 1.5
    return e

def pluck(freq, dur=1.6, amp=0.16, bright=1.0, hammer=0.02):
    n = int(dur * SR); t = np.arange(n) / SR
    # inharmonic additive piano-like tone
    partials = [(1, 1.0, 1.15), (2, .42*bright, .72), (3, .21*bright, .50), (4, .11*bright, .38), (5, .06*bright, .28), (6, .035*bright, .22)]
    out = np.zeros(n)
    for k, a, tau_scale in partials:
        f = freq * k * (1 + 0.00025 * k * k)
        if f > SR * 0.44: continue
        ph = rng.uniform(0, 2 * np.pi) if k > 1 else 0
        out += a * np.exp(-t / (0.90 * tau_scale)) * np.sin(2 * np.pi * f * t + ph)
    # soft attack + quick decay
    out *= (1 - np.exp(-t / 0.006)) * np.exp(-t / 1.25)
    # hammer / felt noise
    if hammer > 0:
        hn = int(0.018 * SR)
        h = rng.normal(0, 1, hn) * np.exp(-np.arange(hn) / (0.003 * SR))
        h = signal.sosfilt(signal.butter(2, [1400, 5200], btype='bandpass', fs=SR, output='sos'), h)
        out[:hn] += h * hammer * 4
    # tiny stereo-ish detune warmth
    out *= amp
    # release at tail
    nr = int(0.08 * SR); out[-nr:] *= np.linspace(1, 0, nr)
    return out

def pad_chord(notes, dur=3.4, amp=0.055):
    n = int(dur * SR); t = np.arange(n) / SR
    l = np.zeros(n); r = np.zeros(n)
    for j, m in enumerate(notes):
        f = midi_hz(m)
        for side, det in ((0, -0.15), (1, +0.15)):
            ph = rng.uniform(0, 2*np.pi)
            # warm organ/string-like pad, few harmonics
            s = (np.sin(2*np.pi*(f+det)*t + ph) + .22*np.sin(2*np.pi*2*(f+det)*t + ph*.5) + .08*np.sin(2*np.pi*3*(f+det)*t + ph*1.3))
            s *= 1 + .10*np.sin(2*np.pi*(0.11 + j*.017)*t + j)
            if side == 0: l += s
            else: r += s
    e = env_ad(n, 0.7, 0.9)
    return np.stack([l, r], axis=1) * (amp / max(1, len(notes))**0.5) * e[:, None]

def bass_note(midi, dur=2.0, amp=0.15):
    n = int(dur * SR); t = np.arange(n) / SR
    f = midi_hz(midi)
    s = np.sin(2*np.pi*f*t) + .18*np.sin(2*np.pi*2*f*t) + .06*np.sin(2*np.pi*3*f*t)
    e = (1 - np.exp(-t / 0.025)) * np.exp(-t / 1.0)
    nr = int(0.12 * SR); e[-nr:] *= np.linspace(1, 0, nr)
    return s * e * amp

def kick(amp=.22):
    n = int(.32 * SR); t = np.arange(n) / SR
    f = 48 + 64 * np.exp(-t / 0.035)
    phase = 2*np.pi * np.cumsum(f) / SR
    s = np.sin(phase) * np.exp(-t / 0.12)
    click = rng.normal(0, 1, n) * np.exp(-t/0.003) * 0.09
    click = signal.sosfilt(signal.butter(2, 900, 'lowpass', fs=SR, output='sos'), click)
    return (s + click) * amp

def shaker(amp=.05):
    n = int(.10 * SR); t = np.arange(n) / SR
    x = rng.normal(0, 1, n)
    sos = signal.butter(2, [3800, 8200], btype='bandpass', fs=SR, output='sos')
    x = signal.sosfilt(sos, x)
    e = (1 - np.exp(-t / 0.004)) * np.exp(-t / 0.025)
    return x * e * amp * 0.72

def brush(amp=.055):
    n = int(.22 * SR); t = np.arange(n) / SR
    x = rng.normal(0, 1, n)
    x = signal.sosfilt(signal.butter(2, [900, 3300], btype='bandpass', fs=SR, output='sos'), x)
    e = (1 - np.exp(-t/0.009)) * np.exp(-t/0.06)
    return x * e * amp

def chime(freq, dur=1.8, amp=.06):
    n = int(dur * SR); t = np.arange(n) / SR
    s = np.sin(2*np.pi*freq*t) + .38*np.sin(2*np.pi*freq*2.756*t)*np.exp(-t/0.35) + .16*np.sin(2*np.pi*freq*4.07*t)*np.exp(-t/0.22)
    e = (1 - np.exp(-t/0.004)) * np.exp(-t / 0.65)
    return s * e * amp

def pop(freq=1050, amp=.065):
    n = int(.11 * SR); t = np.arange(n) / SR
    f = freq * (0.72 + 0.45*np.exp(-t / 0.018))
    s = np.sin(2*np.pi * np.cumsum(f)/SR) * np.exp(-t/0.03)
    click = rng.normal(0, 1, n) * np.exp(-t/0.003) * .12
    click = signal.sosfilt(signal.butter(2, 3800, 'lowpass', fs=SR, output='sos'), click)
    s += click
    return s * amp

def tick(amp=.045):
    n = int(.07 * SR); t = np.arange(n) / SR
    s = np.sin(2*np.pi*1750*t) * np.exp(-t/0.012) + .5*np.sin(2*np.pi*2630*t)*np.exp(-t/0.007)
    return s * amp

def whoosh(dur=0.58, amp=.075, reverse=False):
    n = int(dur * SR); t = np.arange(n) / SR
    x = rng.normal(0, 1, n)
    # bandpass with simple lowpass-to-highpass blend
    lo = signal.sosfilt(signal.butter(2, 320, 'lowpass', fs=SR, output='sos'), x)
    hi = signal.sosfilt(signal.butter(2, [700, 4600], btype='bandpass', fs=SR, output='sos'), x)
    hi = signal.sosfilt(signal.butter(4, 5600, 'lowpass', fs=SR, output='sos'), hi)
    u = t / dur
    if reverse: u = 1-u
    s = lo*(1-u)**2 * 0.55 + hi*(0.16 + 0.84*np.sin(np.pi*u)**1.6)
    e = np.sin(np.pi * np.clip(t / dur, 0, 1)) ** 2
    s = s * e * amp * 0.72
    # pan sweep
    pan = np.linspace(-.65, .65, n) if not reverse else np.linspace(.65, -.65, n)
    a = (pan + 1) * np.pi / 4
    return np.stack([s*np.cos(a), s*np.sin(a)], axis=1)

def make_reverb_ir(dur=2.4, decay=0.55):
    n = int(dur * SR); t = np.arange(n) / SR
    ir = rng.normal(0, 1, (n, 2)) * np.exp(-t / decay)[:, None]
    # soften highs, remove mud
    sos = signal.butter(2, [220, 6200], btype='bandpass', fs=SR, output='sos')
    ir = signal.sosfilt(sos, ir, axis=0)
    # early reflections
    ir[:int(0.03*SR)] *= np.linspace(0.0, 1.0, int(0.03*SR))[:, None]
    ir /= np.sqrt((ir**2).sum(axis=0, keepdims=True))
    return ir

def reverb(st, ir, wet=0.22):
    out = np.zeros_like(st)
    for c in range(2):
        w = signal.fftconvolve(st[:, c], ir[:, c], mode='full')[:len(st)]
        out[:, c] = st[:, c] + wet * w
    return out

# ---------- build music bed ----------
music = np.zeros((N, 2), dtype=np.float64)
piano_bus = np.zeros_like(music)
pad_bus = np.zeros_like(music)
drum_bus = np.zeros_like(music)
bass_bus = np.zeros_like(music)
fx_bus = np.zeros_like(music)

beat = 60.0 / 74.0          # 0.8108s
bar = beat * 4.0            # 3.243s
# chords in F major, 8-bar loop; (pad notes, arp notes, bass root)
prog = [
    ([53,57,60,64,67], [65,69,72,76,79], 41),      # Fmaj9
    ([57,60,64,67],    [69,72,76,79,76], 45),      # Am7
    ([50,57,60,64,65], [62,69,72,76,77], 38),      # Dm9
    ([58,62,65,69],    [65,70,74,77,74], 46),      # Bbmaj7
    ([53,57,60,64,67], [65,69,72,76,79], 41),      # Fmaj9
    ([48,55,60,62,64], [64,67,72,74,76], 48),      # Cadd9
    ([50,57,60,65],    [62,69,72,77,72], 38),      # Dm7
    ([58,62,65,69,72], [65,70,74,77,81], 46),      # Bbmaj9
]
# Pad chords, entire track with fades
n_bars = int(math.ceil(T / bar)) + 1
for bi in range(n_bars):
    pad_notes, arp_notes, root = prog[bi % len(prog)]
    st = bi * bar
    dur = bar + 0.85
    if st > T: break
    p = pad_chord(pad_notes, dur=dur, amp=0.16)
    add_stereo(pad_bus, p[:,0], st, gain=1.0, pan=0.0)
    # add_stereo pans mono; instead add stereo directly
    i=int(round(st*SR)); m=min(len(p), N-i)
    if m>0: pad_bus[i:i+m] += p[:m]

# Arpeggio + melody
arp_pattern = [(0,0,.85),(0.5,1,.62),(1,2,.74),(1.5,3,.58),(2,4,.76),(2.5,3,.54),(3,1,.66),(3.5,2,.55)]
melody_notes = {0:76, 2:77, 4:81, 6:79, 8:76, 10:72, 12:74, 14:76, 16:74, 18:72, 20:69} # midi, sparse
for bi in range(n_bars):
    pad_notes, arp_notes, root = prog[bi % len(prog)]
    st = bi * bar
    if st > T - 0.3: break
    # skip some arp notes in intro, thin further in outro
    for k,(boff, idx, vel) in enumerate(arp_pattern):
        ts = st + boff * beat
        if ts < 0.18 or ts > T - 0.25: continue
        # intro: only every other beat before 3.2; outro after 36.3 only half
        if ts < 3.2 and k not in (0,2,4,6): continue
        if ts > 36.4 and k not in (0,3,4,7): continue
        if bi % 4 == 3 and k == 7 and ts > 6: continue   # breathe at phrase ends
        note = arp_notes[idx % len(arp_notes)]
        # lift final bars slightly, soft velocity humanize
        v = vel * (0.92 + 0.14 * rng.random())
        if ts > 36.3: v *= 0.9
        a = 0.17 * v
        x = pluck(midi_hz(note), dur=1.9, amp=a, bright=0.85, hammer=0.014)
        pan = math.sin(k * 1.37 + bi * .4) * .28
        add_stereo(piano_bus, x, ts, gain=1.0, pan=pan)
        # left-hand soft root/fifth on beats 1 and 3 (octave below/above)
        if k in (0, 4):
            bass_arp = root + 24 + (7 if k == 4 else 0)
            x2 = pluck(midi_hz(bass_arp), dur=2.2, amp=0.085 * vel, bright=0.6, hammer=0.0)
            add_stereo(piano_bus, x2, ts, gain=1.0, pan=-0.12 if k==0 else 0.12)
        if ts < 3.2 or ts > 36.3:
            # airy chime sparkle at phrase starts
            if k == 0 and (bi % 2 == 0):
                add_stereo(piano_bus, chime(midi_hz(note + 12), dur=2.2, amp=0.018), ts, gain=1.0, pan=0.35 * (1 if bi%4==0 else -1))

# Sparse melody (very soft bell / high piano)
for bi, m in melody_notes.items():
    ts = bi * bar + (bi % 2) * beat * 0.5
    if ts < 3.2 or ts > 37.0: continue
    note = m + 12
    x = chime(midi_hz(note), dur=2.6, amp=0.033)
    add_stereo(piano_bus, x, ts, gain=1.0, pan=0.22 * math.sin(bi))

# Bass
for bi in range(n_bars):
    pad_notes, arp_notes, root = prog[bi % len(prog)]
    st = bi * bar
    if st < 2.6 or st > 39.2: continue
    for b in (0, 2):
        ts = st + b * beat
        if ts < 3.1 or ts > 38.9: continue
        x = bass_note(root, dur=1.65, amp=0.105 if b == 0 else 0.08)
        add_stereo(bass_bus, x, ts, gain=1.0, pan=0.0)

# Drums: from 3.25 to 36.3, light; final soft hit at 36.3
for bi in range(n_bars):
    st = bi * bar
    if st < 3.0 or st > 36.4: continue
    for b in range(4):
        ts = st + b * beat
        if ts < 3.25 or ts > 36.2: continue
        if b in (0, 2):
            add_stereo(drum_bus, kick(.16 if b==0 else .12), ts, gain=1.0, pan=0.0)
        if b in (1, 3):
            add_stereo(drum_bus, brush(.048), ts, gain=1.0, pan=0.14)
        # eighth-note shakers
        for off in (.5,):
            if ts + off*beat < 36.25:
                add_stereo(drum_bus, shaker(.034 * (1.0 if b in (1,3) else .7)), ts + off*beat, gain=1.0, pan=-.22 if (b%2==0) else .22)
# tiny pickup at bar ends
for bi in range(n_bars):
    st = bi * bar
    ts = st + 3.5 * beat
    if 3.3 < ts < 36.1 and bi % 2 == 1:
        add_stereo(drum_bus, shaker(.03), ts, gain=1.0, pan=.18)

# ---------- foley / transitions ----------
for i, c in enumerate(CUTS):
    # soft whoosh centred on cut, alternate direction
    w = whoosh(0.62, amp=0.055 if i in (0,3,6) else 0.042, reverse=(i % 2 == 1))
    add_stereo(fx_bus, w[:,0], c-0.34, gain=1.0, pan=-0.30)
    add_stereo(fx_bus, w[:,1], c-0.34, gain=1.0, pan=0.30)
    # scene chime (F major pentatonic-ish)
    chime_notes = [81, 84, 89, 88, 84, 89, 81]
    add_stereo(fx_bus, chime(midi_hz(chime_notes[i]), dur=2.2, amp=0.04), c+0.02, gain=1.0, pan=(-.22 if i%2==0 else .22))

# UI pops aligned with visual beats
pop_events = [
    (0.84, 980, .036), (1.56, 1240, .036),
    (4.34, 900, .030), (5.04, 1170, .026),
    (8.05, 820, .034), (9.12, 1040, .030), (9.82, 1180, .030), (10.52, 1320, .030), (11.22, 1460, .030),
    (13.25, 880, .036), (14.27, 990, .036), (15.30, 1110, .038),
    (19.56, 820, .036), (22.34, 1080, .038), (23.52, 1280, .030), (24.38, 1430, .032),
    (25.82, 880, .036), (26.92, 990, .036), (28.28, 1110, .036), (29.44, 1240, .038),
    (31.56, 760, .048), (32.28, 1020, .042), (33.48, 1380, .036), (34.42, 1480, .036),
    (37.88, 960, .042), (39.46, 1220, .040)
]
for ts, f, a in pop_events:
    add_stereo(fx_bus, pop(f, a * 0.86), ts, gain=1.0, pan=rng.uniform(-.25,.25))
# check ticks in receipt
for ts in (33.52, 34.46):
    add_stereo(fx_bus, tick(.05), ts, gain=1.0, pan=.18)
# final logo accent
add_stereo(fx_bus, chime(midi_hz(89), dur=3.0, amp=.030), 36.5, gain=1.0, pan=-.18)
add_stereo(fx_bus, chime(midi_hz(93), dur=2.8, amp=.022), 36.72, gain=1.0, pan=.22)

# ---------- reverb buses ----------
ir = make_reverb_ir(2.6, 0.62)
piano_bus = reverb(piano_bus, ir, .27)
pad_bus = reverb(pad_bus, ir, .35)
fx_bus = reverb(fx_bus, ir, .32)
# drums/bass stay dry but add slight room to drums
drum_bus = reverb(drum_bus, ir, .08)

music = piano_bus + pad_bus * .52 + drum_bus + bass_bus + fx_bus * .85

# gentle high shelf/lowpass smoothing + global fades
sos_lp = signal.butter(1, 12000, 'lowpass', fs=SR, output='sos')
music = signal.sosfilt(sos_lp, music, axis=0)
t_all = np.arange(N) / SR
fade = np.ones(N)
fade *= np.clip(t_all / 1.2, 0, 1) ** 1.2
fade *= np.clip((T - t_all) / 2.2, 0, 1) ** 1.3
music *= fade[:, None]

# normalize music pre-duck: target RMS around 0.075 (about -22.5 dBFS)
rms_m = np.sqrt(np.mean(music**2) + 1e-12)
music *= (0.080 / rms_m)

# ---------- voiceover ----------
voice = np.zeros((N, 2), dtype=np.float64)
active = np.zeros(N, dtype=np.float64)
vo_info = []
for ts, fn in zip(VO_START, VO_FILES):
    x = read_wav_mono(AUDIO / fn)
    # remove DC, gentle highpass 70 Hz, normalize peak then RMS-level
    x = signal.sosfilt(signal.butter(2, 75, 'highpass', fs=SR, output='sos'), x)
    # peak & rms
    peak = np.max(np.abs(x)) + 1e-9
    rms = np.sqrt(np.mean(x**2)) + 1e-9
    # target: consistent perceived loudness, peak ceiling .80
    gain = 0.155 / rms
    gain = min(gain, 0.80 / peak)
    x = x * gain
    # short fades
    n = len(x); na = int(.012*SR); nr = int(.03*SR)
    x[:na] *= np.linspace(0,1,na); x[-nr:] *= np.linspace(1,0,nr)
    i = int(round(ts * SR)); m = min(n, N - i)
    voice[i:i+m, 0] += x[:m]; voice[i:i+m, 1] += x[:m]
    active[i:i+m] = 1.0
    vo_info.append((fn, ts, ts + n / SR, rms, gain))
    print(f"VO {fn}: {ts:.2f} -> {ts+n/SR:.2f} sec, raw_rms={rms:.4f}, gain={gain:.2f}")

# smooth active mask into ducking envelope
duck_env = gaussian_filter1d(active, sigma=0.18 * SR, mode='constant')
duck_env = np.clip(duck_env * 1.15, 0, 1)
duck_gain = 1.0 - 0.46 * duck_env
music_ducked = music * duck_gain[:, None]

# maybe add subtle room/air to voice? keep clean.
voice = signal.sosfilt(signal.butter(4, 9800, 'lowpass', fs=SR, output='sos'), voice, axis=0)

mix = music_ducked + voice
# soft clip safety
mix = np.tanh(mix * 1.02) / 1.02

# save stems & mix
AUDIO.mkdir(exist_ok=True)
write_wav(AUDIO / "music.wav", music_ducked)
write_wav(AUDIO / "voice.wav", voice)
write_wav(AUDIO / "mix_raw.wav", mix)
print("music rms", np.sqrt(np.mean(music_ducked**2)), "voice rms", np.sqrt(np.mean(voice**2)), "mix peak", np.max(np.abs(mix)))
print("saved", AUDIO / "mix_raw.wav")
