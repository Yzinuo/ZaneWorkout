import hashlib
import json
import posixpath
import zipfile
from pathlib import Path
from urllib.parse import unquote
from xml.etree import ElementTree as ET

import pymupdf as pdf
from bs4 import BeautifulSoup

from .ocr import cached, run

BASE = Path(__file__).resolve().parents[2]
ROOT = BASE.parent
DATA = BASE / "data"
ASSETS = ROOT / "android/app/src/main/assets"
DATA.mkdir(exist_ok=True)
JOINT = "推拿按摩的解剖学基础 · 附录"


def sha(f):
    with f.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def epub(f):
    with zipfile.ZipFile(f) as z:
        path = ET.fromstring(z.read("META-INF/container.xml")).find(".//{*}rootfile").get("full-path")
        opf = ET.fromstring(z.read(path))
        href = {x.get("id"): x.get("href") for x in opf.findall(".//{*}item")}
        chapter = ""
        for i, ref in enumerate(opf.findall(".//{*}itemref"), 1):
            name = posixpath.normpath(
                posixpath.join(posixpath.dirname(path), unquote(href[ref.get("idref")]))
            )
            soup = BeautifulSoup(z.read(name), "html.parser")
            h = soup.find(["h1", "h2", "h3", "title"])
            if h:
                chapter = h.get_text(" ", strip=True)[:100]
            yield i, chapter or name, "epub", (soup.body or soup).get_text(" ", strip=True), name


def extract(f, ocr_workers):
    if f.suffix.lower() == ".epub":
        yield from epub(f)
        return
    if "全身关节活动" in f.name:
        entries = json.loads((ASSETS / "joint_muscles.json").read_text("utf8"))["entries"]
        for key, v in entries.items():
            if key == "足和趾踇趾的外展":
                continue
            yield (
                int(v["page"].split("-")[0]),
                key,
                "table",
                "　".join([v["joint"], v["direction"], *v["muscles"]]),
                v["page"],
            )
        return
    with pdf.open(f) as doc:
        toc = {n: title for _, title, n in doc.get_toc() if n > 0}
        chapter = ""
        scan = not any(doc[i].get_text().strip() for i in range(0, len(doc), max(1, len(doc) // 10)))
        folder = cached(f) if scan else None
        if scan:
            run(f, ocr_workers)
        for i, p in enumerate(doc, 1):
            chapter = toc.get(i, chapter)
            text = (folder / f"{i:05}.txt").read_text("utf8") if scan else p.get_text()
            if not text.strip():
                continue
            title = chapter or next((l.strip()[:60] for l in text.splitlines() if len(l.strip()) > 3), "正文")
            yield i, title, "ocr" if scan else "pdf", text, str(i)


def prepare(f, workers):
    digest = sha(f)
    if "全身关节活动" in f.name:
        if digest != "5e0510de442e20fec2e26b9f11863e4049a8b39e0af34a1abc206a6da8fa9a9b":
            raise ValueError(
                "Unreviewed joint reference PDF. Check pages 409–413 before reusing this transcription."
            )
        digest += "-" + sha(ASSETS / "joint_muscles.json")
    folder = DATA / "pages"
    folder.mkdir(exist_ok=True)
    target = folder / (digest + ".jsonl")
    if not target.exists():
        tmp = target.with_suffix(".part")
        with tmp.open("w", encoding="utf8") as stream:
            for row in extract(f, workers):
                stream.write(json.dumps(row, ensure_ascii=False) + "\n")
        if tmp.stat().st_size == 0:
            raise ValueError("Empty book " + f.name)
        tmp.replace(target)
    return target


def sources():
    return sorted([*ROOT.glob("*.pdf"), *ROOT.glob("*.epub")], key=lambda p: p.name.startswith("中国居民"))


if __name__ == "__main__":
    for f in sources():
        if f.name.startswith("中国居民"):
            continue
        target = prepare(f, 2)
        print(f.name[:15], target.name[:12], target.stat().st_size, flush=True)
