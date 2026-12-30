"""Prepares the key sounds: real recordings, trimmed to their first instant, mono, evenly loud, small.

usage: python tools/make_sounds.py ANDROID_DIR KBSIM_DIR OUT_DIR
ANDROID_DIR holds Keypress*.ogg from AOSP frameworks/base/data/sounds/effects (Apache-2.0),
KBSIM_DIR holds blackink_BACKSPACE.mp3 from github.com/tplai/kbsim (MIT, Copyright (c) Thomas Lai).
"""
import os, subprocess, sys
import numpy as np
android, kbsim, out = sys.argv[1:4]
RATE = 44100

def read(path):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-ac', '1', '-ar', str(RATE), '-f', 'f32le', '-'], capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.float32).copy()

def trim(a, seconds):
    # MP3 files start with silence, which would be heard as a slow keyboard.
    loud = np.nonzero(np.abs(a) > np.abs(a).max() * .04)[0]
    a = a[max(0, loud[0] - int(.0015 * RATE)):][:int(seconds * RATE)]
    fade = min(len(a) // 3, int(.03 * RATE))
    a[-fade:] *= np.linspace(1, 0, fade) ** 2
    a[:32] *= np.linspace(0, 1, 32)
    return a

def loudness(a):
    n = int(.02 * RATE)
    return max(np.sqrt(np.mean(a[i:i + n] ** 2)) for i in range(0, max(1, len(a) - n), n // 2))

def save(pack, sounds, level=.16):
    os.makedirs(f'{out}/{pack}', exist_ok=True)
    key = np.mean([loudness(a) for n, a in sounds.items() if n.startswith('key')])
    gain = min(level / key, .97 / max(np.abs(a).max() for a in sounds.values()))
    for name, a in sounds.items():
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'f32le', '-ar', str(RATE), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '3', '-map_metadata', '-1',
                        f'{out}/{pack}/{name}.ogg'], input=(a * gain).astype(np.float32).tobytes(), check=True)

for pack, head in dict(android_classic='old_', android_soft='and_14_', android_light='and_49_', android_bright='and_120_', android_modern='and_').items():
    get = lambda k: trim(read(f'{android}/{head}{k}.ogg'), .25)
    save(pack, dict(key1=get('Standard'), delete=get('Delete'), enter=get('Return'), space=get('Spacebar')))

def tock(a, peak, decay):
    """A real key made short, round and soft, in the manner of a phone's tap: [peak] in Hz, [decay] in seconds."""
    f = np.abs(np.fft.rfft(a, 16384)); hz = np.fft.rfftfreq(16384, 1 / RATE)
    pitch = peak / hz[np.argmax(f)]
    a = np.interp(np.arange(0, len(a) - 1, pitch), np.arange(len(a)), a).astype(np.float32)
    n = int(.034 * RATE)
    a = a[max(0, np.argmax(np.abs(a)) - int(.0012 * RATE)):][:n]
    # Little above the note itself: the brightness there is what sounds hard.
    f = np.fft.rfft(a, 8192); hz = np.fft.rfftfreq(8192, 1 / RATE)
    f *= 1 / (1 + (hz / peak / 1.35) ** 6) / (1 + (peak / 2.6 / np.maximum(hz, 1)) ** 4)
    a = np.fft.irfft(f, 8192)[:n]
    a = a * np.exp(-np.arange(len(a)) / RATE / decay)
    # It swells in over a millisecond and a half instead of striking.
    rise = int(.0015 * RATE)
    a[:rise] *= .5 - .5 * np.cos(np.linspace(0, np.pi, rise)); a[-200:] *= np.linspace(1, 0, 200)
    return np.concatenate([a, np.zeros(int(.02 * RATE))]).astype(np.float32)
base = trim(read(f'{kbsim}/blackink_BACKSPACE.mp3'), .2)
save('phone_tap', dict(key1=tock(base, 1150, .0050), delete=tock(base, 620, .0065), enter=tock(base, 860, .0056), space=tock(base, 860, .0056)), .075)
