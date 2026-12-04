#!/usr/bin/env python3
"""Builds the narrated Groundtruth demo video (85-89 s).

The video is assembled from real captures of the running application (UI
screenshots taken from the live server and real CLI output), with a visible
cursor, click ripples, and a synthesized narration track (Windows SAPI TTS).

Usage:
    python scripts/make-demo-video.py <capture-dir> <out.mp4>

<capture-dir> must contain the scene PNGs (see SCREENS below) plus
run-output.txt and gate-output.txt with real CLI output. Requires Pillow and
ffmpeg on PATH; TTS requires Windows SAPI (Microsoft David desktop voice).
"""
import json
import math
import pathlib
import shutil
import subprocess
import sys
import tempfile
import wave

from PIL import Image, ImageDraw, ImageFont

FPS = 20
W, H = 1280, 800
TERMINAL_W = 1080

SCENE_ORDER = [
    "intro",        # homepage
    "dataset",      # dataset inspection (pan + case detail)
    "run",          # terminal: run -c all
    "compare",      # compare view with regression verdict
    "failure",      # failed retrieval case detail
    "gate",         # terminal: gate FAIL
    "outro",        # homepage fade-out
]

NARRATION = {
    "intro": "This is Groundtruth, an evaluation framework for retrieval pipelines and RAG applications. It answers one question rigorously: is retrieval returning useful evidence, and did a change make things better or worse?",
    "dataset": "Everything starts from a reviewed dataset: one hundred and one query-evidence cases over a synthetic infrastructure corpus, each label checked against the document text. Generated unreviewed cases are tracked separately.",
    "run": "An evaluation run is one command. Here, all three starter configurations execute over the full dataset. Each run stores raw rankings, scores, configuration, and content hashes, so results reproduce byte for byte.",
    "compare": "Comparing runs shows the verdict immediately. This deliberately degraded configuration lost over one percentage point of recall, and the UI lists the exact cases that got worse.",
    "failure": "Opening a failing case explains why. For this paraphrase query, the baseline retrieves a related retry document first, while the circuit breaker document never enters the top ten. A classic lexical miss, now visible and debuggable.",
    "gate": "In continuous integration, the regression gate fails the build and requires a recorded override with a written explanation. Quality drops stay visible instead of silent.",
    "outro": "Groundtruth. Reproducible retrieval evaluation, with a gate that actually gates.",
}

SCREENS = {
    "intro": ["homepage.png"],
    "dataset": ["dataset-scroll1.png", "dataset-scroll2.png", "case-detail.png"],
    "run": ["run-output.txt"],
    "compare": ["compare-regression.png"],
    "failure": ["failed-case.png"],
    "gate": ["gate-output.txt"],
    "outro": ["regression-gate.png", "homepage.png"],
}

# cursor waypoints per scene: list of (t_rel, x, y, click) in 1280x800 space
CURSORS = {
    "intro": [(0.0, 1050, 500), (4.0, 990, 420), (8.0, 700, 560)],
    "dataset": [(0.0, 640, 400), (2.0, 640, 300), (8.6, 100, 400), (8.7, 100, 400, "click"),
                (11.0, 850, 200)],
    "run": [(0.0, 900, 300), (6.0, 860, 340)],
    "compare": [(0.0, 700, 400), (2.5, 1008, 137), (2.6, 1008, 137, "click"), (6.0, 500, 350),
                (10.0, 480, 240)],
    "failure": [(0.0, 700, 400), (3.0, 1080, 620), (3.1, 1080, 620, "click"), (8.0, 1000, 700)],
    "gate": [(0.0, 500, 200), (5.0, 520, 260)],
    "outro": [(0.0, 640, 300)],
}


def wav_duration(path):
    with wave.open(str(path), "rb") as w:
        return w.getnframes() / w.getframerate()


def synthesize(tmp, voice="Microsoft David Desktop"):
    durs = {}
    for scene, text in NARRATION.items():
        wav = tmp / f"nar-{scene}.wav"
        ps = (
            "Add-Type -AssemblyName System.Speech; "
            "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
            f"$s.SelectVoice('{voice}'); "
            "$s.Rate = 1; "
            f"$s.SetOutputToWaveFile('{wav.as_posix()}'); "
            f"$s.Speak('{text.replace('\"', '')}'); $s.Dispose()"
        )
        subprocess.run(["powershell", "-NoProfile", "-Command", ps], check=True,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        durs[scene] = wav_duration(wav)
    return durs


def ease(t):
    return t * t * (3 - 2 * t)


def cursor_at(scene, t, scene_dur):
    pts = CURSORS[scene]
    for i in range(len(pts) - 1):
        t0, x0, y0 = pts[i][0], pts[i][1], pts[i][2]
        t1, x1, y1 = pts[i + 1][0], pts[i + 1][1], pts[i + 1][2]
        if t0 <= t < t1:
            f = ease((t - t0) / (t1 - t0)) if t1 > t0 else 0
            return x0 + f * (x1 - x0), y0 + f * (y1 - y0)
    if pts and t >= pts[-1][0]:
        return pts[-1][1], pts[-1][2]
    return pts[0][1], pts[0][2]


def clicked_at(scene, t):
    for p in CURSORS[scene]:
        if len(p) > 3 and abs(t - p[0]) < 0.35:
            return (t - p[0]) / 0.35
    return None


def draw_cursor(img, x, y):
    d = ImageDraw.Draw(img)
    pts = [(x, y), (x, y + 18), (x + 4.5, y + 13.5), (x + 8, y + 21),
           (x + 11, y + 19), (x + 7.5, y + 12), (x + 13, y + 11)]
    d.polygon(pts, fill=(255, 255, 255), outline=(20, 20, 20))
    return img


def draw_ripple(img, x, y, progress):
    if progress is None:
        return
    progress = max(0.0, min(1.0, progress))
    r = 12 + 34 * progress
    alpha = int(255 * (1 - progress))
    overlay = Image.new("RGBA", img.size, (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    od.ellipse([x - r, y - r, x + r, y + r], outline=(120, 180, 255, max(alpha, 1)), width=3)
    img.paste(Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB"), (0, 0))


def terminal_image(text_path):
    lines = pathlib.Path(text_path).read_text(encoding="utf-8").splitlines()
    img = Image.new("RGB", (W, H), (13, 17, 23))
    d = ImageDraw.Draw(img)
    font = ImageFont.truetype("consola.ttf", 15)
    title = ImageFont.truetype("segoeui.ttf", 13)
    x0, y0 = (W - TERMINAL_W) // 2, 60
    d.rounded_rectangle([x0, y0, x0 + TERMINAL_W, y0 + 560], 10, fill=(22, 27, 34),
                        outline=(48, 54, 61))
    d.ellipse([x0 + 16, y0 + 14, x0 + 28, y0 + 26], fill=(63, 185, 80))
    d.ellipse([x0 + 36, y0 + 14, x0 + 48, y0 + 26], fill=(210, 153, 34))
    d.ellipse([x0 + 56, y0 + 14, x0 + 68, y0 + 26], fill=(248, 81, 73))
    d.text((x0 + 84, y0 + 13), "groundtruth", fill=(139, 148, 158), font=title)
    y = y0 + 44
    for line in lines:
        color = (230, 237, 243)
        if line.strip().startswith("FAIL") or "REGRESSION" in line:
            color = (248, 81, 73)
        elif "$" in line[:2]:
            color = (68, 147, 248)
        d.text((x0 + 24, y), line, fill=color, font=font)
        y += 22
    return img


def load_screen(assets, name):
    path = assets / name
    if path.suffix == ".txt":
        return terminal_image_lines(path.read_text(encoding="utf-8").splitlines())
    return Image.open(path).convert("RGB").resize((W, H))


def scene_frame(scene, t, scene_dur, assets, tmp):
    screens = [load_screen(assets, s) for s in SCREENS[scene]]
    if scene == "dataset":
        # scrolled views as steps with short crossfades (viewport captures cannot pan)
        if t < 4.0:
            img = screens[0]
        elif t < 4.7:
            img = Image.blend(screens[0], screens[1], ease((t - 4.0) / 0.7))
        elif t < 8.8:
            img = screens[1]
        elif t < 9.5:
            img = Image.blend(screens[1], screens[2], ease((t - 8.8) / 0.7))
        else:
            img = screens[2]
    elif scene in ("run", "gate"):
        lines = pathlib.Path(assets / SCREENS[scene][0]).read_text(encoding="utf-8").splitlines()
        visible = max(1, int(len(lines) * min(1.0, (t + 0.5) / (scene_dur * 0.7))))
        img = terminal_image_lines(lines[:visible])
    else:
        idx = min(int(t / max(scene_dur, 0.001) * len(screens)), len(screens) - 1)
        img = screens[idx]
        # The closing scene dissolves from the baseline/override panel into the app.
        if scene == "outro" and len(screens) > 1 and t > scene_dur - 3.0:
            f = ease((t - (scene_dur - 3.0)) / 3.0)
            img = Image.blend(screens[0], screens[1], f)
    x, y = cursor_at(scene, t, scene_dur)
    draw_ripple(img, x, y, clicked_at(scene, t))
    draw_cursor(img, x, y)
    return img


def terminal_image_lines(lines):
    img = Image.new("RGB", (W, H), (13, 17, 23))
    d = ImageDraw.Draw(img)
    font = ImageFont.truetype("consola.ttf", 15)
    title = ImageFont.truetype("segoeui.ttf", 13)
    x0, y0 = (W - TERMINAL_W) // 2, 60
    d.rounded_rectangle([x0, y0, x0 + TERMINAL_W, y0 + 560], 10, fill=(22, 27, 34),
                        outline=(48, 54, 61))
    d.ellipse([x0 + 16, y0 + 14, x0 + 28, y0 + 26], fill=(63, 185, 80))
    d.ellipse([x0 + 36, y0 + 14, x0 + 48, y0 + 26], fill=(210, 153, 34))
    d.ellipse([x0 + 56, y0 + 14, x0 + 68, y0 + 26], fill=(248, 81, 73))
    d.text((x0 + 84, y0 + 13), "groundtruth", fill=(139, 148, 158), font=title)
    y = y0 + 44
    for line in lines:
        color = (230, 237, 243)
        if line.strip().startswith("FAIL") or "REGRESSION" in line:
            color = (248, 81, 73)
        elif "$" in line[:2]:
            color = (68, 147, 248)
        d.text((x0 + 24, y), line, fill=color, font=font)
        y += 22
    return img


def main():
    assets = pathlib.Path(sys.argv[1]).resolve()
    out = pathlib.Path(sys.argv[2]).resolve()
    tmp = pathlib.Path(tempfile.mkdtemp(prefix="gt-demo-"))

    durs = synthesize(tmp)
    scene_dur = {s: max(6.0, math.ceil(durs[s] + 1.4)) for s in SCENE_ORDER}
    # keep the total inside 85-89 s
    total = sum(scene_dur.values())
    for s in ("compare", "failure"):
        while total > 89 and scene_dur[s] > 7:
            scene_dur[s] -= 1
            total -= 1
    print("scene durations:", scene_dur, "total:", total)
    assert 85 <= total <= 89, f"total {total} outside 85-89 s"

    # concat narration with scene-aligned silence padding
    audio_files = []
    for s in SCENE_ORDER:
        audio_files.append(tmp / f"nar-{s}.wav")
    concat_list = tmp / "audio.txt"
    with open(concat_list, "w") as f:
        for s in SCENE_ORDER:
            f.write(f"file '{(tmp / f'nar-{s}.wav').as_posix()}'\n")
            pad = scene_dur[s] - durs[s]
            if pad > 0.05:
                silent = tmp / f"pad-{s}.wav"
                subprocess.run(["ffmpeg", "-y", "-f", "lavfi",
                                "-i", f"anullsrc=r=22050:cl=mono", "-t", f"{pad:.2f}",
                                str(silent)], check=True, capture_output=True)
                f.write(f"file '{silent.as_posix()}'\n")

    frames_dir = tmp / "frames"
    frames_dir.mkdir()
    n = 0
    scene_bounds = []
    acc = 0.0
    for s in SCENE_ORDER:
        scene_bounds.append((s, acc, acc + scene_dur[s]))
        acc += scene_dur[s]
    total_frames = int(total * FPS)
    for i in range(total_frames):
        t = i / FPS
        scene = SCENE_ORDER[-1]
        for s, a, b in scene_bounds:
            if a <= t < b:
                scene, local = s, t - a
                break
        frame = scene_frame(scene, local, scene_dur[scene], assets, tmp)
        frame.save(frames_dir / f"f{i:05d}.png")
        n += 1
    print(f"rendered {n} frames")

    subprocess.run(["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(concat_list),
                    "-c", "copy", str(tmp / "narration.wav")], check=True, capture_output=True)
    subprocess.run(["ffmpeg", "-y", "-framerate", str(FPS), "-i", str(frames_dir / "f%05d.png"),
                    "-i", str(tmp / "narration.wav"), "-c:v", "libx264", "-pix_fmt", "yuv420p",
                    "-crf", "23", "-c:a", "aac", "-b:a", "128k", "-shortest", str(out)],
                   check=True, capture_output=True)
    print("wrote", out)
    shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    main()
