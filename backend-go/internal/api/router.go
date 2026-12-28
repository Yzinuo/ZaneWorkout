package api

import (
	"crypto/subtle"
	"encoding/json"
	"errors"
	"net/http"
	"strconv"
	"strings"
	"sync"

	"github.com/gin-gonic/gin"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"zaneworkout-backend/internal/assets"
	"zaneworkout-backend/internal/config"
	"zaneworkout-backend/internal/llm"
	"zaneworkout-backend/internal/rag"
	"zaneworkout-backend/internal/safety"
	"zaneworkout-backend/internal/workout"
)

type Server struct {
	cfg       *config.Config
	pool      *pgxpool.Pool
	catalog   *assets.Catalog
	retriever *rag.Retriever
	llmClient *llm.Client
	workouts  *workout.Store
}

func NewServer(cfg *config.Config, pool *pgxpool.Pool, catalog *assets.Catalog, retriever *rag.Retriever, llmClient *llm.Client, workouts *workout.Store) *Server {
	return &Server{
		cfg:       cfg,
		pool:      pool,
		catalog:   catalog,
		retriever: retriever,
		llmClient: llmClient,
		workouts:  workouts,
	}
}

func (s *Server) Router() *gin.Engine {
	if s.cfg.GinMode != "" {
		gin.SetMode(s.cfg.GinMode)
	}
	r := gin.New()
	r.Use(gin.Recovery())
	r.Use(maxBodySize(2 << 20))
	r.Use(s.authMiddleware())

	r.GET("/health", s.handleHealth)
	r.GET("/v1/knowledge/search", s.handleSearch)
	r.POST("/v1/diagnose", s.handleDiagnose)
	r.POST("/v1/followup", s.handleFollowup)
	r.POST("/v1/rag/ask", s.handleRAGAsk)
	r.POST("/v1/plans/generate", s.handleGeneratePlan)
	r.POST("/v1/exercises/analyze", s.handleAnalyzeExercise)
	r.POST("/v1/llm/verify", s.handleVerifyKey)

	r.GET("/v1/workout/sessions", s.handleListSessions)
	r.GET("/v1/workout/sessions/:date", s.handleGetSession)
	r.PUT("/v1/workout/sessions/:date", s.handlePutSession)
	r.DELETE("/v1/workout/sessions/:date", s.handleDeleteSession)
	r.GET("/v1/workout/notes", s.handleListNotes)
	r.PUT("/v1/workout/notes/:fig", s.handlePutNote)
	r.POST("/v1/workout/sync", s.handleSync)
	r.GET("/v1/workout/summary", s.handleSummary)

	return r
}

func maxBodySize(limit int64) gin.HandlerFunc {
	return func(c *gin.Context) {
		if c.Request.Body != nil {
			c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, limit)
		}
		c.Next()
	}
}

func (s *Server) authMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		expected := s.cfg.ServiceToken
		if expected != "" {
			got := c.GetHeader("X-Service-Token")
			if len(got) != len(expected) || subtle.ConstantTimeCompare([]byte(got), []byte(expected)) != 1 {
				c.AbortWithStatusJSON(http.StatusUnauthorized, gin.H{"error": "需要服务令牌"})
				return
			}
			c.Next()
			return
		}
		ip := c.ClientIP()
		if ip != "127.0.0.1" && ip != "::1" {
			c.AbortWithStatusJSON(http.StatusForbidden, gin.H{"error": "公网或局域网访问需要配置 SERVICE_TOKEN"})
			return
		}
		c.Next()
	}
}

type bookStat struct {
	Source string `json:"source"`
	Pages  int    `json:"pages"`
	Chunks int    `json:"chunks"`
}

func (s *Server) handleHealth(c *gin.Context) {
	ctx := c.Request.Context()
	stats := make([]bookStat, 0)
	totalChunks := 0
	if s.pool != nil {
		rows, err := s.pool.Query(ctx, `SELECT source, pages, chunks FROM books ORDER BY source`)
		if err == nil {
			for rows.Next() {
				var st bookStat
				if rows.Scan(&st.Source, &st.Pages, &st.Chunks) == nil {
					totalChunks += st.Chunks
					stats = append(stats, st)
				}
			}
			rows.Close()
		}
	}
	workoutCount := 0
	if s.workouts != nil {
		if n, err := s.workouts.CountSessions(ctx); err == nil {
			workoutCount = n
		}
	}
	c.JSON(http.StatusOK, gin.H{
		"books":            len(stats),
		"chunks":           totalChunks,
		"sources":          stats,
		"model_configured": s.cfg.ModelConfigured(),
		"provider":         s.cfg.LLMProvider,
		"model":            s.cfg.LLMModel,
		"db":               "postgresql",
		"workout_sessions": workoutCount,
	})
}

func (s *Server) handleSearch(c *gin.Context) {
	q := strings.TrimSpace(c.Query("q"))
	if q == "" || len([]rune(q)) > 250 {
		c.JSON(http.StatusBadRequest, gin.H{"error": "查询词不能为空且不超过 250 字"})
		return
	}
	limit := 6
	if raw := c.Query("limit"); raw != "" {
		if n, err := strconv.Atoi(raw); err == nil && n > 0 && n <= 20 {
			limit = n
		}
	}
	source := strings.TrimSpace(c.Query("source"))
	hits, err := s.retriever.Search(c.Request.Context(), q, nil, source, limit)
	if err != nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "检索失败"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"results": hits})
}

// --- Backward-compatible /v1/diagnose & /v1/followup (exact Python & Android Service.kt contract) ---

type MarkedPart struct {
	ID   any    `json:"id"`
	Role string `json:"role"`
}

type Muscle struct {
	ID       int    `json:"id"`
	NameZh   string `json:"name_zh"`
	NodeHint string `json:"node_hint"`
}

type Citation struct {
	Source  string `json:"source"`
	Section string `json:"section"`
	Excerpt string `json:"excerpt"`
	Locator string `json:"locator"`
}

type Prescription struct {
	SafetyAlert         *string         `json:"safety_alert"`
	QuickCues           []string        `json:"quick_cues"`
	CompensatingMuscles []Muscle        `json:"compensating_muscles"`
	TargetMuscles       []Muscle        `json:"target_muscles"`
	BiomechanicsReason  string          `json:"biomechanics_reason"`
	Citations           []Citation      `json:"citations"`
	FollowupQuestions   []string        `json:"followup_questions"`
	WebSources          []llm.WebSource `json:"web_sources"`
	WebSearchUsed       bool            `json:"web_search_used"`
}

type DiagnoseRequest struct {
	ExerciseName         string       `json:"exercise_name" binding:"required"`
	Sex                  string       `json:"sex"`
	SelectedAnatomyNodes []any        `json:"selected_anatomy_nodes"`
	MarkedParts          []MarkedPart `json:"marked_parts"`
	SymptomTags          []string     `json:"symptom_tags"`
	UserNote             string       `json:"user_note"`
	TrainingContext      string       `json:"training_context"`
	EnableWebSearch      *bool        `json:"enable_web_search"`
}

type FollowupRequest struct {
	ExerciseName         string       `json:"exercise_name" binding:"required"`
	Sex                  string       `json:"sex"`
	SelectedAnatomyNodes []any        `json:"selected_anatomy_nodes"`
	MarkedParts          []MarkedPart `json:"marked_parts"`
	SymptomTags          []string     `json:"symptom_tags"`
	UserNote             string       `json:"user_note"`
	TrainingContext      string       `json:"training_context"`
	EnableWebSearch      *bool        `json:"enable_web_search"`
	Previous             Prescription `json:"previous" binding:"required"`
	Feedback             string       `json:"feedback" binding:"required"`
}

func stopPrescription(reason string, targets, comps []Muscle, cits []Citation, webs []llm.WebSource) Prescription {
	msg := safety.StopMessage
	if targets == nil {
		targets = []Muscle{}
	}
	if comps == nil {
		comps = []Muscle{}
	}
	if cits == nil {
		cits = []Citation{}
	}
	if webs == nil {
		webs = []llm.WebSource{}
	}
	return Prescription{
		SafetyAlert:         &msg,
		QuickCues:           []string{},
		CompensatingMuscles: comps,
		TargetMuscles:       targets,
		BiomechanicsReason:  reason,
		Citations:           cits,
		FollowupQuestions:   []string{},
		WebSources:          webs,
		WebSearchUsed:       len(webs) > 0,
	}
}

func buildOfflineSafetyReason(exerciseZh string, markedNames []string) string {
	if len(markedNames) > 0 {
		return "在「" + exerciseZh + "」中，你标记的 " + strings.Join(markedNames, "、") +
			" 及周边肌腱、关节囊或滑囊在当前负荷与角度下可能受到过度牵拉或压迫。出现锐痛、刺痛、麻木、放射痛或弹响伴痛属于急性保护信号，请立即暂停负重与诱发动作；前往运动医学科或物理治疗师评估时，建议说明具体引发不适的动作阶段、关节角度及是否伴随放射或麻木感。"
	}
	return "你在「" + exerciseZh + "」中反馈了急性疼痛、麻木或关节异常保护信号，可能涉及局部肌腱、关节囊、软骨或神经通路刺激。请立即暂停所有诱发不适的动作，不要带痛继续或勉强完成组数；就医评估时请记录疼痛出现的确切位置、动作角度以及是否在休息后缓解。"
}

func (s *Server) handleDiagnose(c *gin.Context) {
	var req DiagnoseRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "请求参数无效"})
		return
	}
	wantWeb := true
	if req.EnableWebSearch != nil {
		wantWeb = *req.EnableWebSearch
	}
	s.solveCoach(c, req.ExerciseName, req.Sex, req.SelectedAnatomyNodes, req.MarkedParts, req.SymptomTags, req.UserNote, req.TrainingContext, wantWeb, false, nil, "")
}

func (s *Server) handleFollowup(c *gin.Context) {
	var req FollowupRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "请求参数无效"})
		return
	}
	wantWeb := true
	if req.EnableWebSearch != nil {
		wantWeb = *req.EnableWebSearch
	}
	s.solveCoach(c, req.ExerciseName, req.Sex, req.SelectedAnatomyNodes, req.MarkedParts, req.SymptomTags, req.UserNote, req.TrainingContext, wantWeb, true, &req.Previous, req.Feedback)
}

func (s *Server) resolveMarkedParts(sex string, nodeVals []any, marked []MarkedPart) ([]int, []map[string]any, []string, error) {
	if s.catalog == nil {
		return nil, nil, nil, nil
	}
	nodes := s.catalog.Nodes[sex]
	type entry struct {
		raw  any
		role string
	}
	entries := make([]entry, 0, len(marked)+len(nodeVals))
	seenRaw := make(map[string]struct{}, len(marked))
	for _, p := range marked {
		role := "compensating"
		if p.Role == "discomfort" {
			role = "discomfort"
		}
		entries = append(entries, entry{raw: p.ID, role: role})
		b, _ := json.Marshal(p.ID)
		seenRaw[string(b)] = struct{}{}
	}
	for _, v := range nodeVals {
		b, _ := json.Marshal(v)
		if _, dup := seenRaw[string(b)]; !dup {
			entries = append(entries, entry{raw: v, role: "compensating"})
		}
	}
	allIDs := make([]int, 0, len(entries))
	seenID := make(map[int]struct{})
	details := make([]map[string]any, 0, len(entries))
	nameSeen := make(map[string]struct{})
	markedNames := make([]string, 0, len(entries))
	for _, item := range entries {
		ids, err := s.catalog.ResolveNodeIDs(sex, []any{item.raw})
		if err != nil {
			return nil, nil, nil, err
		}
		for _, id := range ids {
			if _, dup := seenID[id]; !dup {
				seenID[id] = struct{}{}
				allIDs = append(allIDs, id)
			}
		}
		if len(ids) > 0 {
			first := nodes[strconv.Itoa(ids[0])]
			att := s.catalog.Attachments[first.Zh]
			roleZh := "发力/代偿"
			if item.role == "discomfort" {
				roleZh = "紧绷/不适"
			}
			details = append(details, map[string]any{
				"id":        ids[0],
				"name_zh":   first.Zh,
				"name_en":   first.En,
				"role":      item.role,
				"role_zh":   roleZh,
				"origin":    att.Origin,
				"insertion": att.Insertion,
				"action":    att.Action,
			})
			if _, dup := nameSeen[first.Zh]; !dup {
				nameSeen[first.Zh] = struct{}{}
				markedNames = append(markedNames, first.Zh)
			}
		}
	}
	return allIDs, details, markedNames, nil
}

func (s *Server) solveCoach(c *gin.Context, exerciseName, sex string, nodeVals []any, marked []MarkedPart, symptomTags []string, userNote, trainingCtx string, enableWeb, isFollow bool, prev *Prescription, feedback string) {
	if sex == "" {
		sex = "Male"
	}
	if sex != "Male" && sex != "Female" {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "sex 参数仅支持 Male 或 Female"})
		return
	}
	fields := []string{exerciseName, trainingCtx, userNote}
	fields = append(fields, symptomTags...)
	for _, v := range nodeVals {
		b, _ := json.Marshal(v)
		fields = append(fields, string(b))
	}
	for _, p := range marked {
		b, _ := json.Marshal(p.ID)
		fields = append(fields, string(b))
	}
	if isFollow && prev != nil {
		fields = append(fields, feedback, prev.BiomechanicsReason)
		fields = append(fields, prev.QuickCues...)
	}
	key := c.GetHeader("X-API-Key")
	model := c.GetHeader("X-Model")

	if safety.AnyUnsafe(fields...) || (isFollow && prev != nil && prev.SafetyAlert != nil && *prev.SafetyAlert != "") {
		c.Header("X-Coach-Mode", "safety")
		var targets, comps []Muscle
		var markedDetails []map[string]any
		var markedNames []string
		var ex *assets.Exercise
		if s.catalog != nil {
			if found, ok := s.catalog.FindExercise(exerciseName); ok {
				ex = found
				nodes := s.catalog.Nodes[sex]
				for _, id := range found.Roles[sex].Prime {
					info := nodes[strconv.Itoa(id)]
					targets = append(targets, Muscle{ID: id, NameZh: info.Zh, NodeHint: info.En})
				}
				if ids, dets, names, err := s.resolveMarkedParts(sex, nodeVals, marked); err == nil {
					markedDetails = dets
					markedNames = names
					for _, id := range ids {
						info := nodes[strconv.Itoa(id)]
						comps = append(comps, Muscle{ID: id, NameZh: info.Zh, NodeHint: info.En})
					}
				}
			}
		}
		exLabel := exerciseName
		if ex != nil {
			exLabel = ex.Zh
		}
		reason := buildOfflineSafetyReason(exLabel, markedNames)
		var cits []Citation
		var webs []llm.WebSource
		if ex != nil && s.llmClient != nil && s.llmClient.Configured(key, model) {
			var hits []rag.Chunk
			var webPool []llm.WebSource
			var wg sync.WaitGroup
			if s.retriever != nil {
				wg.Add(1)
				go func() {
					defer wg.Done()
					q := strings.Join(append([]string{ex.Zh, ex.En, userNote}, markedNames...), " ")
					if r, err := s.retriever.Search(c.Request.Context(), q, []string{ex.Joint}, "", 6); err == nil {
						hits = r
					}
				}()
			}
			if enableWeb {
				wg.Add(1)
				go func() {
					defer wg.Done()
					wq := strings.Join(append([]string{ex.Zh, ex.En}, markedNames...), " ") + " anatomy pain mechanism clinical"
					webPool = s.llmClient.SearchDeepSeekWeb(c.Request.Context(), wq, key, 3)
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
			ai, _ := s.llmClient.AnalyzeCoach(c.Request.Context(), map[string]any{
				"exercise":     ex.Zh,
				"exercise_en":  ex.En,
				"marked_parts": markedDetails,
				"symptoms":     symptomTags,
				"user_note":    userNote,
				"feedback":     feedback,
			}, bookPool, webPool, key, model, true)
			if ai != nil && strings.TrimSpace(ai.BiomechanicsReason) != "" {
				reason = strings.TrimSpace(ai.BiomechanicsReason)
				seenB := map[int]struct{}{}
				for _, idx := range ai.CitedBookIndices {
					if idx >= 0 && idx < len(bookPool) {
						if _, dup := seenB[idx]; !dup {
							seenB[idx] = struct{}{}
							b := bookPool[idx]
							cits = append(cits, Citation{Source: b.Source, Section: b.Section, Locator: b.Locator, Excerpt: b.Excerpt})
						}
					}
				}
				seenW := map[int]struct{}{}
				for _, idx := range ai.CitedWebIndices {
					if idx >= 0 && idx < len(webPool) {
						if _, dup := seenW[idx]; !dup {
							seenW[idx] = struct{}{}
							webs = append(webs, webPool[idx])
						}
					}
				}
			}
		}
		resp := stopPrescription(reason, targets, comps, cits, webs)
		s.logCoach(c, "diagnose", exerciseName, userNote+" "+feedback, "safety", true, resp)
		c.JSON(http.StatusOK, resp)
		return
	}

	e, ok := s.catalog.FindExercise(exerciseName)
	if !ok {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "当前动作没有已核对的资料"})
		return
	}
	plan, ok := s.catalog.BookCues[e.Fig]
	if !ok || plan.Name != e.Zh || !sameStrings(e.Cues, plan.Cues) {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "教材版本不一致"})
		return
	}
	nodes := s.catalog.Nodes[sex]
	roles := e.Roles[sex]
	ids, markedDetails, markedNames, err := s.resolveMarkedParts(sex, nodeVals, marked)
	if err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": err.Error()})
		return
	}

	tagsStr := strings.Join(append(append([]string{}, symptomTags...), userNote, feedback), " ")
	nameEnList := make([]string, 0, len(ids))
	for _, id := range ids {
		if info, ok := nodes[strconv.Itoa(id)]; ok {
			nameEnList = append(nameEnList, info.En)
		}
	}
	errPrefix := strings.Split(e.Error, "，")[0]
	shrugHit := false
	for _, kw := range []string{"耸肩", "上斜方肌", "斜方肌降部", "upper trapezius"} {
		if strings.Contains(tagsStr, kw) {
			shrugHit = true
			break
		}
	}
	compare := len(ids) > 0 || (errPrefix != "" && strings.Contains(tagsStr, errPrefix)) || (shrugHit && plan.Contrast == "肩胛骨上提")
	namesStr := strings.Join(markedNames, " ")
	namesEnStr := strings.Join(nameEnList, " ")

	actions := append([]string{}, plan.Actions...)
	if compare || isFollow {
		actions = append(actions, plan.Contrast)
	}
	query := strings.Join(append([]string{e.Zh, e.En, namesStr, namesEnStr, tagsStr}, actions...), " ")
	webNote := userNote
	if len([]rune(webNote)) > 80 {
		webNote = string([]rune(webNote)[:80])
	}
	webQuery := strings.TrimSpace(strings.Join([]string{e.Zh, e.En, namesStr, namesEnStr, webNote, "代偿 解剖 生物力学 biomechanics anatomy compensation"}, " "))

	var hits []rag.Chunk
	var searchErr error
	var webPool []llm.WebSource
	wantWeb := enableWeb && s.llmClient != nil && s.llmClient.Configured(key, model)

	var wg sync.WaitGroup
	wg.Add(1)
	go func() {
		defer wg.Done()
		hits, searchErr = s.retriever.Search(c.Request.Context(), query, actions, "", 8)
	}()
	if wantWeb {
		wg.Add(1)
		go func() {
			defer wg.Done()
			webPool = s.llmClient.SearchDeepSeekWeb(c.Request.Context(), webQuery, key, 4)
		}()
	}
	wg.Wait()
	if searchErr != nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "检索服务暂不可用"})
		return
	}

	actionSet := make(map[string]struct{}, len(actions))
	for _, a := range actions {
		actionSet[a] = struct{}{}
	}
	refs := make([]Citation, 0, len(plan.Evidence))
	for _, row := range plan.Evidence {
		if _, wanted := actionSet[row.Key]; !wanted {
			continue
		}
		var matched *rag.Chunk
		for i := range hits {
			h := &hits[i]
			if h.Source == assets.JointSource && h.Section == row.Key && h.Kind == "table" && h.Body == row.Excerpt && h.Locator == "印刷页 "+row.Page {
				matched = h
				break
			}
		}
		if matched == nil {
			c.JSON(http.StatusServiceUnavailable, gin.H{"error": "缺少已核对的教材原文，暂停生成"})
			return
		}
		refs = append(refs, Citation{
			Source:  assets.JointSource,
			Section: matched.Section,
			Locator: matched.Locator,
			Excerpt: matched.Body,
		})
	}
	if len(refs) == 0 {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "没有可核验资料"})
		return
	}

	// Build grounded multi-book pool (verified joint table rows + top textbook prose chunks).
	bookPool := make([]llm.CoachBookSource, 0, 8)
	seenBook := make(map[string]struct{})
	addBook := func(src, sec, loc, body string) {
		exText := strings.TrimSpace(body)
		if len([]rune(exText)) > 360 {
			exText = string([]rune(exText)[:360])
		}
		prefix := exText
		if len([]rune(prefix)) > 40 {
			prefix = string([]rune(prefix)[:40])
		}
		sig := src + "|" + loc + "|" + prefix
		if _, dup := seenBook[sig]; dup || len(bookPool) >= 8 {
			return
		}
		seenBook[sig] = struct{}{}
		bookPool = append(bookPool, llm.CoachBookSource{
			Index:   len(bookPool),
			Source:  src,
			Section: sec,
			Locator: loc,
			Excerpt: exText,
		})
	}
	for _, r := range refs {
		addBook(r.Source, r.Section, r.Locator, r.Excerpt)
	}
	for _, h := range hits {
		addBook(h.Source, h.Section, h.Locator, h.Body)
	}

	buildMuscles := func(mids []int) []Muscle {
		out := make([]Muscle, 0, len(mids))
		for _, id := range mids {
			info := nodes[strconv.Itoa(id)]
			out = append(out, Muscle{ID: id, NameZh: info.Zh, NodeHint: info.En})
		}
		return out
	}
	targets := buildMuscles(roles.Prime)
	comps := []Muscle{}
	if len(ids) > 0 {
		comps = buildMuscles(ids)
	} else if compare {
		comps = buildMuscles(roles.Compensation)
	}

	targetNames := make([]string, 0, len(targets))
	for _, m := range targets {
		targetNames = append(targetNames, m.NameZh)
	}
	prevCues := []string{}
	prevReason := ""
	if isFollow && prev != nil {
		prevCues = prev.QuickCues
		prevReason = prev.BiomechanicsReason
	}
	payload := map[string]any{
		"exercise":         e.Zh,
		"exercise_en":      e.En,
		"target_muscles":   targetNames,
		"marked_parts":     markedDetails,
		"symptom_tags":     symptomTags,
		"user_note":        userNote,
		"training_context": trainingCtx,
		"previous_cues":    prevCues,
		"previous_reason":  prevReason,
		"feedback":         feedback,
	}

	ai, mode := s.llmClient.AnalyzeCoach(c.Request.Context(), payload, bookPool, webPool, key, model, false)
	c.Header("X-Coach-Mode", mode)
	kind := "diagnose"
	if isFollow {
		kind = "followup"
	}

	if ai != nil && ai.SafetyAlert != nil && strings.TrimSpace(*ai.SafetyAlert) != "" {
		c.Header("X-Coach-Mode", "safety")
		chosenBooks := pickBookCitations(bookPool, ai.CitedBookIndices, refs)
		chosenWeb := pickWebSources(webPool, ai.CitedWebIndices, false)
		reason := strings.TrimSpace(ai.BiomechanicsReason)
		if reason == "" {
			reason = buildOfflineSafetyReason(e.Zh, markedNames)
		}
		resp := stopPrescription(reason, targets, comps, chosenBooks, chosenWeb)
		s.logCoach(c, kind, e.Zh, tagsStr, "safety", true, resp)
		c.JSON(http.StatusOK, resp)
		return
	}

	if ai != nil && mode == "model" {
		chosenBooks := pickBookCitations(bookPool, ai.CitedBookIndices, refs)
		chosenWeb := pickWebSources(webPool, ai.CitedWebIndices, true)
		fups := ai.FollowupQuestions
		if len(fups) == 0 {
			fups = []string{"按这几处调整试一组后，目标肌发力感有提升吗？"}
		}
		resp := Prescription{
			SafetyAlert:         nil,
			QuickCues:           ai.QuickCues,
			CompensatingMuscles: comps,
			TargetMuscles:       targets,
			BiomechanicsReason:  strings.TrimSpace(ai.BiomechanicsReason),
			Citations:           chosenBooks,
			FollowupQuestions:   fups,
			WebSources:          chosenWeb,
			WebSearchUsed:       len(chosenWeb) > 0,
		}
		s.logCoach(c, kind, e.Zh, tagsStr, mode, false, resp)
		c.JSON(http.StatusOK, resp)
		return
	}

	// Deterministic local / fallback textbook path
	options := plan.Cues
	old := make([]string, 0)
	if isFollow && prev != nil {
		optSet := map[string]struct{}{options[0]: {}, options[1]: {}, options[2]: {}}
		for _, q := range prev.QuickCues {
			if _, ok := optSet[q]; ok {
				old = append(old, q)
			}
		}
	}
	order := []int{0, 2}
	if compare {
		order = []int{0, 1}
	} else if strings.Contains(tagsStr, "手臂") && e.Zh == "高位下拉" {
		order = []int{2, 0}
	}
	if isFollow {
		order = pickAlternativeOrder(options, old)
	}

	reason := "按附录核对的目标关节活动为" + strings.Join(plan.Actions, "、") + "。"
	if namesStr != "" {
		reason += " 你在 3D 模型上标记了 " + namesStr + "，建议先按下方口令调整握距、发力启动顺序与负荷后再对比发力感。"
	} else if compare && len(comps) > 0 {
		reason += " 另对照 " + plan.Contrast + " 涉及的 " + comps[0].NameZh + "。"
	}

	question := "能描述一下哪一段最难控制吗？"
	if compare || isFollow {
		q := strings.TrimPrefix(strings.TrimPrefix(strings.TrimPrefix(options[1], "观察"), "留意"), "看")
		question = "刚才的动作中，" + q + "？"
	}

	resp := Prescription{
		SafetyAlert:         nil,
		QuickCues:           pickStrings(options, order),
		CompensatingMuscles: comps,
		TargetMuscles:       targets,
		BiomechanicsReason:  reason,
		Citations:           refs,
		FollowupQuestions:   []string{question},
		WebSources:          []llm.WebSource{},
		WebSearchUsed:       false,
	}
	s.logCoach(c, kind, e.Zh, tagsStr, mode, false, resp)
	c.JSON(http.StatusOK, resp)
}

func pickBookCitations(pool []llm.CoachBookSource, indices []int, fallback []Citation) []Citation {
	seen := make(map[int]struct{}, len(indices))
	out := make([]Citation, 0, len(indices))
	for _, idx := range indices {
		if idx < 0 || idx >= len(pool) {
			continue
		}
		if _, dup := seen[idx]; dup {
			continue
		}
		seen[idx] = struct{}{}
		b := pool[idx]
		out = append(out, Citation{Source: b.Source, Section: b.Section, Locator: b.Locator, Excerpt: b.Excerpt})
	}
	if len(out) == 0 {
		return fallback
	}
	return out
}

func pickWebSources(pool []llm.WebSource, indices []int, fallbackTop bool) []llm.WebSource {
	seen := make(map[int]struct{}, len(indices))
	out := make([]llm.WebSource, 0, len(indices))
	for _, idx := range indices {
		if idx < 0 || idx >= len(pool) {
			continue
		}
		if _, dup := seen[idx]; dup {
			continue
		}
		seen[idx] = struct{}{}
		out = append(out, pool[idx])
	}
	if len(out) == 0 && fallbackTop && len(pool) > 0 {
		n := len(pool)
		if n > 2 {
			n = 2
		}
		return append([]llm.WebSource{}, pool[:n]...)
	}
	return out
}

// --- Full-book grounded RAG Q&A (/v1/rag/ask) ---

type RAGAskRequest struct {
	Question       string `json:"question" binding:"required"`
	ExerciseName   string `json:"exercise_name"`
	Source         string `json:"source"`
	IncludeHistory bool   `json:"include_history"`
	LocalDigest    string `json:"local_digest"`
	Limit          int    `json:"limit"`
}

type RAGAskResponse struct {
	SafetyAlert       *string                `json:"safety_alert"`
	Mode              string                 `json:"mode"`
	Answer            string                 `json:"answer"`
	KeyPoints         []string               `json:"key_points"`
	Citations         []llm.GroundedCitation `json:"citations"`
	FollowupQuestions []string               `json:"followup_questions"`
	WorkoutDigest     string                 `json:"workout_digest,omitempty"`
}

func (s *Server) handleVerifyKey(c *gin.Context) {
	overrideKey := strings.TrimSpace(c.GetHeader("X-API-Key"))
	if !s.llmClient.Configured(overrideKey, "") {
		c.JSON(http.StatusOK, gin.H{
			"configured":  false,
			"valid":       false,
			"http_status": 0,
			"provider":    s.cfg.LLMProvider,
			"model":       s.cfg.LLMModel,
		})
		return
	}
	valid, status, err := s.llmClient.VerifyKey(c.Request.Context(), overrideKey)
	if err != nil {
		c.JSON(http.StatusOK, gin.H{
			"configured":  true,
			"valid":       false,
			"http_status": status,
			"provider":    s.cfg.LLMProvider,
			"model":       s.cfg.LLMModel,
		})
		return
	}
	c.JSON(http.StatusOK, gin.H{
		"configured":  true,
		"valid":       valid,
		"http_status": status,
		"provider":    s.cfg.LLMProvider,
		"model":       s.cfg.LLMModel,
	})
}

func (s *Server) handleRAGAsk(c *gin.Context) {
	var req RAGAskRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "请输入问题"})
		return
	}
	q := strings.TrimSpace(req.Question)
	if q == "" || len([]rune(q)) > 600 {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "问题长度需在 1–600 字之间"})
		return
	}
	if safety.AnyUnsafe(q, req.ExerciseName) {
		msg := safety.StopMessage
		resp := RAGAskResponse{
			SafetyAlert:       &msg,
			Mode:              "safety",
			Answer:            "",
			KeyPoints:         []string{},
			Citations:         []llm.GroundedCitation{},
			FollowupQuestions: []string{},
		}
		c.Header("X-Coach-Mode", "safety")
		s.logCoach(c, "rag_ask", req.ExerciseName, q, "safety", true, resp)
		c.JSON(http.StatusOK, resp)
		return
	}

	ctx := c.Request.Context()
	digest := ""
	if req.IncludeHistory && s.workouts != nil {
		if sum, err := s.workouts.Summary(ctx, 28, func(fig string) string {
			if e, ok := s.catalog.FindExercise(fig); ok {
				return e.Zh
			}
			return ""
		}); err == nil {
			digest = sum.Digest
		}
	}
	if req.IncludeHistory && (strings.TrimSpace(digest) == "" || strings.Contains(digest, "暂无")) && strings.TrimSpace(req.LocalDigest) != "" {
		digest = strings.TrimSpace(req.LocalDigest)
	}

	key := c.GetHeader("X-API-Key")
	model := c.GetHeader("X-Model")
	expandedQ := s.llmClient.ExpandQuery(ctx, q, req.ExerciseName, key, model)
	limit := req.Limit
	if limit <= 0 || limit > 12 {
		limit = 8
	}
	chunks, err := s.retriever.Search(ctx, expandedQ, nil, req.Source, limit)
	if err != nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "教材检索失败"})
		return
	}

	out, citations, mode := s.llmClient.AnswerRAG(ctx, q, req.ExerciseName, digest, chunks, key, model)
	c.Header("X-Coach-Mode", mode)
	if out != nil {
		if out.SafetyAlert != nil && strings.TrimSpace(*out.SafetyAlert) != "" {
			resp := RAGAskResponse{
				SafetyAlert:       out.SafetyAlert,
				Mode:              mode,
				Answer:            "",
				KeyPoints:         []string{},
				Citations:         []llm.GroundedCitation{},
				FollowupQuestions: []string{},
				WorkoutDigest:     digest,
			}
			s.logCoach(c, "rag_ask", req.ExerciseName, q, mode, true, resp)
			c.JSON(http.StatusOK, resp)
			return
		}
		resp := RAGAskResponse{
			SafetyAlert:       nil,
			Mode:              mode,
			Answer:            out.Answer,
			KeyPoints:         orEmpty(out.KeyPoints),
			Citations:         citations,
			FollowupQuestions: orEmpty(out.FollowupQuestions),
			WorkoutDigest:     digest,
		}
		s.logCoach(c, "rag_ask", req.ExerciseName, q, mode, false, resp)
		c.JSON(http.StatusOK, resp)
		return
	}

	// Graceful local/fallback mode: return verbatim top matched book excerpts.
	localCitations := make([]llm.GroundedCitation, 0, len(chunks))
	for _, ch := range chunks {
		excerpt := strings.TrimSpace(ch.Body)
		if len([]rune(excerpt)) > 360 {
			excerpt = string([]rune(excerpt)[:360]) + "…"
		}
		localCitations = append(localCitations, llm.GroundedCitation{
			ChunkID: ch.ID,
			Source:  ch.Source,
			Section: ch.Section,
			Locator: ch.Locator,
			Excerpt: excerpt,
		})
	}
	answer := "已从教材库检索到以下最相关原文片段。可在「我的 → 设置 → AI 与云端服务」填入 DeepSeek API Key 开启完整智能综合解答。"
	if mode == "fallback" {
		answer = "DeepSeek 模型暂时不可用，已自动回退为本地教材检索结果。"
	}
	resp := RAGAskResponse{
		SafetyAlert:       nil,
		Mode:              mode,
		Answer:            answer,
		KeyPoints:         []string{"已按中英文概念与全文索引命中 " + strconv.Itoa(len(localCitations)) + " 段教材内容"},
		Citations:         localCitations,
		FollowupQuestions: []string{},
		WorkoutDigest:     digest,
	}
	s.logCoach(c, "rag_ask", req.ExerciseName, q, mode, false, resp)
	c.JSON(http.StatusOK, resp)
}

// --- Workout CRUD & Sync ---

func (s *Server) handleListSessions(c *gin.Context) {
	list, err := s.workouts.ListSessions(c.Request.Context(), c.Query("from"), c.Query("to"), false)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "读取训练记录失败"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"sessions": list})
}

func (s *Server) handleGetSession(c *gin.Context) {
	sess, err := s.workouts.GetSession(c.Request.Context(), c.Param("date"))
	if errors.Is(err, pgx.ErrNoRows) {
		c.JSON(http.StatusNotFound, gin.H{"error": "该日期无训练记录"})
		return
	}
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "读取失败"})
		return
	}
	c.JSON(http.StatusOK, sess)
}

func (s *Server) handlePutSession(c *gin.Context) {
	var sess workout.Session
	if err := c.ShouldBindJSON(&sess); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "训练记录格式无效"})
		return
	}
	sess.Date = c.Param("date")
	saved, err := s.workouts.UpsertSession(c.Request.Context(), sess)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "保存训练记录失败"})
		return
	}
	c.JSON(http.StatusOK, saved)
}

func (s *Server) handleDeleteSession(c *gin.Context) {
	if err := s.workouts.DeleteSession(c.Request.Context(), c.Param("date")); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "删除失败"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"deleted": true, "date": c.Param("date")})
}

func (s *Server) handleListNotes(c *gin.Context) {
	notes, err := s.workouts.ListNotes(c.Request.Context())
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "读取笔记失败"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"notes": notes})
}

func (s *Server) handlePutNote(c *gin.Context) {
	var body struct {
		Cue string `json:"cue"`
	}
	if err := c.ShouldBindJSON(&body); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "参数无效"})
		return
	}
	if err := s.workouts.UpsertNote(c.Request.Context(), c.Param("fig"), body.Cue, workout.Note{}.UpdatedAt); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "保存笔记失败"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"saved": true})
}

func (s *Server) handleSync(c *gin.Context) {
	var req workout.SyncRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "同步数据格式无效"})
		return
	}
	res, err := s.workouts.Sync(c.Request.Context(), req)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "同步失败"})
		return
	}
	c.JSON(http.StatusOK, res)
}

func (s *Server) handleSummary(c *gin.Context) {
	days := 28
	if raw := c.Query("days"); raw != "" {
		if n, err := strconv.Atoi(raw); err == nil {
			days = n
		}
	}
	sum, err := s.workouts.Summary(c.Request.Context(), days, func(fig string) string {
		if e, ok := s.catalog.FindExercise(fig); ok {
			return e.Zh
		}
		return ""
	})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "统计失败"})
		return
	}
	c.JSON(http.StatusOK, sum)
}

func (s *Server) logCoach(c *gin.Context, kind, exercise, question, mode string, triggered bool, resp any) {
	if s.pool == nil {
		return
	}
	raw, err := json.Marshal(resp)
	if err != nil {
		return
	}
	_, _ = s.pool.Exec(c.Request.Context(),
		`INSERT INTO coach_logs (kind, exercise_name, question, mode, safety_triggered, response_json)
		 VALUES ($1, $2, $3, $4, $5, $6)`,
		kind, exercise, question, mode, triggered, raw)
}

func sameStrings(a, b []string) bool {
	if len(a) != len(b) {
		return false
	}
	for i := range a {
		if a[i] != b[i] {
			return false
		}
	}
	return true
}

func containsString(list []string, target string) bool {
	for _, s := range list {
		if s == target {
			return true
		}
	}
	return false
}

func containsInt(list []int, target int) bool {
	for _, v := range list {
		if v == target {
			return true
		}
	}
	return false
}

func pickStrings(options []string, order []int) []string {
	out := make([]string, 0, len(order))
	for _, idx := range order {
		if idx >= 0 && idx < len(options) {
			out = append(out, options[idx])
		}
	}
	return out
}

func pickAlternativeOrder(options, old []string) []int {
	oldSet := make(map[string]struct{}, len(old))
	for _, s := range old {
		oldSet[s] = struct{}{}
	}
	fresh := make([]int, 0, 2)
	stale := make([]int, 0, 2)
	for i := 0; i < len(options) && i < 3; i++ {
		if _, ok := oldSet[options[i]]; ok {
			stale = append(stale, i)
		} else {
			fresh = append(fresh, i)
		}
	}
	merged := append(fresh, stale...)
	if len(merged) > 2 {
		merged = merged[:2]
	}
	return merged
}

func sameSet(a, b []string) bool {
	if len(a) != len(b) {
		return false
	}
	sa := make(map[string]struct{}, len(a))
	for _, s := range a {
		sa[s] = struct{}{}
	}
	for _, s := range b {
		if _, ok := sa[s]; !ok {
			return false
		}
	}
	return true
}

func orEmpty(s []string) []string {
	if s == nil {
		return []string{}
	}
	return s
}
