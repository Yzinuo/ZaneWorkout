import json
import os
import re
import secrets
import threading
import unicodedata
from contextlib import asynccontextmanager, closing
from typing import Literal

from app.ingest.extract import ASSETS, BASE, JOINT
from app.llm.provider import choose, configured, verify_deepseek
from app.rag.index import DB, Library, anatomy, connect
from dotenv import load_dotenv
from fastapi import Depends, FastAPI, Header, HTTPException, Query, Request, Response
from pydantic import BaseModel, ConfigDict, Field

load_dotenv(BASE / ".env")


def read(name):
    return json.loads((ASSETS / (name + ".json")).read_text("utf8"))


books = read("book_cues")
lessons = read("lessons")
exercises = read("exercises_v1")
library = Library()
lock = threading.Lock()
STOP = "请立即停练，不要带痛继续。请咨询运动医学医生或物理治疗师。"
danger = re.compile(
    "痛|疼|麻木|发麻|麻了|酥麻|麻痹|针刺|放射|拉伤|扭伤|受伤|肿胀|关节不适|关节弹响|脱臼|撕裂|胸闷|头晕|呼吸困难|pain|numb|tingl|sharp|radiat|injury|sprain|strain|hurts"
)


def unsafe(s):
    return bool(danger.search("".join(c for c in unicodedata.normalize("NFKC", s).lower() if c.isalpha())))


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class Muscle(Strict):
    id: int
    name_zh: str
    node_hint: str


class Citation(Strict):
    source: str
    section: str
    excerpt: str
    locator: str


class Prescription(Strict):
    safety_alert: str | None
    quick_cues: list[str] = Field(max_length=3)
    compensating_muscles: list[Muscle]
    target_muscles: list[Muscle]
    biomechanics_reason: str
    citations: list[Citation]
    followup_questions: list[str]
    lesson_reference: Citation | None = None


class RequestBody(Strict):
    exercise_name: str = Field(min_length=1, max_length=100)
    sex: Literal["Male", "Female"] = "Male"
    selected_anatomy_nodes: list[int | str] = Field(default_factory=list, max_length=16)
    symptom_tags: list[str] = Field(default_factory=list, max_length=10)
    user_note: str = Field(default="", max_length=800)
    training_context: str = Field(default="", max_length=500)


class Followup(RequestBody):
    previous: Prescription
    feedback: str = Field(min_length=1, max_length=600)


def protected(request: Request, x_service_token: str = Header(default="")):
    expected = os.getenv("SERVICE_TOKEN", "")
    if expected:
        if not secrets.compare_digest(expected.encode(), x_service_token.encode()):
            raise HTTPException(401, "需要服务令牌")
    elif not request.client or request.client.host not in ("127.0.0.1", "::1", "testclient"):
        raise HTTPException(403, "局域网访问需要配置 SERVICE_TOKEN")


@asynccontextmanager
async def startup(app: FastAPI):
    if DB.is_file():
        with closing(connect()) as db:
            library.search(db, "肩内收")
    yield


app = FastAPI(lifespan=startup, title="Vesalius Coach", version="0.4", dependencies=[Depends(protected)])


@app.get("/health")
def health():
    if not DB.is_file():
        return {"books": 0, "chunks": 0, "sources": [], "model_configured": configured()}
    with closing(connect()) as db:
        stats = [dict(row) for row in db.execute("SELECT source,pages,chunks FROM books ORDER BY source")]
    return {
        "books": len(stats),
        "chunks": sum(s["chunks"] for s in stats),
        "sources": stats,
        "model_configured": configured(),
    }


def retrieval(q, required=()):
    if not DB.is_file():
        raise HTTPException(503, "请先运行入库命令")
    with lock, closing(connect()) as db:
        return library.search(db, q, required)


@app.get("/v1/knowledge/search")
def search(q: str = Query(min_length=1, max_length=250)):
    return {"results": retrieval(q)}


@app.post("/v1/llm/verify")
def verify(x_api_key: str = Header(default="")):
    status = verify_deepseek(x_api_key)
    return {"valid": status == 200, "http_status": status}


def lesson_reference(e):
    lesson = lessons[e["fig"]]
    ref = lesson["reading"]
    with closing(connect()) as db:
        row = db.execute(
            "SELECT 1 FROM chunks WHERE source=? AND section=? AND locator=? AND instr(body,?)>0 LIMIT 1",
            (ref["source"], ref["section"], ref["locator"], ref["anchor"]),
        ).fetchone()
    if not row or lesson["name"] != e["zh"]:
        raise HTTPException(503, "教材条目已变化，请重新核对教学页")
    return Citation(source=ref["source"], section=ref["section"], locator=ref["locator"],
                    excerpt=ref["anchor"])


def stop():
    return Prescription(
        safety_alert=STOP,
        quick_cues=[],
        compensating_muscles=[],
        target_muscles=[],
        biomechanics_reason="",
        citations=[],
        followup_questions=[],
    )


def solve(req, response, key, model):
    follow = isinstance(req, Followup)
    fields = [
        req.exercise_name,
        req.training_context,
        req.user_note,
        *req.symptom_tags,
        *map(str, req.selected_anatomy_nodes),
    ]
    if follow:
        fields.extend([req.feedback, req.previous.model_dump_json()])
    if any(map(unsafe, fields)) or (follow and req.previous.safety_alert):
        response.headers["X-Coach-Mode"] = "safety"
        return stop()
    e = next(
        (
            x
            for x in exercises
            if req.exercise_name.strip().lower() in [x["zh"], x["fig"].lower(), x["en"].lower()]
        ),
        None,
    )
    if not e:
        raise HTTPException(422, "当前动作没有已核对的资料")
    plan = books[e["fig"]]
    if plan["name"] != e["zh"] or e["cues"] != plan["cues"]:
        raise HTTPException(503, "教材版本不一致")
    lesson = lessons[e["fig"]]
    fault = next((f for f in lesson["faults"] if "动作偏差·" + f["label"] in req.symptom_tags), None)
    nodes = anatomy["nodes"][req.sex]
    roles = e["roles"][req.sex]
    ids = set()
    aliases = {"上斜方肌": "斜方肌降部", "upper trapezius": "斜方肌降部", "trapezius upper": "斜方肌降部"}
    for value in req.selected_anatomy_nodes:
        name = str(value).lower().replace("_", " ").strip().lstrip("#")
        name = aliases.get(name, name)
        matches = [int(k) for k, v in nodes.items() if name in (k, v["zh"], v["en"].lower())]
        if not name or not matches:
            raise HTTPException(422, "节点与模型不匹配")
        ids.update(matches)
    tags = " ".join(req.symptom_tags + [req.user_note, req.feedback if follow else ""])
    compare = (
        bool(ids.intersection(roles["compensation"]))
        or e["error"].split("，")[0] in tags
        or (
            any(x in tags for x in ("耸肩", "上斜方肌", "斜方肌降部", "upper trapezius"))
            and plan["contrast"] == "肩胛骨上提"
        )
    )
    names = " ".join(sorted({nodes[str(i)]["zh"] for i in ids}))
    actions = plan["actions"] + ([plan["contrast"]] if compare or follow else [])

    evidence = plan["evidence"]
    if fault:
        # An exercise can have several unrelated faults. Only use the selected mechanism.
        evidence = [fault["proof"]] + [
            row for row in evidence if row["key"] == e["joint"] and row["key"] != fault["proof"]["key"]
        ]
        actions = [row["key"] for row in evidence]
        compare = bool(fault["muscles"])
    query = " ".join([e["zh"], e["en"], names, tags, *actions])
    hits = retrieval(query, actions)
    # Only reviewed rows, matching source, locator and content, may enter the answer.
    refs = []
    for row in evidence:
        if row["key"] not in actions:
            continue
        hit = next(
            (
                x
                for x in hits
                if x["source"] == JOINT
                and x["section"] == row["key"]
                and x["kind"] == "table"
                and x["body"] == row["excerpt"]
                and x["locator"] == "印刷页 " + row["page"]
            ),
            None,
        )
        if not hit:
            raise HTTPException(503, "缺少已核对的教材原文，暂停生成")
        refs.append(
            Citation(source=JOINT, section=hit["section"], locator=hit["locator"], excerpt=hit["body"])
        )
    if not refs:
        raise HTTPException(503, "没有可核验资料")
    options = [fault["cue"], "复查 · " + fault["check"], plan["cues"][0]] if fault else plan["cues"]
    # Avoid sending earlier citations or arbitrary client-provided prescriptions to an upstream provider.
    old = [x for x in req.previous.quick_cues if x in options] if follow else []
    payload = {
        "exercise": e["zh"],
        "selected": names,
        "tags": tags,
        "training": req.training_context,
        "previous": old,
    }
    reading = lesson_reference(e)
    payload["beginner"] = {
        "principle": fault["why"] if fault else lesson["reason"],
        "watch": fault["check"] if fault else lesson["check"],
        "textbook_summary": lesson["reading"]["summary"],
    }
    result, mode = choose(payload, options, [r.model_dump() for r in [*refs, reading]], key, model)
    response.headers["X-Coach-Mode"] = mode
    if result and result.stop:
        return stop()
    order = [0, 1] if compare else [2, 0] if "手臂" in tags and e["zh"] == "高位下拉" else [0, 2]
    if fault:
        order = [0, 1]
    if follow:
        order = sorted([0, 1, 2], key=lambda i: options[i] in old)[:2]
    if result:
        order = result.order
    if follow and set(old) == {options[i] for i in order}:
        order = sorted([0, 1, 2], key=lambda i: options[i] in old)[:2]
    if not fault and 1 in order and plan["contrast"] not in actions:
        order = [i for i in order if i != 1]
        order += [i for i in [2, 0] if i not in order]

    def muscles(keys):
        return [Muscle(id=i, name_zh=nodes[str(i)]["zh"], node_hint=nodes[str(i)]["en"]) for i in keys]

    targets = muscles(roles["prime"])
    comps = muscles(roles["compensation"]) if compare else []

    if fault:
        comps = muscles([int(i) for i, node in nodes.items() if node["zh"] in fault["muscles"]])
        reason = fault["why"]
        question = "调整后能做到「" + fault["check"] + "」吗？"
    else:
        # Compound movements may need a second joint row; avoid attributing every muscle to the first row.
        reason = lesson["reason"] + " 按附录核对的目标关节活动为" + "、".join(plan["actions"]) + "。"
        if compare and plan["contrast"] in plan["actions"]:
            reason += "两组肌肉均见于同一活动，不能据此判为代偿。"
        elif compare:
            reason += (
                "另对照"
                + plan["contrast"]
                + "涉及的"
                + comps[0].name_zh
                + "。点选只表示感受位置，不能证明发生了代偿。"
            )
        elif names:
            reason += "你标记了" + names + "，仅凭位置无法判断代偿。"
        reason += "口令由关节功能推导，教材没有给出个体诊断。"
        question = (
            "刚才的动作中，" + options[1].removeprefix("观察").removeprefix("留意").removeprefix("看") + "？"
            if compare or follow
            else "能描述一下哪一段最难控制吗？"
        )
    return Prescription(
        safety_alert=None,
        quick_cues=[options[i] for i in order],
        compensating_muscles=comps,
        target_muscles=targets,
        biomechanics_reason=reason,
        citations=refs,
        lesson_reference=reading,
        followup_questions=[question],
    )


@app.post("/v1/diagnose", response_model=Prescription)
def diagnose(
    req: RequestBody,
    response: Response,
    x_api_key: str = Header(default=""),
    x_model: str = Header(default=""),
):
    return solve(req, response, x_api_key, x_model)


@app.post("/v1/followup", response_model=Prescription)
def followup(
    req: Followup, response: Response, x_api_key: str = Header(default=""), x_model: str = Header(default="")
):
    return solve(req, response, x_api_key, x_model)
