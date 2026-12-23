"""Local bilingual concept vectors + FTS5. Source text stays separate from search tokens."""

import functools
import json
import math
import re
import sqlite3
import zlib
from collections import Counter

import numpy as np
from app.ingest.extract import ASSETS, DATA

DB = DATA / "library.sqlite"
groups = [
    "斜方肌降部 上斜方肌 上斜方 upper_trapezius trapezius_upper 斜方肌上部 肩胛骨上提 耸肩",
    "肩胛提肌 levator_scapulae",
    "背阔肌 latissimus_dorsi 高位下拉 lat_pulldown pull-down",
    "卧推 bench_press",
    "硬拉 deadlift",
    "罗马尼亚硬拉 romanian_deadlift rdl",
    "深蹲 squat squats",
    "俯卧撑 push-up pushup",
    "划船 rowing",
    "肌力 strength 力量",
    "肌肉 muscle muscles",
    "力量训练 阻力训练 抗阻训练 resistance_training weight_training",
    "肌肥大 hypertrophy 增肌",
    "乳酸 lactate",
    "疲劳 fatigue 力竭",
    "蛋白质 protein",
    "营养 nutrition",
    "碳水化合物 carbohydrate",
    "收缩 contraction",
    "离心 eccentric",
    "向心 concentric",
    "柔韧性 flexibility",
    "拉伸 stretching",
    "髋关节 hip",
    "肩关节 shoulder",
    "膝关节 knee",
    "肘关节 elbow",
    "代偿 compensation",
    "肌糖原 glycogen",
    "能量 energy",
    "动作技术 technique",
    "关节活动度 range_of_motion",
    "训练负荷 training_load",
]
anatomy = json.loads((ASSETS / "anatomy_nodes.json").read_text("utf8"))
names = {}
for v in anatomy["nodes"]["Male"].values():
    if v["zh"] in anatomy["attachments"]:
        names[v["zh"]] = v["en"].lower().strip()
groups.extend(
    zh + " " + en.replace(" ", "_") for zh, en in names.items() if zh not in ("背阔肌", "斜方肌降部")
)
groups.extend(json.loads((ASSETS / "joint_muscles.json").read_text("utf8"))["entries"].keys())
terms = {t.replace("_", " "): i for i, g in enumerate(groups) for t in g.split()}
concept = re.compile("|".join(map(re.escape, sorted(terms, key=len, reverse=True))))
pattern = re.compile(r"[a-z]{2,}|[\u3400-\u9fff]+|\d+")


@functools.lru_cache(80000)
def dim(s):
    return zlib.crc32(s.encode()) % 384


def tokenize(s):
    for x in pattern.findall(s.lower()):
        if x[0] < "\u3400" or len(x) < 3:
            yield x
        else:
            for i in range(len(x) - 1):
                yield x[i : i + 2]


def encode(s):
    s = s.lower()
    freq = Counter(tokenize(s))
    v = np.zeros(384 + len(groups), dtype="f")
    for word, n in freq.items():
        v[dim(word)] += 1 + math.log(n)
    for c in set(concept.findall(s)):
        v[384 + terms[c]] = 10
    v /= max(0.001, float(np.linalg.norm(v)))
    return " ".join(freq.elements()), v


def expand(s):
    s = s.lower().replace("_", " ")
    add = {groups[terms[m]].replace("_", " ") for m in concept.findall(s)}
    if any(x in s for x in ("耸肩", "上斜方", "斜方肌降部", "upper trapezius")):
        add.add("肩胛提肌 肩胛骨上提")
    return s + " " + " ".join(sorted(add))


def connect():
    db = sqlite3.connect(DB, timeout=45)
    db.row_factory = sqlite3.Row
    return db


class Library:
    def __init__(self):
        self.ids = []
        self.vectors = None
        self.version = None

    def search(self, db, q, required=(), limit=6):
        version = db.execute('SELECT value FROM meta WHERE name="version"').fetchone()[0]
        if version != self.version:
            rows = db.execute("SELECT id,vec FROM chunks ORDER BY id").fetchall()
            self.ids = [r[0] for r in rows]
            self.vectors = np.array([np.frombuffer(r[1], dtype="f") for r in rows])
            self.version = version
        if not self.ids:
            return []
        tokens, vector = encode(expand(q))
        expr = " OR ".join('"' + x + '"' for x in list(dict.fromkeys(tokens.split()))[:70])
        if not expr:
            return []
        lexical = [
            x[0]
            for x in db.execute("SELECT rowid FROM ft WHERE ft MATCH ? ORDER BY bm25(ft) LIMIT 60", (expr,))
        ]
        scores = np.einsum("ij,j->i", self.vectors, vector)
        dense = [self.ids[i] for i in np.argsort(-scores)[:60] if scores[i] > 0]
        rrf = Counter()
        for ranking in (dense, lexical):
            for i, id in enumerate(ranking):
                rrf[id] += 1 / (60 + i)
        pinned = []
        for name in dict.fromkeys(required):
            row = db.execute('SELECT id FROM chunks WHERE kind="table" AND section=?', (name,)).fetchone()
            if row:
                pinned.append(row[0])
        ids = list(dict.fromkeys(pinned + [i for i, _ in rrf.most_common()]))[:limit]
        return [
            dict(
                db.execute(
                    "SELECT id,source,section,locator,kind,body FROM chunks WHERE id=?", (id,)
                ).fetchone()
            )
            for id in ids
        ]
