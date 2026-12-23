"""Export already-ingested books and chunks from SQLite for PostgreSQL import (zero re-OCR)."""

import argparse
import gzip
import json
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SQLITE = ROOT / "backend" / "data" / "library.sqlite"
DEFAULT_OUT = ROOT / "backend-go" / "data" / "library_export.jsonl.gz"


def export_library(sqlite_path: Path, out_path: Path) -> tuple[int, int]:
    if not sqlite_path.is_file():
        raise FileNotFoundError(f"SQLite file not found: {sqlite_path}")
    out_path.parent.mkdir(parents=True, exist_ok=True)

    uri = f"file:{sqlite_path.resolve().as_posix()}?mode=ro"
    conn = sqlite3.connect(uri, uri=True)
    conn.row_factory = sqlite3.Row
    books = 0
    chunks = 0
    tmp_path = out_path.with_suffix(out_path.suffix + ".part")
    try:
        with gzip.open(tmp_path, "wt", encoding="utf-8", compresslevel=6) as f:
            for row in conn.execute("SELECT source, digest, pages, chunks FROM books ORDER BY source"):
                rec = {
                    "type": "book",
                    "source": row["source"],
                    "digest": row["digest"],
                    "pages": int(row["pages"]),
                    "chunks": int(row["chunks"]),
                }
                f.write(json.dumps(rec, ensure_ascii=False) + "\n")
                books += 1

            for row in conn.execute(
                "SELECT id, source, section, locator, kind, body FROM chunks ORDER BY id"
            ):
                rec = {
                    "type": "chunk",
                    "id": int(row["id"]),
                    "source": row["source"],
                    "section": row["section"],
                    "locator": row["locator"],
                    "kind": row["kind"],
                    "body": row["body"],
                }
                f.write(json.dumps(rec, ensure_ascii=False) + "\n")
                chunks += 1
        tmp_path.replace(out_path)
    except Exception:
        if tmp_path.exists():
            tmp_path.unlink()
        raise
    finally:
        conn.close()
    return books, chunks


def main() -> None:
    parser = argparse.ArgumentParser(description="Export library.sqlite books & chunks to JSONL.GZ for PG")
    parser.add_argument("--sqlite", type=Path, default=DEFAULT_SQLITE)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    args = parser.parse_args()

    books, chunks = export_library(args.sqlite, args.out)
    size_mb = args.out.stat().st_size / (1024 * 1024)
    print(f"Exported {books} books, {chunks} chunks -> {args.out} ({size_mb:.2f} MiB)")


if __name__ == "__main__":
    main()
