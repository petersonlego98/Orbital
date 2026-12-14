"""Convert a generated music clip into a seamless in-game loop.

Usage: python tools/lyria_loop.py <input.mp3> <output.ogg> [seconds=30] [--sting]

Longer clips are not cut at the head: the best-scoring window (energy rich in
detail, discounted by how rough the loop seam would be) is selected first, then
the last 500 ms crossfade into the opening and the final 30 ms settle onto the
first sample value so the loop point is click-free. Peak-normalizes to 0.89.
--sting: one-shot instead - best window, last 30% fades out to silence, no loop seam.
Requires soundfile + imageio-ffmpeg (pip install soundfile imageio-ffmpeg).
"""
import os
import subprocess
import sys

import numpy as np
import soundfile as sf


def best_window(data, sr, n):
    """Start sample of the most detailed loopable window: energy discounted by seam roughness."""
    mono = data.mean(axis=1)
    hop = sr  # 1-second steps
    seam_len = int(0.25 * sr)
    best_start, best_score = 0, -1.0
    # cumulative energy for fast window means
    csum = np.concatenate([[0.0], np.cumsum(mono ** 2)])
    for start in range(0, len(data) - n + 1, hop):
        mean_rms = np.sqrt(max(csum[start + n] - csum[start], 0.0) / n)
        head = mono[start:start + seam_len]
        tail = mono[start + n - seam_len:start + n]
        seam = float(np.mean(np.abs(head - tail))) / (mean_rms + 1e-9)
        score = mean_rms * np.exp(-2.0 * seam)
        if score > best_score:
            best_score, best_start = score, start
    return best_start


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    sting = "--sting" in sys.argv
    if len(args) < 2:
        print(__doc__)
        return 1
    src, dst = args[0], args[1]
    seconds = float(args[2]) if len(args) > 2 else 30.0

    data, sr = sf.read(src)
    if data.ndim == 1:
        data = np.column_stack([data, data])
    n = int(seconds * sr)
    start = best_window(data, sr, n) if len(data) > n else 0
    if len(data) >= n:
        seg = data[start:start + n].copy()
    else:  # shorter than target: tile the clip to fill, seam handled below
        reps = int(np.ceil(n / len(data)))
        seg = np.tile(data, (reps, 1))[:n].copy()
    print(f"window start={start / sr:.1f}s of {len(data) / sr:.1f}s")

    if sting:
        fade = int(0.3 * n)
        seg[-fade:] *= np.linspace(1, 0, fade)[:, None]
    else:
        xf = min(int(0.5 * sr), n // 4)
        w = np.linspace(0, 1, xf)[:, None]
        seg[-xf:] = seg[-xf:] * (1 - w) + seg[:xf] * w
        settle = int(0.03 * sr)
        w2 = np.linspace(0, 1, settle)[:, None]
        seg[-settle:] = seg[-settle:] * (1 - w2) + seg[0] * w2

    peak = np.max(np.abs(seg))
    if peak > 0:
        seg = seg / peak * 0.89

    import tempfile
    wav = os.path.join(tempfile.gettempdir(), "lyria-loop.wav")
    sf.write(wav, seg, sr, format="WAV", subtype="PCM_16")
    import imageio_ffmpeg
    r = subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), "-y", "-i", wav,
                        "-c:a", "libvorbis", "-q:a", "5", dst],
                       capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stderr[-1500:])
        return 1
    info = sf.info(dst)
    seam = float(np.max(np.abs(seg[-1] - seg[0])))
    print(f"{src} -> {dst} dur={info.duration:.2f}s ch={info.channels} seam={seam:.4f}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
