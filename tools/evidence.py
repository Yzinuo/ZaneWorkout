"""Verify every primary and comparison node against reviewed joint rows."""

import hashlib
import json
import re
from pathlib import Path

here = Path(__file__).resolve().parent
out = here / "output"
assets = here.parent / "android/app/src/main/assets"
read = lambda f: json.loads((out / (f + ".json")).read_text("utf8"))
pdf = next(here.parent.glob("*全身关节活动*.pdf"))
assert (
    hashlib.sha256(pdf.read_bytes()).hexdigest()
    == "5e0510de442e20fec2e26b9f11863e4049a8b39e0af34a1abc206a6da8fa9a9b"
), "Source changed. Recheck printed pages before publishing."
ex = read("exercises_v1")
nodes = read("anatomy_nodes")["nodes"]
rows = read("joint_muscles")["entries"]
alias = {
    "斜方肌降部": "斜方肌（上部",
    "斜方肌横部": "斜方肌（中间",
    "胸最长肌": "最长肌",
    "胸棘肌": "棘肌",
    "腰髂肋肌": "髂肋肌",
    "三角肌锁骨部": "三角肌（前部",
    "三角肌肩胛冈部": "三角肌（后部",
    "三角肌肩峰部": "三角肌（全部",
}


def supports(name, keys):
    term = alias.get(name, re.sub(r"内侧头|外侧头|长头|短头", "", name))
    return any(
        m.startswith(term) or (name.startswith("三角肌") and m.startswith("三角肌（全部"))
        for key in keys
        for m in rows[key]["muscles"]
    )


data = {}
for e, line in zip(ex, (here / "book_cues.txt").read_text(encoding="utf8").splitlines(), strict=True):
    name, contrast, *cues = line.split("|")
    assert name == e["zh"] and len(set(cues)) == 3 and cues == e["cues"]
    keys = [e["joint"]]
    if name in ["倒蹬腿举", "杠铃深蹲"]:
        keys.append("髋伸")
    if name == "保加利亚分腿蹲":
        keys.append("膝伸")
    if name == "绳索面拉":
        keys.append("肩水平外展")
    if name == "高位下拉":
        keys.append("肘屈")
    for sex, b in e["roles"].items():
        for role, actions in [("prime", keys), ("compensation", [contrast])]:
            for i in b[role]:
                zh = nodes[sex][str(i)]["zh"]
                assert supports(zh, actions), (name, role, zh, actions)
    evidence = []
    for key in dict.fromkeys(keys + [contrast]):
        r = rows[key]
        assert "review" not in r
        evidence.append(
            dict(key=key, page=r["page"], excerpt=" ".join([r["joint"], r["direction"], *r["muscles"]]))
        )
    data[e["fig"]] = dict(name=name, actions=keys, contrast=contrast, cues=cues, evidence=evidence)
assert len(data) == 40
for folder in (assets, out):
    (folder / "book_cues.json").write_text(json.dumps(data, ensure_ascii=False), encoding="utf8")
print(len(data), "checked against primary and contrast rows for both models")
