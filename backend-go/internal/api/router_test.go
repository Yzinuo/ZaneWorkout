package api

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"zaneworkout-backend/internal/config"
	"zaneworkout-backend/internal/llm"
	"zaneworkout-backend/internal/safety"
)

func TestAuthAndSafety(t *testing.T) {
	cfg := &config.Config{
		GinMode:      "test",
		ServiceToken: "secret-token",
		LLMProvider:  "deepseek",
		LLMModel:     "deepseek-chat",
	}
	srv := NewServer(cfg, nil, nil, nil, llm.NewClient(cfg), nil)
	router := srv.Router()

	// Missing token -> 401
	w := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodGet, "/health", nil)
	router.ServeHTTP(w, req)
	if w.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401 without token, got %d", w.Code)
	}

	// Valid token -> 200
	w = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodGet, "/health", nil)
	req.Header.Set("X-Service-Token", "secret-token")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusOK {
		t.Fatalf("expected 200 with token, got %d", w.Code)
	}

	// Safety red flag short-circuit on /v1/diagnose
	body, _ := json.Marshal(map[string]any{
		"exercise_name": "杠铃卧推",
		"user_note":     "卧推时肩前侧锐痛伴弹响",
	})
	w = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/v1/diagnose", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Service-Token", "secret-token")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusOK {
		t.Fatalf("expected 200 on safety diagnose, got %d body=%s", w.Code, w.Body.String())
	}
	if w.Header().Get("X-Coach-Mode") != "safety" {
		t.Fatalf("expected X-Coach-Mode=safety, got %q", w.Header().Get("X-Coach-Mode"))
	}
	var resp Prescription
	if err := json.Unmarshal(w.Body.Bytes(), &resp); err != nil {
		t.Fatalf("decode prescription: %v", err)
	}
	if resp.SafetyAlert == nil || *resp.SafetyAlert != safety.StopMessage {
		t.Fatalf("expected STOP alert, got %+v", resp.SafetyAlert)
	}
	if len(resp.QuickCues) != 0 {
		t.Fatalf("expected empty quick_cues on safety alert, got %+v", resp.QuickCues)
	}
	if resp.BiomechanicsReason == "" {
		t.Fatalf("expected anatomical safety guidance in biomechanics_reason, got empty")
	}

	// Safety red flag short-circuit on /v1/rag/ask
	body, _ = json.Marshal(map[string]any{
		"question": "深蹲后膝盖刺痛还能继续练吗",
	})
	w = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/v1/rag/ask", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Service-Token", "secret-token")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusOK {
		t.Fatalf("expected 200 on safety rag ask, got %d", w.Code)
	}
	if w.Header().Get("X-Coach-Mode") != "safety" {
		t.Fatalf("expected safety mode header on rag ask, got %q", w.Header().Get("X-Coach-Mode"))
	}
}
