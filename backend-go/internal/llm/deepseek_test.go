package llm

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"zaneworkout-backend/internal/config"
	"zaneworkout-backend/internal/rag"
)

func mockServer(t *testing.T, reply string) *httptest.Server {
	t.Helper()
	return httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"choices": []map[string]any{
				{"message": map[string]string{"content": reply}},
			},
		})
	}))
}

func TestChooseCues(t *testing.T) {
	srv := mockServer(t, `{"stop":false,"order":[2,1]}`)
	defer srv.Close()
	cli := NewClient(&config.Config{LLMBaseURL: srv.URL, LLMModel: "deepseek-chat", LLMAPIKey: "test"})
	ch, mode := cli.ChooseCues(context.Background(), map[string]any{}, []string{"a", "b", "c"}, nil, "", "")
	if mode != "model" || ch == nil || len(ch.Order) != 2 || ch.Order[0] != 2 {
		t.Fatalf("unexpected result: mode=%s ch=%+v", mode, ch)
	}

	srvStop := mockServer(t, `{"stop":true}`)
	defer srvStop.Close()
	cliStop := NewClient(&config.Config{LLMBaseURL: srvStop.URL, LLMModel: "deepseek-chat", LLMAPIKey: "test"})
	ch, mode = cliStop.ChooseCues(context.Background(), map[string]any{}, []string{"a", "b", "c"}, nil, "", "")
	if mode != "model" || ch == nil || !ch.Stop {
		t.Fatalf("expected stop=true, got mode=%s ch=%+v", mode, ch)
	}

	srvFake := mockServer(t, `{"stop":false,"order":[2,1],"citations":["fake"]}`)
	defer srvFake.Close()
	cliFake := NewClient(&config.Config{LLMBaseURL: srvFake.URL, LLMModel: "deepseek-chat", LLMAPIKey: "test"})
	ch, mode = cliFake.ChooseCues(context.Background(), map[string]any{}, []string{"a", "b", "c"}, nil, "", "")
	if mode != "fallback" || ch != nil {
		t.Fatalf("expected fallback for unexpected keys, got mode=%s ch=%+v", mode, ch)
	}
}

func TestAnswerRAGFiltersFakeCitations(t *testing.T) {
	srv := mockServer(t, `{"safety_alert":null,"answer":"建议每公斤体重摄入足量蛋白质。","key_points":["分餐摄入"],"cited_chunk_ids":[101,999999],"followup_questions":["要看具体食谱吗？"]}`)
	defer srv.Close()
	cli := NewClient(&config.Config{LLMBaseURL: srv.URL, LLMModel: "deepseek-chat", LLMAPIKey: "test"})
	chunks := []rag.Chunk{
		{ID: 101, Source: "中国营养科学全书", Section: "蛋白质", Locator: "PDF 页 42", Body: "蛋白质参考摄入内容"},
	}
	out, cits, mode := cli.AnswerRAG(context.Background(), "蛋白质吃多少", "", "", chunks, "", "")
	if mode != "model" || out == nil {
		t.Fatalf("expected model response, got mode=%s out=%+v", mode, out)
	}
	if len(cits) != 1 || cits[0].ChunkID != 101 {
		t.Fatalf("expected only chunk 101 after filtering fake id 999999, got %+v", cits)
	}
}

func TestVerifyKey(t *testing.T) {
	okSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/models" {
			t.Errorf("unexpected path: %s", r.URL.Path)
		}
		if r.Header.Get("Authorization") != "Bearer sk-good" {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte(`{"data":[]}`))
	}))
	defer okSrv.Close()

	cli := NewClient(&config.Config{LLMBaseURL: okSrv.URL, LLMModel: "deepseek-chat"})
	valid, status, err := cli.VerifyKey(context.Background(), "sk-good")
	if err != nil || !valid || status != http.StatusOK {
		t.Fatalf("expected valid 200, got valid=%v status=%d err=%v", valid, status, err)
	}
	valid, status, err = cli.VerifyKey(context.Background(), "sk-bad")
	if err != nil || valid || status != http.StatusUnauthorized {
		t.Fatalf("expected invalid 401, got valid=%v status=%d err=%v", valid, status, err)
	}
}

func TestSearchDeepSeekWebAndAnalyzeCoach(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.URL.Path == "/v1/tools/search" {
			_ = json.NewEncoder(w).Encode(map[string]any{
				"results": []map[string]any{
					{
						"title":   "Bench Press Anterior Deltoid Mechanics",
						"url":     "https://www.exrx.net/WeightExercises/PectoralSternal/BBBenchPress",
						"summary": "Excessive elbow flare increases anterior deltoid moment arm.",
					},
				},
			})
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"choices": []map[string]any{
				{
					"message": map[string]string{
						"content": `{"safety_alert":null,"biomechanics_reason":"肘部外展角度过大导致三角肌前束主导水平内收。","quick_cues":["手肘收至45度夹角","先沉肩贴紧卧推凳"],"cited_book_indices":[0],"cited_web_indices":[0],"followup_questions":["收肘后胸大肌发力感增强了吗？"]}`,
					},
				},
			},
		})
	}))
	defer srv.Close()

	cli := NewClient(&config.Config{LLMBaseURL: srv.URL, LLMModel: "deepseek-chat", LLMAPIKey: "test"})
	web := cli.SearchDeepSeekWeb(context.Background(), "杠铃卧推 三角肌前束", "", 4)
	if len(web) != 1 || web[0].Domain != "exrx.net" {
		t.Fatalf("unexpected web search results: %+v", web)
	}
	books := []CoachBookSource{{Index: 0, Source: "推拿按摩的解剖学基础 · 附录", Section: "肩水平内收", Locator: "印刷页 409", Excerpt: "胸大肌 三角肌锁骨部"}}
	out, mode := cli.AnalyzeCoach(context.Background(), map[string]any{"exercise": "杠铃卧推"}, books, web, "", "", false)
	if mode != "model" || out == nil || len(out.QuickCues) != 2 || len(out.CitedWebIndices) != 1 {
		t.Fatalf("unexpected analysis: mode=%s out=%+v", mode, out)
	}
}
