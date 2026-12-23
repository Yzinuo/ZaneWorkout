"""Page-level cache for scanned Chinese PDFs. No OCR is treated as verified text."""

import hashlib
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import pymupdf as pdf


def setup(path, folder):
    global engine, book, out
    import cv2
    from rapidocr_onnxruntime import RapidOCR

    cv2.setNumThreads(1)
    engine = RapidOCR(intra_op_num_threads=1, inter_op_num_threads=1, use_cls=False, det_limit_side_len=960)
    book = pdf.open(path)
    out = Path(folder)


def page(i):
    import numpy as np

    p = book[i]
    scale = 1120 / p.rect.width
    pix = p.get_pixmap(matrix=pdf.Matrix(scale, scale))
    result, _ = engine(
        np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.height, pix.width, 3), use_cls=False
    )
    text = "\n".join(line[1] for line in result or [] if float(line[2]) >= 0.68)
    f = out / f"{i + 1:05}.txt"
    tmp = f.with_suffix(".tmp")
    tmp.write_text(text, encoding="utf8")
    tmp.replace(f)
    return len(text)


def fingerprint(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()[:20]


def cached(path):
    return Path(__file__).resolve().parents[2] / "data" / "ocr" / fingerprint(path)


def run(path, workers=4):
    folder = cached(path)
    folder.mkdir(parents=True, exist_ok=True)
    with pdf.open(path) as doc:
        todo = [i for i in range(len(doc)) if not (folder / f"{i + 1:05}.txt").exists()]
    if not todo:
        return
    with ProcessPoolExecutor(workers, initializer=setup, initargs=(path, folder)) as pool:
        for n, size in enumerate(pool.map(page, todo), 1):
            if n % 20 == 0 or n == len(todo):
                print(n, len(todo), size, flush=True)


if __name__ == "__main__":
    run(Path(sys.argv[1]), int(sys.argv[2]))
