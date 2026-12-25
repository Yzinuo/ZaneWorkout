from concurrent.futures import ThreadPoolExecutor
import json
import os
import re
import secrets
import threading
import unicodedata
from contextlib import asynccontextmanager, closing
from typing import Literal

from app.ingest.extract import ASSETS, BASE, JOINT
from app.llm.provider import analyze, configured, search_deepseek_web, verify_deepseek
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

# Graded red-flag detection: acute/neurological/injury signals trigger hard stop;
# benign tightness, soreness, or non-acute awkwardness remain eligible for biomechanics coaching.
ACUTE_RE = re.compile(
    "锐痛|刺痛|刺疼|剧痛|关节痛|弹响伴痛|麻木|发麻|麻了|酥麻|麻痹|针刺|放射|拉伤|扭伤|受伤|肿胀|脱臼|撕裂|胸闷|头晕|呼吸困难|sharp|numb|tingl|radiat|injury|sprain|strain"
)
BENIGN_NEG_RE = re.compile("(没|没有|不|无|不算|并非|不是)(什么)?(酸|胀)?[痛疼](感)?")
BENIGN_SORE_RE = re.compile("酸[痛疼]")
BARE_PAIN_RE = re.compile("痛|疼|pain|hurts")


def unsafe(s: str) -> bool:
    if not s:
        return False
    text = "".join(c for c in unicodedata.normalize("NFKC", s).lower() if c.isalpha())
    if ACUTE_RE.search(text):
        return True
    residual = BENIGN_NEG_RE.sub("", text)
    residual = BENIGN_SORE_RE.sub("", residual)
    return bool(BARE_PAIN_RE.search(residual))


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class MarkedPart(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: int | str
    role: Literal["compensating", "discomfort"] = "compensating"


class Muscle(Strict):
    id: int
    name_zh: str
    node_hint: str


class Citation(Strict):
    source: str
    section: str
    excerpt: str
    locator: str


class WebSource(Strict):
    title: str
    url: str
    domain: str
    snippet: str


class Prescription(Strict):
    safety_alert: str | None
    quick_cues: list[str] = Field(max_length=4)
    compensating_muscles: list[Muscle]
    target_muscles: list[Muscle]
    biomechanics_reason: str
    citations: list[Citation]
    followup_questions: list[str]
    lesson_reference: Citation | None = None
    web_sources: list[WebSource] = Field(default_factory=list)
    web_search_used: bool = False


class RequestBody(BaseModel):
    model_config = ConfigDict(extra="forbid")
    exercise_name: str = Field(min_length=1, max_length=100)
    sex: Literal["Male", "Female"] = "Male"
    selected_anatomy_nodes: list[int | str] = Field(default_factory=list, max_length=16)
    marked_parts: list[MarkedPart] = Field(default_factory=list, max_length=8)
    symptom_tags: list[str] = Field(default_factory=list, max_length=10)
    user_note: str = Field(default="", max_length=800)
    training_context: str = Field(default="", max_length=500)
    enable_web_search: bool = True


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


app = FastAPI(lifespan=startup, title="ZaneWorkOut Coach", version="0.12", dependencies=[Depends(protected)])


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


def retrieval(q, required=(), limit=8):
    if not DB.is_file():
        raise HTTPException(503, "请先运行入库命令")
    with lock, closing(connect()) as db:
        return library.search(db, q, required, limit=limit)


@app.get("/v1/knowledge/search")
def search(q: str = Query(min_length=1, max_length=250)):
    return {"results": retrieval(q, limit=6)}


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
    return Citation(
        source=ref["source"], section=ref["section"], locator=ref["locator"], excerpt=ref["anchor"]
    )


def resolve_marked_nodes(req: RequestBody, nodes: dict) -> tuple[list[int], list[dict]]:
    aliases = {"上斜方肌": "斜方肌降部", "upper trapezius": "斜方肌降部", "trapezius upper": "斜方肌降部"}
    items: list[tuple[int | str, str]] = []
    seen_raw = set()
    for part in req.marked_parts:
        items.append((part.id, part.role))
        seen_raw.add(str(part.id))
    for value in req.selected_anatomy_nodes:
        if str(value) not in seen_raw:
            items.append((value, "compensating"))
    ids: list[int] = []
    details: list[dict] = []
    seen_ids = set()
    attachments = anatomy.get("attachments", {})
    for value, role in items:
        name = str(value).lower().replace("_", " ").strip().lstrip("#")
        name = aliases.get(name, name)
        matches = [int(k) for k, v in nodes.items() if name in (k, v["zh"], v["en"].lower())]
        if not name or not matches:
            raise HTTPException(422, "节点与模型不匹配")
        for mid in matches:
            if mid not in seen_ids:
                seen_ids.add(mid)
                ids.append(mid)
        first = nodes[str(matches[0])]
        att = attachments.get(first["zh"], {})
        details.append(
            {
                "id": matches[0],
                "name_zh": first["zh"],
                "name_en": first["en"],
                "role": role,
                "role_zh": "紧绷/不适" if role == "discomfort" else "发力/代偿",
                "origin": att.get("origin", ""),
                "insertion": att.get("insertion", ""),
                "action": att.get("action", ""),
            }
        )
    return ids, details


def build_offline_safety_reason(exercise_zh: str, marked_details: list[dict], raw_text: str) -> str:
    if marked_details:
        parts = "、".join(dict.fromkeys(d["name_zh"] for d in marked_details))
        return (
            f"在「{exercise_zh}」中，你标记的 {parts} 及周边肌腱、关节囊或滑囊在当前负荷与角度下可能受到过度牵拉或压迫。"
            "出现锐痛、刺痛、麻木、放射痛或弹响伴痛属于急性保护信号，请立即暂停负重与诱发动作；"
            "前往运动医学科或物理治疗师评估时，建议说明具体引发不适的动作阶段、关节角度及是否伴随放射或麻木感。"
        )
    return (
        f"你在「{exercise_zh}」中反馈了急性疼痛、麻木或关节异常保护信号，可能涉及局部肌腱、关节囊、软骨或神经通路刺激。"
        "请立即暂停所有诱发不适的动作，不要带痛继续或勉强完成组数；"
        "就医评估时请记录疼痛出现的确切位置、动作角度以及是否在休息后缓解。"
    )


def solve(req: RequestBody, response: Response, key: str, model: str) -> Prescription:
    follow = isinstance(req, Followup)
    fields = [
        req.exercise_name,
        req.training_context,
        req.user_note,
        *req.symptom_tags,
        *map(str, req.selected_anatomy_nodes),
        *[str(p.id) for p in req.marked_parts],
    ]
    if follow:
        fields.extend([req.feedback, req.previous.biomechanics_reason, *req.previous.quick_cues])
    is_red_flag = any(map(unsafe, fields)) or (follow and bool(req.previous.safety_alert))

    e = next(
        (
            x
            for x in exercises
            if req.exercise_name.strip().lower() in [x["zh"], x["fig"].lower(), x["en"].lower()]
        ),
        None,
    )

    if is_red_flag:
        response.headers["X-Coach-Mode"] = "safety"
        nodes = anatomy["nodes"][req.sex]
        marked_ids, marked_details = ([], [])
        if e is not None:
            try:
                marked_ids, marked_details = resolve_marked_nodes(req, nodes)
            except HTTPException:
                marked_ids, marked_details = [], []
        targets = (
            [Muscle(id=i, name_zh=nodes[str(i)]["zh"], node_hint=nodes[str(i)]["en"]) for i in e["roles"][req.sex]["prime"]]
            if e
            else []
        )
        comps = [Muscle(id=i, name_zh=nodes[str(i)]["zh"], node_hint=nodes[str(i)]["en"]) for i in marked_ids]
        reason = build_offline_safety_reason(
            e["zh"] if e else req.exercise_name,
            marked_details,
            " ".join(req.symptom_tags + [req.user_note]),
        )
        book_cits: list[Citation] = []
        web_cits: list[WebSource] = []
        web_used = False
        if e is not None and (key or os.getenv("API_KEY")):
            q_parts = [e["zh"], e["en"], *(d["name_zh"] for d in marked_details), req.user_note]
            q_str = " ".join(p for p in q_parts if p).strip()
            hits = retrieval(q_str, (e["joint"],), limit=6) if DB.is_file() else []
            book_pool = [
                {
                    "source": h["source"],
                    "section": h["section"],
                    "locator": h["locator"],
                    "excerpt": h["body"][:360],
                }
                for h in hits
            ]
            web_pool = (
                search_deepseek_web(
                    f"{e['zh']} {e['en']} {' '.join(d['name_zh'] for d in marked_details)} anatomy pain mechanism clinical",
                    key,
                    count=3,
                )
                if req.enable_web_search
                else []
            )
            ai, mode = analyze(
                {
                    "exercise": e["zh"],
                    "exercise_en": e["en"],
                    "marked_parts": marked_details,
                    "symptoms": req.symptom_tags,
                    "user_note": req.user_note,
                    "feedback": req.feedback if follow else "",
                },
                book_pool,
                web_pool,
                key,
                model,
                red_flag_mode=True,
            )
            if ai and ai.biomechanics_reason.strip():
                reason = ai.biomechanics_reason.strip()
                for idx in dict.fromkeys(ai.cited_book_indices):
                    if 0 <= idx < len(book_pool):
                        book_cits.append(Citation(**book_pool[idx]))
                for idx in dict.fromkeys(ai.cited_web_indices):
                    if 0 <= idx < len(web_pool):
                        web_cits.append(WebSource(**web_pool[idx]))
                web_used = bool(web_cits)
        return Prescription(
            safety_alert=STOP,
            quick_cues=[],
            compensating_muscles=comps,
            target_muscles=targets,
            biomechanics_reason=reason,
            citations=book_cits,
            followup_questions=[],
            web_sources=web_cits,
            web_search_used=web_used,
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
    marked_ids, marked_details = resolve_marked_nodes(req, nodes)
    ids = set(marked_ids)

    tags = " ".join(req.symptom_tags + [req.user_note, req.feedback if follow else ""])
    compare = (
        bool(ids)
        or e["error"].split("，")[0] in tags
        or (
            any(x in tags for x in ("耸肩", "上斜方肌", "斜方肌降部", "upper trapezius"))
            and plan["contrast"] == "肩胛骨上提"
        )
    )
    names = " ".join(sorted({nodes[str(i)]["zh"] for i in ids}))
    names_en = " ".join(sorted({nodes[str(i)]["en"] for i in ids}))
    actions = plan["actions"] + ([plan["contrast"]] if compare or follow else [])

    evidence = plan["evidence"]
    if fault:
        evidence = [fault["proof"]] + [
            row for row in evidence if row["key"] == e["joint"] and row["key"] != fault["proof"]["key"]
        ]
        actions = [row["key"] for row in evidence]
        compare = bool(fault["muscles"]) or bool(ids)

    query = " ".join([e["zh"], e["en"], names, names_en, tags, *actions])
    web_query = " ".join(
        p
        for p in [
            e["zh"],
            e["en"],
            names,
            names_en,
            req.user_note[:80],
            "代偿 解剖 生物力学 biomechanics anatomy compensation",
        ]
        if p
    )

    want_web = bool(req.enable_web_search and (key or os.getenv("API_KEY")))
    with ThreadPoolExecutor(max_workers=2) as pool:
        f_books = pool.submit(retrieval, query, actions, 8)
        f_web = pool.submit(search_deepseek_web, web_query, key, 4) if want_web else None
        hits = f_books.result()
        web_pool = f_web.result() if f_web else []

    refs: list[Citation] = []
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

    reading = lesson_reference(e)
    # Build full multi-book candidate pool (verified joint table + lesson reading + top textbook prose chunks).
    book_pool: list[Citation] = list(refs)
    if reading not in book_pool:
        book_pool.append(reading)
    seen_keys = {(c.source, c.locator, c.excerpt[:40]) for c in book_pool}
    for h in hits:
        excerpt = h["body"].strip()[:360]
        sig = (h["source"], h["locator"], excerpt[:40])
        if sig in seen_keys:
            continue
        seen_keys.add(sig)
        book_pool.append(
            Citation(source=h["source"], section=h["section"], locator=h["locator"], excerpt=excerpt)
        )
        if len(book_pool) >= 8:
            break

    def build_muscles(keys):
        return [Muscle(id=i, name_zh=nodes[str(i)]["zh"], node_hint=nodes[str(i)]["en"]) for i in keys]

    targets = build_muscles(roles["prime"])
    if fault and not marked_ids:
        comps = build_muscles([int(i) for i, node in nodes.items() if node["zh"] in fault["muscles"]])
    elif marked_ids:
        comps = build_muscles(marked_ids)
    elif compare:
        comps = build_muscles(roles["compensation"])
    else:
        comps = []

    payload = {
        "exercise": e["zh"],
        "exercise_en": e["en"],
        "target_muscles": [m.name_zh for m in targets],
        "marked_parts": marked_details,
        "symptom_tags": req.symptom_tags,
        "user_note": req.user_note,
        "training_context": req.training_context,
        "fault_context": fault["why"] if fault else "",
        "previous_cues": req.previous.quick_cues if follow else [],
        "previous_reason": req.previous.biomechanics_reason if follow else "",
        "feedback": req.feedback if follow else "",
    }
    ai, mode = analyze(
        payload,
        [c.model_dump() for c in book_pool],
        web_pool,
        key,
        model,
        red_flag_mode=False,
    )
    response.headers["X-Coach-Mode"] = mode

    if ai and ai.safety_alert:
        response.headers["X-Coach-Mode"] = "safety"
        chosen_books = [
            book_pool[idx] for idx in dict.fromkeys(ai.cited_book_indices) if 0 <= idx < len(book_pool)
        ] or refs
        chosen_web = [
            WebSource(**web_pool[idx]) for idx in dict.fromkeys(ai.cited_web_indices) if 0 <= idx < len(web_pool)
        ]
        return Prescription(
            safety_alert=STOP,
            quick_cues=[],
            compensating_muscles=comps,
            target_muscles=targets,
            biomechanics_reason=ai.biomechanics_reason.strip()
            or build_offline_safety_reason(e["zh"], marked_details, tags),
            citations=chosen_books,
            lesson_reference=reading,
            followup_questions=[],
            web_sources=chosen_web,
            web_search_used=bool(chosen_web),
        )

    if ai and mode == "model":
        chosen_books = [
            book_pool[idx] for idx in dict.fromkeys(ai.cited_book_indices) if 0 <= idx < len(book_pool)
        ]
        if not chosen_books:
            chosen_books = refs
        chosen_web = [
            WebSource(**web_pool[idx]) for idx in dict.fromkeys(ai.cited_web_indices) if 0 <= idx < len(web_pool)
        ]
        if not chosen_web and web_pool:
            chosen_web = [WebSource(**w) for w in web_pool[:2]]
        fups = [q.strip() for q in ai.followup_questions if q.strip()][:2] or [
            "按这几处调整试一组后，目标肌发力感有提升吗？"
        ]
        return Prescription(
            safety_alert=None,
            quick_cues=ai.quick_cues[:3],
            compensating_muscles=comps,
            target_muscles=targets,
            biomechanics_reason=ai.biomechanics_reason.strip(),
            citations=chosen_books,
            lesson_reference=reading,
            followup_questions=fups,
            web_sources=chosen_web,
            web_search_used=bool(chosen_web),
        )

    # Local / fallback deterministic textbook response
    options = [fault["cue"], "复查 · " + fault["check"], plan["cues"][0]] if fault else plan["cues"]
    old = [x for x in req.previous.quick_cues if x in options] if follow else []
    order = [0, 1] if compare else [2, 0] if "手臂" in tags and e["zh"] == "高位下拉" else [0, 2]
    if fault:
        order = [0, 1]
    if follow:
        order = sorted([0, 1, 2], key=lambda i: options[i] in old)[:2]

    if fault:
        reason = fault["why"]
        question = "调整后能做到「" + fault["check"] + "」吗？"
    else:
        reason = lesson["reason"] + " 按附录核对的目标关节活动为" + "、".join(plan["actions"]) + "。"
        if names:
            reason += f" 你在 3D 模型上标记了 {names}，建议先按下方口令调整握距、发力启动顺序与负荷后再对比发力感。"
        elif compare and comps:
            reason += f" 另对照 {plan['contrast']} 涉及的 {comps[0].name_zh}。"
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
        web_sources=[],
        web_search_used=False,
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
