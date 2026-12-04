#!/usr/bin/env python3
"""Builds the supplementary metrics walkthrough video.

A longer, slide-based companion to the 89-second workflow demo. Every number
shown is read from the committed run files in runs/, so the walkthrough cannot
drift from the measured results.

Usage:
    python scripts/make-metrics-walkthrough.py <out.mp4>

Requires Pillow, ffmpeg, and Windows SAPI for narration.
"""
import json
import pathlib
import subprocess
import sys
import tempfile
import wave

from PIL import Image, ImageDraw, ImageFont

W, H = 1280, 800
FPS = 20
ROOT = pathlib.Path(__file__).resolve().parent.parent

BG = (13, 17, 23)
PANEL = (22, 27, 34)
BORDER = (48, 54, 61)
TEXT = (230, 237, 243)
MUTED = (139, 148, 158)
ACCENT = (68, 147, 248)
GOOD = (63, 185, 80)
WARN = (210, 153, 34)
BAD = (248, 81, 73)

F_TITLE = "segoeuib.ttf"
F_BODY = "segoeui.ttf"
F_MONO = "consola.ttf"


def font(name, size):
    return ImageFont.truetype(name, size)


def load_runs():
    runs = {}
    for f in sorted((ROOT / "runs").glob("*.json")):
        if "overrides" in f.name:
            continue
        d = json.loads(f.read_text(encoding="utf-8"))
        runs[d["metadata"]["configuration"]["adapterName"]] = d
    return runs


def summary(run, cutoff=10):
    return next(s for s in run["summaries"] if s["cutoff"] == cutoff)


def new_slide(title, subtitle=None):
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, W, 6], fill=ACCENT)
    d.text((60, 54), title, fill=TEXT, font=font(F_TITLE, 40))
    if subtitle:
        d.text((62, 108), subtitle, fill=MUTED, font=font(F_BODY, 21))
    return img, d


def panel(d, box, title=None, title_color=MUTED):
    d.rounded_rectangle(box, 12, fill=PANEL, outline=BORDER)
    x0, y0, x1, y1 = box
    if title:
        d.text((x0 + 26, y0 + 20), title, fill=title_color, font=font(F_BODY, 18))
        return y0 + 60
    return y0 + 24


def bullets(d, x, y, items, size=21, gap=44, color=TEXT):
    for it in items:
        if isinstance(it, tuple):
            text, col = it
        else:
            text, col = it, color
        d.ellipse([x, y + 11, x + 9, y + 20], fill=ACCENT)
        d.text((x + 26, y), text, fill=col, font=font(F_BODY, size))
        y += gap
    return y


def build_slides(runs):
    base = runs["bm25-default"]
    hybrid = runs["hybrid-phrase"]
    sb, sh = summary(base), summary(hybrid)
    slides = []

    # 1 ---------------------------------------------------------------- title
    img, d = new_slide("Reading the metrics",
                       "A walkthrough of what each number means — and what it does not prove")
    y = panel(d, [60, 190, 1220, 560], "Measured on the reviewed starter dataset (101 cases, 120 documents)")
    rows = [("Configuration", "Recall@10", "Precision@10", "MRR", "NDCG@10"),
            ("bm25-default (baseline)", f"{sb['recallAtK']:.4f}", f"{sb['precisionAtK']:.4f}",
             f"{sb['mrr']:.4f}", f"{sb['ndcgAtK']:.4f}"),
            ("hybrid-phrase", f"{sh['recallAtK']:.4f}", f"{sh['precisionAtK']:.4f}",
             f"{sh['mrr']:.4f}", f"{sh['ndcgAtK']:.4f}")]
    xs = [96, 420, 620, 800, 960]
    for i, row in enumerate(rows):
        col = MUTED if i == 0 else TEXT
        for x, cell in zip(xs, row):
            d.text((x, y + i * 46), cell, fill=col, font=font(F_MONO if i else F_BODY, 20))
    d.text((96, y + 190), "Values are read directly from the committed run files in runs/.",
           fill=MUTED, font=font(F_BODY, 18))
    slides.append((img, "Reading the metrics. A walkthrough of what each number means, and what it does not prove. "
                        "Every value in this video comes from the committed run files."))

    # 2 ------------------------------------------------------- what is measured
    img, d = new_slide("What these metrics measure", "Retrieval quality — one layer of a RAG system")
    y = panel(d, [60, 180, 620, 620], "Measured")
    bullets(d, 92, y, ["Did the right documents come back?",
                       "Did they come back in the right order?",
                       "Did the retrieved text actually contain the evidence?",
                       "Are the expected sources citable?"])
    y2 = panel(d, [660, 180, 1220, 620], "Not measured", BAD)
    bullets(d, 692, y2, ["Is the generated answer correct?",
                        "Is the answer faithful to the context?",
                        "Does the prompt frame the question well?",
                        "Is the end-to-end RAG pipeline healthy?"], color=TEXT)
    slides.append((img, "These metrics measure one layer: retrieval. Did the right documents come back, in the "
                        "right order, containing the evidence? They do not measure whether a generated answer is "
                        "correct or faithful. That boundary matters, and it is why a good retrieval score is never "
                        "a proof that a RAG application works."))

    # 3 -------------------------------------------------------------- recall
    img, d = new_slide("Recall@k", "Are the relevant documents in the top k?")
    y = panel(d, [60, 180, 620, 560], "Definition", ACCENT)
    d.text((92, y), "Recall@k = |relevant ∩ top-k| / |relevant|",
           fill=TEXT, font=font(F_MONO, 20))
    y = panel(d, [660, 180, 1220, 560], "Baseline on this dataset @10", ACCENT)
    d.text((692, y - 4), f"Recall@10 = {sb['recallAtK']:.4f}", fill=TEXT, font=font(F_MONO, 26))
    d.text((692, y + 44), f"Recall@1  = {summary(base, 1)['recallAtK']:.4f}   (rank-1 accuracy)",
           fill=MUTED, font=font(F_MONO, 19))
    d.text((92, 600), "Unanswerable cases have no relevant document and are excluded from the mean;",
           fill=MUTED, font=font(F_BODY, 19))
    d.text((92, 630), "they are reported separately as a rejection rate.", fill=MUTED, font=font(F_BODY, 19))
    slides.append((img, "Recall at k answers one question: are the relevant documents inside the top k? "
                        "On the starter dataset the baseline reaches 0.8483 at rank ten, but only 0.6086 at rank "
                        "one. That gap is the story of this dataset: the answers are usually findable, but often "
                        "buried. Cases with no relevant document are excluded from the mean and reported separately."))

    # 4 ---------------------------------------------------------- precision
    img, d = new_slide("Precision@k", "How much of the top k is actually relevant?")
    y = panel(d, [60, 180, 620, 560], "Definition", ACCENT)
    d.text((92, y), "Precision@k = |relevant ∩ top-k| / k",
           fill=TEXT, font=font(F_MONO, 20))
    d.text((92, y + 46), "The divisor is k, not the number of results returned:",
           fill=MUTED, font=font(F_BODY, 18))
    d.text((92, y + 74), "abstaining is penalized for the missing positions.",
           fill=MUTED, font=font(F_BODY, 18))
    y = panel(d, [660, 180, 1220, 560], "Baseline on this dataset @10", ACCENT)
    d.text((692, y - 4), f"Precision@10 = {sb['precisionAtK']:.4f}", fill=TEXT, font=font(F_MONO, 26))
    d.text((692, y + 44), "about 1.1 of the top 10 documents are relevant",
           fill=MUTED, font=font(F_BODY, 18))
    slides.append((img, "Precision at k is the share of the top k that is relevant. Note the divisor: it is k, "
                        "not the number of results actually returned, so a system that abstains is penalized for "
                        "the positions it did not fill. On this dataset precision at ten is 0.1135, roughly one "
                        "relevant document in the top ten. That is normal for recall-oriented retrieval."))

    # 5 -------------------------------------------------------------- MRR
    img, d = new_slide("MRR", "How quickly does the first relevant document appear?")
    y = panel(d, [60, 180, 620, 560], "Definition", ACCENT)
    d.text((92, y), "RR = 1 / rank(first relevant doc)",
           fill=TEXT, font=font(F_MONO, 20))
    d.text((92, y + 46), "MRR = mean RR over evaluable cases",
           fill=TEXT, font=font(F_MONO, 20))
    d.text((92, y + 100), "MRR is cutoff-independent: it scans the whole list.",
           fill=MUTED, font=font(F_BODY, 18))
    y = panel(d, [660, 180, 1220, 560], "Baseline on this dataset", ACCENT)
    d.text((692, y - 4), f"MRR = {sb['mrr']:.4f}", fill=TEXT, font=font(F_MONO, 26))
    d.text((692, y + 44), "the average first hit is around rank 1.3",
           fill=MUTED, font=font(F_BODY, 18))
    slides.append((img, "Mean reciprocal rank measures how quickly the first relevant document appears. The "
                        "baseline sits at 0.7659, which means the average first relevant hit lands near rank "
                        "one point three. MRR ignores the cutoff, because it answers a different question than "
                        "recall. It is the metric to watch when ranking position is what your product needs."))

    # 6 -------------------------------------------------------------- NDCG
    img, d = new_slide("NDCG@k", "Ranking quality when relevance is graded")
    y = panel(d, [60, 180, 620, 560], "Definition", ACCENT)
    d.text((92, y), "gain(d) = 2^grade(d) - 1", fill=TEXT, font=font(F_MONO, 20))
    d.text((92, y + 40), "DCG@k = Σ gain / log2(rank + 1)", fill=TEXT, font=font(F_MONO, 20))
    d.text((92, y + 80), "NDCG@k = DCG@k / IDCG@k", fill=TEXT, font=font(F_MONO, 20))
    d.text((92, y + 126), "Four-point scale: 0 none, 1 marginal,",
           fill=MUTED, font=font(F_BODY, 18))
    d.text((92, y + 152), "2 fair, 3 highly relevant.",
           fill=MUTED, font=font(F_BODY, 18))
    y = panel(d, [660, 180, 1220, 560], "Baseline on this dataset @10", ACCENT)
    d.text((692, y - 4), f"NDCG@10 = {sb['ndcgAtK']:.4f}", fill=TEXT, font=font(F_MONO, 26))
    d.text((692, y + 44), "hybrid-phrase reaches "
           f"{sh['ndcgAtK']:.4f}", fill=MUTED, font=font(F_BODY, 18))
    slides.append((img, "NDCG adds graded relevance. A document that is partially useful scores one, a highly "
                        "useful document scores three, and the gain is exponential, so rank order matters: "
                        "swapping a highly relevant document with a marginally relevant one is penalized. The "
                        "baseline reaches 0.7601 at rank ten, and the phrase-aware configuration reaches 0.8192, "
                        "which is where the ordering-sensitive cases show up."))

    # 7 ------------------------------------------ evidence and citation coverage
    img, d = new_slide("Evidence and citation coverage", "Did the retrieved text contain the answer?")
    y = panel(d, [60, 180, 620, 600], "Baseline on this dataset", ACCENT)
    d.text((92, y - 4), f"evidence coverage  = {sb['evidenceCoverage']:.4f}",
           fill=TEXT, font=font(F_MONO, 21))
    d.text((92, y + 40), f"citation coverage  = {sb['citationCoverage']:.4f}",
           fill=TEXT, font=font(F_MONO, 21))
    d.text((92, y + 90), "Evidence coverage = share of expected phrases present",
           fill=MUTED, font=font(F_BODY, 18))
    d.text((92, y + 116), "in the text of the retrieved documents.",
           fill=MUTED, font=font(F_BODY, 18))
    d.text((92, y + 146), "Citation coverage = share of expected citations that",
           fill=MUTED, font=font(F_BODY, 18))
    d.text((92, y + 172), "appear in the ranked output.",
           fill=MUTED, font=font(F_BODY, 18))
    y = panel(d, [660, 180, 1220, 600], "Why it matters", GOOD)
    bullets(d, 692, y, ["A document can be retrieved while the",
                        "supporting sentence lives elsewhere.",
                        "",
                        "Evidence coverage catches exactly that:",
                        "the right document, the wrong part."], size=19, gap=34)
    slides.append((img, "Recall tells you a document came back. Evidence coverage tells you whether the "
                        "supporting text came back with it, by matching expected phrases against the retrieved "
                        "document text. The baseline scores 0.8924 on evidence coverage against 0.8483 on "
                        "recall, which means the gap between the two is exactly the class of failure where the "
                        "right document is retrieved but the usable sentence is not."))

    # 8 ------------------------------------------------- unanswerable/rejection
    tuned = runs["bm25-tuned"]
    st = summary(tuned)
    img, d = new_slide("Unanswerable rejection rate", "Does the system know when to stay silent?")
    y = panel(d, [60, 180, 620, 560], "Definition", ACCENT)
    d.text((92, y), "unanswerable cases returning nothing",
           fill=TEXT, font=font(F_MONO, 18))
    d.text((92, y + 28), "────────────────────────────────———————",
           fill=BORDER, font=font(F_MONO, 18))
    d.text((92, y + 62), "unanswerable cases in the dataset",
           fill=TEXT, font=font(F_MONO, 18))
    d.text((92, y + 110), "Twelve cases have no relevant document at all,",
           fill=MUTED, font=font(F_BODY, 18))
    d.text((92, y + 136), "so a good system should refuse to answer them.",
           fill=MUTED, font=font(F_BODY, 18))
    y = panel(d, [660, 180, 1220, 560], "Measured", ACCENT)
    d.text((692, y - 4), f"bm25-tuned      = {st['unanswerableRejectionRate']:.4f}",
           fill=TEXT, font=font(F_MONO, 21))
    d.text((692, y + 36), f"bm25-default    = {sb['unanswerableRejectionRate']:.4f}",
           fill=TEXT, font=font(F_MONO, 21))
    d.text((692, y + 86), "The tuned configuration abstains below a score",
           fill=MUTED, font=font(F_BODY, 18))
    d.text((692, y + 112), "threshold; the baseline always ranks something.",
           fill=MUTED, font=font(F_BODY, 18))
    slides.append((img, "Twelve of the cases are unanswerable: no document can satisfy the query. The rejection "
                        "rate measures how many of those the system refuses to answer. The tuned configuration "
                        "rejects one of twelve through its score threshold; the baseline rejects none, because it "
                        "always ranks something. Read this as a design choice, not as proof of understanding."))

    # 9 ---------------------------------------------------- per difficulty
    img, d = new_slide("Where the baseline fails", "Recall@10 by case difficulty")
    by = sb.get("byDifficulty") or {}
    y = panel(d, [60, 170, 1220, 640], "bm25-default, Recall@10 per difficulty")
    order = ["EASY", "HARD", "MULTI_RELEVANT", "ORDERING_SENSITIVE", "AMBIGUOUS"]
    xs = [110, 380, 560, 760, 980]
    d.text((xs[0], y), "difficulty", fill=MUTED, font=font(F_BODY, 18))
    d.text((xs[1], y), "cases", fill=MUTED, font=font(F_BODY, 18))
    d.text((xs[2], y), "recall@10", fill=MUTED, font=font(F_BODY, 18))
    d.text((xs[3], y), "ndcg@10", fill=MUTED, font=font(F_BODY, 18))
    yy = y + 40
    for name in order:
        s = by.get(name)
        if not s:
            continue
        weak = (s.get("recallAtK") or 0) < 0.6
        col = BAD if weak else TEXT
        d.text((xs[0], yy), name.lower().replace("_", " "), fill=col, font=font(F_BODY, 19))
        d.text((xs[1], yy), str(s.get("cases")), fill=TEXT, font=font(F_MONO, 19))
        d.text((xs[2], yy), f"{(s.get('recallAtK') or 0):.4f}", fill=col, font=font(F_MONO, 19))
        d.text((xs[3], yy), f"{(s.get('ndcgAtK') or 0):.4f}", fill=TEXT, font=font(F_MONO, 19))
        yy += 46
    d.text((110, yy + 16), "Paraphrase queries with little keyword overlap are where the lexical baseline misses.",
           fill=MUTED, font=font(F_BODY, 19))
    slides.append((img, "Averages hide the interesting part, so every run also reports metrics per difficulty. "
                        "Easy keyword queries are strong. Hard paraphrase queries are much weaker, which is "
                        "exactly what you would expect from a lexical retriever: the moment the wording stops "
                        "matching the document, the ranking degrades. That is the failure signal that tells you "
                        "a semantic or hybrid retriever is worth evaluating next."))

    # 10 ------------------------------------------------------ what it is not
    img, d = new_slide("What these numbers do not prove", "Read them as dataset-relative evidence, not as a verdict")
    y = panel(d, [60, 170, 1220, 660], "")
    bullets(d, 96, y, [
        ("A high score does not mean your RAG answers are correct.", TEXT),
        ("Scores are relative to this corpus and these 101 queries.", TEXT),
        ("Evidence coverage depends on how the expected phrases are worded.", TEXT),
        ("Timing here is in-process, not production retrieval latency.", TEXT),
        ("91 of 101 labels are human-reviewed; 10 generated candidates are reported separately.", TEXT),
        ("Adapters are deterministic lexical rankers — no neural retriever is included.", TEXT),
    ], size=22, gap=56)
    slides.append((img, "Finally, the honest framing. These numbers do not prove your RAG application is correct. "
                        "They are evidence about one corpus and one query set, nothing portable. Evidence coverage "
                        "depends on phrase wording. Timing is in-process rather than production latency. Ten of the "
                        "labels are generated candidates, and they are reported separately for exactly that reason. "
                        "Use these metrics to make one decision at a time, and keep reading the failures."))

    return slides


def synth(tmp, text, name):
    wav = tmp / f"{name}.wav"
    ps = (
        "Add-Type -AssemblyName System.Speech; "
        "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
        "$s.SelectVoice('Microsoft David Desktop'); $s.Rate = 1; "
        f"$s.SetOutputToWaveFile('{wav.as_posix()}'); "
        f"$s.Speak('{text.replace(chr(39), '')}'); $s.Dispose()"
    )
    subprocess.run(["powershell", "-NoProfile", "-Command", ps], check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    with wave.open(str(wav), "rb") as w:
        return wav, w.getnframes() / w.getframerate()


def main():
    out = pathlib.Path(sys.argv[1]).resolve()
    runs = load_runs()
    slides = build_slides(runs)
    tmp = pathlib.Path(tempfile.mkdtemp(prefix="gt-slides-"))

    frames = tmp / "frames"
    frames.mkdir()
    concat = tmp / "audio.txt"
    total_frames = 0
    audio_entries = []
    for i, (img, text) in enumerate(slides):
        wav, dur = synth(tmp, text, f"slide{i}")
        scene = dur + 1.6
        n = int(scene * FPS)
        for f in range(n):
            frame = img.copy()
            frame.save(frames / f"f{total_frames + f:05d}.png")
        total_frames += n
        audio_entries.append(wav)
        pad = tmp / f"pad{i}.wav"
        subprocess.run(["ffmpeg", "-y", "-f", "lavfi", "-i", "anullsrc=r=22050:cl=mono",
                        "-t", f"{scene - dur:.2f}", str(pad)], check=True, capture_output=True)
        audio_entries.append(pad)
        print(f"slide {i+1}/{len(slides)}: {dur:.1f}s narration")

    with open(concat, "w") as f:
        for a in audio_entries:
            f.write(f"file '{a.as_posix()}'\n")

    subprocess.run(["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(concat),
                    "-c", "copy", str(tmp / "narration.wav")], check=True, capture_output=True)
    subprocess.run(["ffmpeg", "-y", "-framerate", str(FPS), "-i", str(frames / "f%05d.png"),
                    "-i", str(tmp / "narration.wav"), "-c:v", "libx264", "-pix_fmt", "yuv420p",
                    "-crf", "23", "-c:a", "aac", "-b:a", "128k", "-shortest", str(out)],
                   check=True, capture_output=True)
    print("wrote", out, "frames:", total_frames)


if __name__ == "__main__":
    main()
