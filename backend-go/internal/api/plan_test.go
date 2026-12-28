package api

import (
	"bytes"
	"encoding/json"
	"math"
	"net/http"
	"net/http/httptest"
	"testing"

	"zaneworkout-backend/internal/config"
	"zaneworkout-backend/internal/llm"
	"zaneworkout-backend/internal/safety"
)

func TestPlanWeightMath(t *testing.T) {
	if got := estimate1RM(80, 5); math.Abs(got-93.333333) > 0.05 {
		t.Fatalf("expected Epley 1RM ~93.3, got %v", got)
	}
	if got := estimate1RM(100, 1); got != 100 {
		t.Fatalf("expected 1RM=100 for 1 rep, got %v", got)
	}

	kg, note := computeRecommendedWeight(100, 82.5, "杠铃", "RPE 8")
	if kg != "82.5" || note == "" {
		t.Fatalf("expected barbell 82.5, got kg=%q note=%q", kg, note)
	}
	kg, _ = computeRecommendedWeight(60, 72, "哑铃", "RPE 8")
	if kg != "44" {
		t.Fatalf("expected dumbbell rounded to 2kg step -> 44, got %q", kg)
	}
	kg, _ = computeRecommendedWeight(95, 70, "固定器械", "RPE 8")
	if kg != "65" {
		t.Fatalf("expected machine rounded to 5kg step -> 65, got %q", kg)
	}
	kg, note = computeRecommendedWeight(80, 80, "自重", "RPE 8")
	if kg != "" || note == "" {
		t.Fatalf("expected empty kg for bodyweight, got kg=%q note=%q", kg, note)
	}
	kg, note = computeRecommendedWeight(0, 80, "杠铃", "RPE 8")
	if kg != "" || note == "" {
		t.Fatalf("expected cold-start RPE fallback, got kg=%q note=%q", kg, note)
	}
}

func TestGeneratePlanAuthAndSafety(t *testing.T) {
	cfg := &config.Config{
		GinMode:      "test",
		ServiceToken: "secret-token",
		LLMProvider:  "deepseek",
		LLMModel:     "deepseek-chat",
	}
	srv := NewServer(cfg, nil, nil, nil, llm.NewClient(cfg), nil)
	router := srv.Router()

	body, _ := json.Marshal(map[string]any{"goal": "卧推突破瓶颈 4 周计划"})

	// Missing token -> 401
	w := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodPost, "/v1/plans/generate", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401 without token, got %d", w.Code)
	}

	// Safety red flag short-circuit -> 200 safety mode
	unsafeBody, _ := json.Marshal(map[string]any{"goal": "肩前侧锐痛麻木还能做卧推增力计划吗"})
	w = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/v1/plans/generate", bytes.NewReader(unsafeBody))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Service-Token", "secret-token")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusOK {
		t.Fatalf("expected 200 on safety plan generate, got %d body=%s", w.Code, w.Body.String())
	}
	if w.Header().Get("X-Coach-Mode") != "safety" {
		t.Fatalf("expected safety header, got %q", w.Header().Get("X-Coach-Mode"))
	}
	var resp GeneratePlanResponse
	if err := json.Unmarshal(w.Body.Bytes(), &resp); err != nil {
		t.Fatalf("decode response: %v", err)
	}
	if resp.SafetyAlert == nil || *resp.SafetyAlert != safety.StopMessage {
		t.Fatalf("expected STOP alert, got %+v", resp.SafetyAlert)
	}
	if len(resp.Days) != 0 {
		t.Fatalf("expected empty days on safety alert, got %d", len(resp.Days))
	}

	// Unconfigured LLM -> 503 (no fake local fallback template)
	w = httptest.NewRecorder()
	req = httptest.NewRequest(http.MethodPost, "/v1/plans/generate", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Service-Token", "secret-token")
	router.ServeHTTP(w, req)
	if w.Code != http.StatusServiceUnavailable {
		t.Fatalf("expected 503 when LLM unconfigured, got %d body=%s", w.Code, w.Body.String())
	}
}
