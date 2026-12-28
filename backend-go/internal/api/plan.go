package api

import (
	"fmt"
	"math"
	"net/http"
	"strconv"
	"strings"
	"sync"

	"github.com/gin-gonic/gin"

	"zaneworkout-backend/internal/assets"
	"zaneworkout-backend/internal/llm"
	"zaneworkout-backend/internal/rag"
	"zaneworkout-backend/internal/safety"
)

type HistoryStatInput struct {
	Fig          string  `json:"fig"`
	Name         string  `json:"name"`
	Est1RMKg     float64 `json:"est_1rm_kg"`
	BestWeightKg float64 `json:"best_weight_kg"`
	LastBest     string  `json:"last_best"`
	Sessions     int     `json:"sessions"`
}

type ManualBenchmarkInput struct {
	Fig      string  `json:"fig"`
	WeightKg float64 `json:"weight_kg"`
	Reps     int     `json:"reps"`
}

type GeneratePlanRequest struct {
	Goal             string                 `json:"goal"`
	Category         string                 `json:"category"`
	Weeks            int                    `json:"weeks"`
	DaysPerWeek      int                    `json:"days_per_week"`
	EnableWebSearch  bool                   `json:"enable_web_search"`
	HistoryStats     []HistoryStatInput     `json:"history_stats"`
	ManualBenchmarks []ManualBenchmarkInput `json:"manual_benchmarks"`
	Rolling7dLoad    string                 `json:"rolling_7d_load"`
	LocalDigest      string                 `json:"local_digest"`
}

type PlanItemResponse struct {
	Fig           string  `json:"fig"`
	Name          string  `json:"name"`
	Equipment     string  `json:"equipment"`
	Sets          int     `json:"sets"`
	Reps          string  `json:"reps"`
	IntensityPct  float64 `json:"intensity_pct"`
	RPE           string  `json:"rpe"`
	Basis1RMKg    float64 `json:"basis_1rm_kg"`
	RecommendedKg string  `json:"recommended_kg"`
	WeightNote    string  `json:"weight_note"`
	Cue           string  `json:"cue"`
}

type PlanDayResponse struct {
	Week     int                `json:"week"`
	DayIndex int                `json:"day_index"`
	Phase    string             `json:"phase"`
	Title    string             `json:"title"`
	Focus    string             `json:"focus"`
	Items    []PlanItemResponse `json:"items"`
}

type GeneratePlanResponse struct {
	SafetyAlert *string           `json:"safety_alert"`
	Mode        string            `json:"mode"`
	Name        string            `json:"name"`
	GoalTag     string            `json:"goal_tag"`
	Weeks       int               `json:"weeks"`
	Summary     string            `json:"summary"`
	Principle   string            `json:"principle"`
	Days        []PlanDayResponse `json:"days"`
	Citations   []Citation        `json:"citations"`
	WebSources  []llm.WebSource   `json:"web_sources"`
}

func exerciseEquipment(zh string) string {
	switch zh {
	case "俯卧撑", "仰卧卷腹", "臀桥", "保加利亚分腿蹲", "站姿提踵":
		return "自重"
	case "引体向上":
		return "单杠"
	case "罗马尼亚硬拉":
		return "杠铃"
	case "锤式弯举", "过顶臂屈伸", "反向飞鸟", "高脚杯深蹲":
		return "哑铃"
	case "高位下拉", "坐姿划船", "直臂下压":
		return "绳索"
	}
	switch {
	case strings.Contains(zh, "杠铃"):
		return "杠铃"
	case strings.Contains(zh, "哑铃"):
		return "哑铃"
	case strings.Contains(zh, "绳索"):
		return "绳索"
	default:
		return "固定器械"
	}
}

func estimate1RM(weightKg float64, reps int) float64 {
	if weightKg <= 0 || reps <= 0 {
		return 0
	}
	if reps <= 1 {
		return weightKg
	}
	return weightKg * (1.0 + float64(reps)/30.0)
}

func equipmentStepKg(equipment string) float64 {
	switch equipment {
	case "杠铃":
		return 2.5
	case "哑铃":
		return 2.0
	case "固定器械", "绳索":
		return 5.0
	default:
		return 0
	}
}

func formatCleanNumber(v float64) string {
	rounded := math.Round(v*10) / 10
	if math.Abs(rounded-math.Round(rounded)) < 0.001 {
		return strconv.FormatInt(int64(math.Round(rounded)), 10)
	}
	return strings.TrimRight(strings.TrimRight(fmt.Sprintf("%.1f", rounded), "0"), ".")
}

func formatPercent(pct float64) string {
	if math.Abs(pct-math.Round(pct)) < 0.05 {
		return fmt.Sprintf("%.0f%%", math.Round(pct))
	}
	return fmt.Sprintf("%.1f%%", pct)
}

func computeRecommendedWeight(est1RM, intensityPct float64, equipment, rpe string) (string, string) {
	labelRPE := strings.TrimSpace(rpe)
	if labelRPE == "" {
		labelRPE = "RPE 8"
	}
	step := equipmentStepKg(equipment)
	if step == 0 {
		return "", labelRPE + " · 自重（可按体感额外负重）"
	}
	if est1RM > 0 && intensityPct >= 30 && intensityPct <= 105 {
		raw := est1RM * (intensityPct / 100.0)
		rounded := math.Round(raw/step) * step
		if rounded < step {
			rounded = step
		}
		kgText := formatCleanNumber(rounded)
		note := fmt.Sprintf("估算 1RM %skg × %s（%s %skg 刻度）", formatCleanNumber(est1RM), formatPercent(intensityPct), equipment, formatCleanNumber(step))
		return kgText, note
	}
	if intensityPct >= 30 && intensityPct <= 105 {
		return "", fmt.Sprintf("%s（约 %s 1RM · 暂无历史，请首组试重）", labelRPE, formatPercent(intensityPct))
	}
	return "", labelRPE + " · 暂无历史，请首组试重"
}

func validRepsGoal(raw string) string {
	s := strings.TrimSpace(strings.ReplaceAll(strings.ReplaceAll(raw, "–", "-"), "－", "-"))
	if s == "" || len(s) > 7 {
		return "8-12"
	}
	for _, r := range s {
		if (r < '0' || r > '9') && r != '-' {
			return "8-12"
		}
	}
	if strings.Contains(s, "-") {
		parts := strings.Split(s, "-")
		if len(parts) != 2 {
			return "8-12"
		}
		a, err1 := strconv.Atoi(parts[0])
		b, err2 := strconv.Atoi(parts[1])
		if err1 != nil || err2 != nil || a <= 0 || b < a {
			return "8-12"
		}
		return fmt.Sprintf("%d-%d", a, b)
	}
	v, err := strconv.Atoi(s)
	if err != nil || v <= 0 {
		return "8-12"
	}
	return strconv.Itoa(v)
}

func (s *Server) handleGeneratePlan(c *gin.Context) {
	var req GeneratePlanRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "请输入有效的计划目标"})
		return
	}
	goal := strings.TrimSpace(req.Goal)
	if goal == "" || len([]rune(goal)) > 400 {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "目标描述长度需在 1–400 字之间"})
		return
	}
	if safety.AnyUnsafe(goal) {
		msg := safety.StopMessage
		resp := GeneratePlanResponse{
			SafetyAlert: &msg,
			Mode:        "safety",
			Days:        []PlanDayResponse{},
			Citations:   []Citation{},
			WebSources:  []llm.WebSource{},
		}
		c.Header("X-Coach-Mode", "safety")
		s.logCoach(c, "plan_generate", "", goal, "safety", true, resp)
		c.JSON(http.StatusOK, resp)
		return
	}

	key := c.GetHeader("X-API-Key")
	model := c.GetHeader("X-Model")
	if !s.llmClient.Configured(key, model) {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "AI 计划服务暂不可用，请检查服务器 DeepSeek API Key 配置"})
		return
	}

	ctx := c.Request.Context()

	// Build authoritative 1RM map from client history overlaid by manual benchmarks (manual wins).
	oneRM := make(map[string]float64, len(req.HistoryStats)+len(req.ManualBenchmarks))
	for _, st := range req.HistoryStats {
		if st.Fig != "" && st.Est1RMKg > 0 {
			oneRM[st.Fig] = st.Est1RMKg
		}
	}
	for _, mb := range req.ManualBenchmarks {
		if mb.Fig != "" && mb.WeightKg > 0 && mb.Reps > 0 {
			est := estimate1RM(mb.WeightKg, mb.Reps)
			if est > 0 {
				oneRM[mb.Fig] = est
			}
		}
	}

	digest := strings.TrimSpace(req.LocalDigest)
	if (digest == "" || strings.Contains(digest, "暂无")) && s.workouts != nil && s.catalog != nil {
		if sum, err := s.workouts.Summary(ctx, 28, func(fig string) string {
			if e, ok := s.catalog.FindExercise(fig); ok {
				return e.Zh
			}
			return ""
		}); err == nil {
			digest = sum.Digest
		}
	}

	catalogOptions := make([]llm.PlanExerciseOption, 0)
	byFig := make(map[string]assets.Exercise)
	if s.catalog != nil {
		catalogOptions = make([]llm.PlanExerciseOption, 0, len(s.catalog.Exercises))
		for _, e := range s.catalog.Exercises {
			byFig[e.Fig] = e
			catalogOptions = append(catalogOptions, llm.PlanExerciseOption{
				Fig:       e.Fig,
				Zh:        e.Zh,
				Region:    e.Region,
				Equipment: exerciseEquipment(e.Zh),
			})
		}
	}

	// Concurrent textbook RAG search + optional DeepSeek web search.
	var (
		wg         sync.WaitGroup
		bookChunks []rag.Chunk
		webSources []llm.WebSource
	)
	wg.Add(1)
	go func() {
		defer wg.Done()
		if s.retriever == nil {
			return
		}
		expanded := goal + " " + req.Category + " 超量恢复 渐进超负荷 周期化 1RM 力量训练 肌肥大 supercompensation progressive overload periodization"
		if found, err := s.retriever.Search(ctx, expanded, nil, "", 8); err == nil {
			bookChunks = found
		}
	}()
	if req.EnableWebSearch {
		wg.Add(1)
		go func() {
			defer wg.Done()
			webQuery := goal + " 周期训练计划 1RM 百分比 超量恢复"
			webSources = s.llmClient.SearchDeepSeekWeb(ctx, webQuery, key, 4)
		}()
	}
	wg.Wait()

	bookSources := make([]llm.CoachBookSource, 0, len(bookChunks))
	for i, ch := range bookChunks {
		excerpt := strings.TrimSpace(ch.Body)
		if len([]rune(excerpt)) > 320 {
			excerpt = string([]rune(excerpt)[:320]) + "…"
		}
		bookSources = append(bookSources, llm.CoachBookSource{
			Index:   i,
			Source:  ch.Source,
			Section: ch.Section,
			Locator: ch.Locator,
			Excerpt: excerpt,
		})
	}

	payload := map[string]any{
		"goal":              goal,
		"category":          strings.TrimSpace(req.Category),
		"weeks_requested":   req.Weeks,
		"days_per_week":     req.DaysPerWeek,
		"local_digest":      digest,
		"rolling_7d_load":   strings.TrimSpace(req.Rolling7dLoad),
		"history_stats":     req.HistoryStats,
		"manual_benchmarks": req.ManualBenchmarks,
		"catalog":           catalogOptions,
	}

	raw, mode := s.llmClient.GeneratePlan(ctx, payload, bookSources, webSources, key, model)
	if raw == nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "AI 计划生成暂时失败，请稍后重试"})
		return
	}
	if raw.SafetyAlert != nil && strings.TrimSpace(*raw.SafetyAlert) != "" {
		msg := strings.TrimSpace(*raw.SafetyAlert)
		resp := GeneratePlanResponse{
			SafetyAlert: &msg,
			Mode:        "safety",
			Days:        []PlanDayResponse{},
			Citations:   []Citation{},
			WebSources:  []llm.WebSource{},
		}
		c.Header("X-Coach-Mode", "safety")
		s.logCoach(c, "plan_generate", "", goal, "safety", true, resp)
		c.JSON(http.StatusOK, resp)
		return
	}

	maxWeek := 1
	daysOut := make([]PlanDayResponse, 0, len(raw.Days))
	for _, d := range raw.Days {
		if len(daysOut) >= 16 {
			break
		}
		itemsOut := make([]PlanItemResponse, 0, len(d.Items))
		for _, it := range d.Items {
			ex, ok := byFig[strings.TrimSpace(it.Fig)]
			if !ok {
				continue
			}
			sets := it.Sets
			if sets < 1 {
				sets = 3
			}
			if sets > 8 {
				sets = 8
			}
			reps := validRepsGoal(it.Reps)
			eq := exerciseEquipment(ex.Zh)
			est := oneRM[ex.Fig]
			recKg, note := computeRecommendedWeight(est, it.IntensityPct, eq, it.RPE)
			rpe := strings.TrimSpace(it.RPE)
			if rpe == "" {
				rpe = "RPE 8"
			}
			itemsOut = append(itemsOut, PlanItemResponse{
				Fig:           ex.Fig,
				Name:          ex.Zh,
				Equipment:     eq,
				Sets:          sets,
				Reps:          reps,
				IntensityPct:  it.IntensityPct,
				RPE:           rpe,
				Basis1RMKg:    math.Round(est*10) / 10,
				RecommendedKg: recKg,
				WeightNote:    note,
				Cue:           strings.TrimSpace(it.Cue),
			})
		}
		if len(itemsOut) == 0 {
			continue
		}
		wk := d.Week
		if wk < 1 {
			wk = 1
		}
		if wk > maxWeek {
			maxWeek = wk
		}
		dayIdx := d.DayIndex
		if dayIdx < 0 {
			dayIdx = len(daysOut)
		}
		title := strings.TrimSpace(d.Title)
		if title == "" {
			title = fmt.Sprintf("第 %d 周训练", wk)
		}
		phase := strings.TrimSpace(d.Phase)
		if phase == "" {
			phase = "主训"
		}
		daysOut = append(daysOut, PlanDayResponse{
			Week:     wk,
			DayIndex: dayIdx,
			Phase:    phase,
			Title:    title,
			Focus:    strings.TrimSpace(d.Focus),
			Items:    itemsOut,
		})
	}
	if len(daysOut) == 0 {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "生成的计划未能匹配内置动作库，请换个描述重试"})
		return
	}

	weeks := raw.Weeks
	if weeks < maxWeek {
		weeks = maxWeek
	}
	goalTag := strings.TrimSpace(raw.GoalTag)
	if goalTag == "" {
		goalTag = strings.TrimSpace(req.Category)
	}
	if goalTag == "" || goalTag == "自动" {
		goalTag = "定制周期"
	}

	citations := pickBookCitations(bookSources, raw.CitedBookIndices, nil)
	webs := pickWebSources(webSources, raw.CitedWebIndices, len(raw.CitedWebIndices) == 0 && len(webSources) > 0)

	resp := GeneratePlanResponse{
		SafetyAlert: nil,
		Mode:        mode,
		Name:        strings.TrimSpace(raw.Name),
		GoalTag:     goalTag,
		Weeks:       weeks,
		Summary:     strings.TrimSpace(raw.Summary),
		Principle:   strings.TrimSpace(raw.Principle),
		Days:        daysOut,
		Citations:   citations,
		WebSources:  webs,
	}
	c.Header("X-Coach-Mode", mode)
	s.logCoach(c, "plan_generate", "", goal, mode, false, resp)
	c.JSON(http.StatusOK, resp)
}
