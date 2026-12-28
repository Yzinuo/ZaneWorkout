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

func TestAnalyzeExerciseAuthSafetyAndOfflineFallback(t *testing.T) {
	cfg := &config.Config{
		GinMode:      "test",
		ServiceToken: "secret-token",
		LLMProvider:  "deepseek",
		LLMModel:     "deepseek-chat",
	}
	srv := NewServer(cfg, nil, nil, nil, llm.NewClient(cfg), nil)
	router := srv.Router()

	body, _ := json.Marshal(map[string]any{"exercise_name": "单臂绳索高位划船", "sex": "Male"})

	// Missing token -> 401
	w := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodPost, "/v1/exercises/analyze", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401 without token, got %d", w.Code)
	}

	// Authorized local fallback -> 200 with matched ref_fig & biomechanics
	w = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/v1/exercises/analyze", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Service-Token", "secret-token")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", w.Code, w.Body.String())
	}
	var resp AnalyzeExerciseResponse
	if err := json.Unmarshal(w.Body.Bytes(), &resp); err != nil {
		t.Fatalf("decode response: %v", err)
	}
	if resp.RefFig != "FIG.012" {
		t.Fatalf("expected ref_fig FIG.012 for single-arm cable row, got %q", resp.RefFig)
	}
	if resp.Biomechanics.MuscleActionNote == "" || len(resp.Steps) == 0 {
		t.Fatalf("expected non-empty biomechanics and steps, got %+v", resp)
	}

	// Red-flag input -> safety_alert
	unsafeBody, _ := json.Marshal(map[string]any{"exercise_name": "卧推肩前侧锐痛伴弹响"})
	w = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/v1/exercises/analyze", bytes.NewReader(unsafeBody))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Service-Token", "secret-token")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusOK {
		t.Fatalf("expected 200 on safety check, got %d", w.Code)
	}
	var safeResp AnalyzeExerciseResponse
	_ = json.Unmarshal(w.Body.Bytes(), &safeResp)
	if safeResp.SafetyAlert == nil || *safeResp.SafetyAlert != safety.StopMessage {
		t.Fatalf("expected safety stop message, got %+v", safeResp.SafetyAlert)
	}
}
