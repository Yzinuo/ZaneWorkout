package api

import (
	"net/http"
	"strconv"
	"strings"
	"sync"

	"github.com/gin-gonic/gin"

	"zaneworkout-backend/internal/llm"
	"zaneworkout-backend/internal/rag"
	"zaneworkout-backend/internal/safety"
)

type AnalyzeExerciseRequest struct {
	ExerciseName    string `json:"exercise_name" binding:"required"`
	Sex             string `json:"sex"`
	EnableWebSearch *bool  `json:"enable_web_search"`
}

type AnalyzeExerciseResponse struct {
	SafetyAlert    *string                     `json:"safety_alert"`
	Mode           string                      `json:"mode"`
	Name           string                      `json:"name"`
	En             string                      `json:"en"`
	Region         string                      `json:"region"`
	Joint          string                      `json:"joint"`
	Direction      string                      `json:"direction"`
	RefFig         string                      `json:"ref_fig"`
	PrimeZh        []string                    `json:"prime_zh"`
	SynergistZh    []string                    `json:"synergist_zh"`
	StabilizerZh   []string                    `json:"stabilizer_zh"`
	CompensationZh []string                    `json:"compensation_zh"`
	Biomechanics   llm.AnalyzedBiomechanicsRaw `json:"biomechanics"`
	Steps          []llm.AnalyzedStepRaw       `json:"steps"`
	Cues           []string                    `json:"cues"`
	Citations      []Citation                  `json:"citations"`
	WebSources     []llm.WebSource             `json:"web_sources"`
}

func (s *Server) handleAnalyzeExercise(c *gin.Context) {
	var req AnalyzeExerciseRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "请输入动作名称"})
		return
	}
	name := strings.TrimSpace(req.ExerciseName)
	if name == "" || len([]rune(name)) > 80 {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "动作名称长度需在 1–80 字之间"})
		return
	}
	sex := req.Sex
	if sex == "" {
		sex = "Male"
	}
	if safety.AnyUnsafe(name) {
		msg := safety.StopMessage
		c.Header("X-Coach-Mode", "safety")
		c.JSON(http.StatusOK, AnalyzeExerciseResponse{SafetyAlert: &msg, Mode: "safety", Name: name})
		return
	}

	wantWeb := true
	if req.EnableWebSearch != nil {
		wantWeb = *req.EnableWebSearch
	}
	key := c.GetHeader("X-API-Key")
	model := c.GetHeader("X-Model")

	var hits []rag.Chunk
	var webPool []llm.WebSource
	var wg sync.WaitGroup
	if s.retriever != nil {
		wg.Add(1)
		go func() {
			defer wg.Done()
			if r, err := s.retriever.Search(c.Request.Context(), name+" 参与肌肉 关节活动 生物力学 力矩", nil, "", 6); err == nil {
				hits = r
			}
		}()
	}
	if wantWeb && s.llmClient != nil && s.llmClient.Configured(key, model) {
		wg.Add(1)
		go func() {
			defer wg.Done()
			webPool = s.llmClient.SearchDeepSeekWeb(c.Request.Context(), name+" 运动解剖 参与肌肉 力学分析 biomechanics", key, 3)
		}()
	}
	wg.Wait()

	bookPool := make([]llm.CoachBookSource, 0, len(hits))
	for i, h := range hits {
		exText := strings.TrimSpace(h.Body)
		if len([]rune(exText)) > 360 {
			exText = string([]rune(exText)[:360])
		}
		bookPool = append(bookPool, llm.CoachBookSource{
			Index: i, Source: h.Source, Section: h.Section, Locator: h.Locator, Excerpt: exText,
		})
	}

	catalogOpts := make([]map[string]string, 0, 40)
	if s.catalog != nil {
		for _, ex := range s.catalog.Exercises {
			catalogOpts = append(catalogOpts, map[string]string{
				"fig": ex.Fig, "zh": ex.Zh, "region": ex.Region, "joint": ex.Joint,
			})
		}
	}

	ai, mode := s.llmClient.AnalyzeExercise(c.Request.Context(), map[string]any{
		"exercise_name": name,
		"sex":           sex,
		"catalog":       catalogOpts,
	}, bookPool, webPool, key, model)
	c.Header("X-Coach-Mode", mode)

	if ai != nil && mode == "safety" && ai.SafetyAlert != nil {
		c.JSON(http.StatusOK, AnalyzeExerciseResponse{SafetyAlert: ai.SafetyAlert, Mode: "safety", Name: name})
		return
	}

	if ai != nil && mode == "model" {
		refFig := strings.TrimSpace(ai.RefFig)
		validRef := false
		if s.catalog != nil {
			for _, ex := range s.catalog.Exercises {
				if ex.Fig == refFig {
					validRef = true
					break
				}
			}
		}
		if !validRef {
			refFig = s.inferFallbackRefFig(name)
		}
		cits := pickBookCitations(bookPool, ai.CitedBookIndices, nil)
		webs := pickWebSources(webPool, ai.CitedWebIndices, true)
		c.JSON(http.StatusOK, AnalyzeExerciseResponse{
			SafetyAlert:    nil,
			Mode:           "model",
			Name:           ai.Name,
			En:             ai.En,
			Region:         ai.Region,
			Joint:          ai.Joint,
			Direction:      ai.Direction,
			RefFig:         refFig,
			PrimeZh:        ai.PrimeZh,
			SynergistZh:    ai.SynergistZh,
			StabilizerZh:   ai.StabilizerZh,
			CompensationZh: ai.CompensationZh,
			Biomechanics:   ai.Biomechanics,
			Steps:          ai.Steps,
			Cues:           ai.Cues,
			Citations:      cits,
			WebSources:     webs,
		})
		return
	}

	// Deterministic local fallback when LLM is unavailable
	refFig := s.inferFallbackRefFig(name)
	resp := s.buildOfflineExerciseAnalysis(name, sex, refFig, bookPool)
	c.JSON(http.StatusOK, resp)
}

func (s *Server) inferFallbackRefFig(name string) string {
	low := strings.ToLower(name)
	has := func(words ...string) bool {
		for _, w := range words {
			if strings.Contains(low, w) {
				return true
			}
		}
		return false
	}
	switch {
	case has("上斜", "incline") && has("卧推", "推胸", "press"):
		return "FIG.005"
	case has("夹胸", "飞鸟", "fly", "crossover") && !has("反", "后束", "reverse"):
		return "FIG.007"
	case has("卧推", "推胸", "bench", "chest press", "臂屈伸"):
		return "FIG.002"
	case has("下拉", "pulldown", "引体"):
		return "FIG.001"
	case has("单臂", "single", "one-arm") && has("划船", "row"):
		return "FIG.012"
	case has("划船", "row"):
		return "FIG.010"
	case has("侧平举", "lateral"):
		return "FIG.015"
	case has("推举", "肩推", "overhead"):
		return "FIG.014"
	case has("硬拉", "deadlift", "rdl"):
		return "FIG.003"
	case has("臀推", "hip thrust"):
		return "FIG.028"
	case has("深蹲", "哈克", "squat"):
		return "FIG.020"
	case has("腿弯举", "leg curl"):
		return "FIG.025"
	case has("弯举", "curl", "二头"):
		return "FIG.033"
	case has("下压", "pushdown", "三头"):
		return "FIG.036"
	case has("卷腹", "crunch"):
		return "FIG.038"
	default:
		return "FIG.001"
	}
}

func (s *Server) buildOfflineExerciseAnalysis(name, sex, refFig string, bookPool []llm.CoachBookSource) AnalyzeExerciseResponse {
	region, joint, direction, en := "背", "肩伸", "肩关节伸直", name
	var prime, syn, stab, comp, cues []string
	if s.catalog != nil {
		for _, ex := range s.catalog.Exercises {
			if ex.Fig == refFig {
				region, joint, direction, en = ex.Region, ex.Joint, ex.Direction, ex.En
				cues = ex.Cues
				nodes := s.catalog.Nodes[sex]
				if r, ok := ex.Roles[sex]; ok {
					collect := func(ids []int, limit int) []string {
						seen := map[string]struct{}{}
						out := make([]string, 0, limit)
						for _, id := range ids {
							zh := nodes[strconv.Itoa(id)].Zh
							if zh == "" {
								continue
							}
							if _, dup := seen[zh]; !dup {
								seen[zh] = struct{}{}
								out = append(out, zh)
								if len(out) >= limit {
									break
								}
							}
						}
						return out
					}
					prime = collect(r.Prime, 3)
					syn = collect(r.Synergist, 3)
					stab = collect(r.Stabilizer, 2)
					comp = collect(r.Compensation, 2)
				}
				break
			}
		}
	}
	if len(prime) == 0 {
		prime = []string{"背阔肌"}
	}
	if len(cues) == 0 {
		cues = []string{"先稳定核心与支点关节", "感受目标肌起止点拉近", "离心阶段慢放控制"}
	}
	cits := make([]Citation, 0, 2)
	for i := 0; i < len(bookPool) && i < 2; i++ {
		b := bookPool[i]
		cits = append(cits, Citation{Source: b.Source, Section: b.Section, Locator: b.Locator, Excerpt: b.Excerpt})
	}
	return AnalyzeExerciseResponse{
		Mode:           "local",
		Name:           name,
		En:             en,
		Region:         region,
		Joint:          joint,
		Direction:      direction,
		RefFig:         refFig,
		PrimeZh:        prime,
		SynergistZh:    syn,
		StabilizerZh:   stab,
		CompensationZh: comp,
		Biomechanics: llm.AnalyzedBiomechanicsRaw{
			FulcrumLabel:         joint,
			LeverBoneLabel:       "活动骨段杠杆",
			LoadLabel:            "外部阻力方向",
			MuscleLabel:          strings.Join(prime, " · "),
			LeverClass:           "三类杠杆（速度杠杆）",
			StartAngleDeg:        -65,
			PeakAngleDeg:         35,
			LoadDirDeg:           -90,
			OriginX:              -0.28,
			OriginY:              0.62,
			InsertionFraction:    0.28,
			ResistanceTorqueNote: "外部负荷对" + joint + "产生反向转动外力矩。",
			MuscleActionNote:     strings.Join(prime, "、") + "跨越目标关节，收缩时拉近起止点，沿「" + direction + "」方向产生对抗转矩。",
			PeakArmNote:          "当活动骨段与外力方向接近垂直（90°）时，阻力臂达到最大，目标肌刺激最强。",
			FormulaNote:          "τ_肌 = F_m · r_m · sinφ ≥ τ_阻 = F_R · d_R。",
		},
		Steps: []llm.AnalyzedStepRaw{
			{Title: "起姿", Body: "稳定核心与支点关节，使目标肌处于自然预拉长位。"},
			{Title: "发力", Body: "沿「" + direction + "」方向主动发力，体会" + prime[0] + "缩短收缩。"},
			{Title: "还原", Body: "放慢离心还原速度，保持目标肌持续张力不卸力。"},
		},
		Cues:       cues,
		Citations:  cits,
		WebSources: []llm.WebSource{},
	}
}
