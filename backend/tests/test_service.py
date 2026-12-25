import os
import unittest
from unittest.mock import patch

from app.api.main import JOINT, STOP, app, books, exercises, lessons, unsafe
from fastapi.testclient import TestClient


class Tests(unittest.TestCase):
    def setUp(self):
        p = patch.dict(os.environ, {"SERVICE_TOKEN": "", "MODEL": "", "API_KEY": ""})
        p.start()
        self.addCleanup(p.stop)
        self.client = TestClient(app)

    def post(self, data, route="diagnose", **kwargs):
        r = self.client.post("/v1/" + route, json=data, **kwargs)
        self.assertEqual(r.status_code, 200, (data, r.text))
        return r.json()

    def test_exercises(self):
        self.assertEqual(len(exercises), 40)
        for e in exercises:
            expected = books[e["fig"]]
            for sex in ("Male", "Female"):
                b = e["roles"][sex]
                result = self.post(
                    dict(exercise_name=e["zh"], sex=sex, selected_anatomy_nodes=b["compensation"][:1])
                )
                self.assertFalse(result["safety_alert"])
                ref = lessons[e["fig"]]["reading"]
                self.assertEqual(result["lesson_reference"]["locator"], ref["locator"])
                self.assertEqual(result["lesson_reference"]["excerpt"], ref["anchor"])
                self.assertIn(lessons[e["fig"]]["reason"], result["biomechanics_reason"])
                self.assertEqual([m["id"] for m in result["target_muscles"]], b["prime"])
                self.assertEqual([m["id"] for m in result["compensating_muscles"]], b["compensation"][:1])
                self.assertEqual(result["quick_cues"], expected["cues"][:2])
                self.assertEqual(
                    result["citations"],
                    [
                        dict(
                            source=JOINT,
                            section=r["key"],
                            locator="印刷页 " + r["page"],
                            excerpt=r["excerpt"],
                        )
                        for r in expected["evidence"]
                    ],
                )

    def test_fault_specific_evidence(self):
        for lesson in lessons.values():
            for fault in lesson["faults"]:
                data = dict(exercise_name=lesson["name"], symptom_tags=["动作偏差·" + fault["label"]])
                result = self.post(data)
                self.assertEqual(result["biomechanics_reason"], fault["why"])
                self.assertEqual(result["quick_cues"], [fault["cue"], "复查 · " + fault["check"]])
                self.assertEqual(result["citations"][0]["excerpt"], fault["proof"]["excerpt"])
                self.assertEqual({n["name_zh"] for n in result["compensating_muscles"]}, set(fault["muscles"]))
        stopped = self.post(dict(data, user_note="手指麻木"))
        self.assertEqual(stopped["safety_alert"], STOP)
        self.assertEqual(stopped["quick_cues"], [])
        self.assertTrue(len(stopped["biomechanics_reason"]) > 20)

    def test_symptom_and_marked_parts(self):
        data = {
            "exercise_name": "高位下拉",
            "marked_parts": [
                {"id": "上斜方肌", "role": "compensating"},
                {"id": "肱二头肌长头", "role": "discomfort"},
            ],
            "symptom_tags": ["目标肌没感觉", "轻度发紧/卡顿"],
            "enable_web_search": False,
        }
        first = self.post(data)
        self.assertIsNone(first["safety_alert"])
        comp_names = {m["name_zh"] for m in first["compensating_muscles"]}
        self.assertIn("斜方肌降部", comp_names)
        self.assertIn("肱二头肌长头", comp_names)
        next_res = self.post(dict(data, previous=first, feedback="仍没感觉"), "followup")
        self.assertNotEqual(set(first["quick_cues"]), set(next_res["quick_cues"]))
        stopped = self.post(dict(data, previous=first, feedback="这一组有放射痛"), "followup")
        self.assertEqual(stopped["safety_alert"], STOP)
        self.assertEqual(stopped["quick_cues"], [])

    def test_wrong_lesson_page(self):
        with patch.dict(lessons["FIG.001"]["reading"], {"locator": "PDF 页 999999"}):
            self.assertEqual(
                self.client.post("/v1/diagnose", json={"exercise_name": "高位下拉"}).status_code, 503
            )

    def test_graded_safety(self):
        # Mild non-acute discomfort or soreness should NOT hard-stop
        for mild in ("肌肉没酸痛感", "不痛", "肩前侧有点紧绷发酸", "关节轻微卡顿不舒服"):
            self.assertFalse(unsafe(mild), mild)
        # Acute red flags MUST hard-stop and keep empty quick_cues while providing anatomical guidance
        for flag in (
            "卧推时肩前侧锐痛伴弹响",
            "关节锐痛",
            "刺 痛",
            "麻木",
            "放射痛",
            "弹响伴痛",
            "急性拉伤",
            "sharp pain",
            "numbness",
        ):
            r = self.post(
                dict(
                    exercise_name="杠铃卧推",
                    marked_parts=[{"id": "三角肌锁骨部", "role": "discomfort"}],
                    user_note=flag,
                    enable_web_search=False,
                )
            )
            self.assertEqual(r["safety_alert"], STOP, flag)
            self.assertEqual(r["quick_cues"], [])
            self.assertIn("三角肌锁骨部", r["biomechanics_reason"])
            r2 = self.post(dict(exercise_name="杠铃卧推", previous=r, feedback="继续吗"), "followup")
            self.assertEqual(r2["safety_alert"], STOP)
            self.assertEqual(r2["quick_cues"], [])

    @patch("app.api.main.search_deepseek_web")
    @patch("app.llm.provider.httpx.post")
    def test_freeform_model_with_web_search(self, post, web_search):
        web_search.return_value = [
            {
                "title": "Bench Press Shoulder Mechanics",
                "url": "https://exrx.net/WeightExercises/PectoralSternal/BBBenchPress",
                "domain": "exrx.net",
                "snippet": "Flaring elbows toward 90 degrees shifts load to the anterior deltoid.",
            }
        ]
        post.return_value.json.return_value = {
            "choices": [
                {
                    "message": {
                        "content": (
                            '{"safety_alert":null,'
                            '"biomechanics_reason":"下放时肘部外展角度过大且肩胛未沉稳，使三角肌前束承担了过多水平内收力矩。",'
                            '"quick_cues":["手肘与躯干夹角收至约45度","先沉肩贴凳再下放杠铃至下胸线"],'
                            '"cited_book_indices":[0,999],'
                            '"cited_web_indices":[0,99],'
                            '"followup_questions":["收肘到45度后胸大肌发力感是否更明显？"]}'
                        )
                    }
                }
            ]
        }
        res = self.post(
            {
                "exercise_name": "杠铃卧推",
                "marked_parts": [{"id": "三角肌锁骨部", "role": "compensating"}],
                "user_note": "推的时候肩前侧发紧抢发力",
                "enable_web_search": True,
            },
            headers={"X-Model": "deepseek-chat", "X-API-Key": "dummy"},
        )
        self.assertIsNone(res["safety_alert"])
        self.assertIn("三角肌前束", res["biomechanics_reason"])
        self.assertEqual(len(res["quick_cues"]), 2)
        self.assertEqual(len(res["citations"]), 1)
        self.assertEqual(len(res["web_sources"]), 1)
        self.assertTrue(res["web_search_used"])
        self.assertEqual(res["web_sources"][0]["domain"], "exrx.net")

    def test_library(self):
        self.assertGreaterEqual(self.client.get("/health").json()["books"], 9)
        hits = self.client.get("/v1/knowledge/search", params={"q": "upper trapezius"}).json()["results"]
        self.assertEqual(len(hits), 6)
        self.assertTrue(any("斜方肌" in x["body"] for x in hits))
        with patch.dict(os.environ, {"SERVICE_TOKEN": "test"}):
            self.assertEqual(self.client.get("/health").status_code, 401)
            self.assertEqual(self.client.get("/health", headers={"X-Service-Token": "test"}).status_code, 200)

    @patch("app.api.main.retrieval", return_value=[])
    def test_missing_evidence(self, _):
        self.assertEqual(
            self.client.post("/v1/diagnose", json={"exercise_name": "高位下拉"}).status_code, 503
        )
