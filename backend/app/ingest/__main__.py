import argparse
import json
import re
import time

from app.ingest.extract import JOINT, prepare, sources
from app.rag.index import connect, encode


def split(text):
    text = re.sub(r"\s+", " ", text).strip()
    while text:
        end = len(text)
        if end > 740:
            end = max(text.rfind(c, 410, 740) for c in ("。", "；", ". ", "！", "？", "; ")) + 1 or 710
        yield text[:end]
        if end >= len(text):
            break
        text = text[end - 84 :]


def build(workers):
    db = connect()
    db.executescript("""
    PRAGMA journal_mode=WAL;
    CREATE TABLE IF NOT EXISTS meta(name TEXT PRIMARY KEY,value TEXT);
    INSERT OR IGNORE INTO meta VALUES('version','0');
    CREATE TABLE IF NOT EXISTS books(source TEXT PRIMARY KEY, digest TEXT,pages INT, chunks INT);
    CREATE TABLE IF NOT EXISTS chunks(id INTEGER PRIMARY KEY, source TEXT,section TEXT,locator TEXT,kind TEXT,body TEXT,vec BLOB);
    CREATE INDEX IF NOT EXISTS idx_sections ON chunks(kind,section);
    CREATE INDEX IF NOT EXISTS idx_source ON chunks(source);
    CREATE VIRTUAL TABLE IF NOT EXISTS ft USING fts5(tokens);
    """)
    for f in sources():
        file = prepare(f, workers)
        source = JOINT if "全身关节活动" in f.name else f.name
        key = "v1:" + file.stem
        if db.execute("SELECT 1 FROM books WHERE source=? AND digest=?", (source, key)).fetchone():
            print("cached", source[:21])
            continue
        pages = set()
        count = 0
        with db, file.open(encoding="utf8") as stream:
            db.execute("DELETE FROM ft WHERE rowid IN (SELECT id FROM chunks WHERE source=?)", (source,))
            db.execute("DELETE FROM chunks WHERE source=?", (source,))
            for line in stream:
                n, section, kind, text, loc = json.loads(line)
                if kind == "table" and section == "足和趾踇趾的外展":
                    continue
                for part in split(text):
                    pages.add(n)
                    count += 1
                    pos = {"table": "印刷页 ", "ocr": "PDF 页 ", "pdf": "PDF 页 ", "epub": "EPUB 节 "}[
                        kind
                    ] + loc
                    tokens, v = encode(section + " " + part)
                    id = db.execute(
                        "INSERT INTO chunks VALUES(NULL,?,?,?,?,?,?)",
                        (source, section, pos, kind, part, v.tobytes()),
                    ).lastrowid
                    db.execute("INSERT INTO ft(rowid,tokens) VALUES(?,?)", (id, tokens))
            if not count:
                raise ValueError(f.name)
            db.execute("INSERT OR REPLACE INTO books VALUES(?,?,?,?)", (source, key, len(pages), count))
            db.execute('UPDATE meta SET value=? WHERE name="version"', (str(time.time_ns()),))
        print(source[:25], len(pages), count, flush=True)
    db.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--workers", type=int, default=3)
    build(parser.parse_args().workers)
