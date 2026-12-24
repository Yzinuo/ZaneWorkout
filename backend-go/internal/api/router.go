package api

import (
	"crypto/subtle"
	"encoding/json"
	"errors"
	"net/http"
	"strconv"
	"strings"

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
	SafetyAlert         *string    `json:"safety_alert"`
	QuickCues           []string   `json:"quick_cues"`
	CompensatingMuscles []Muscle   `json:"compensating_muscles"`
	TargetMuscles       []Muscle   `json:"target_muscles"`
	BiomechanicsReason  string     `json:"biomechanics_reason"`
	Citations           []Citation `json:"citations"`
	FollowupQuestions   []string   `json:"followup_questions"`
}

type DiagnoseRequest struct {
	ExerciseName         string   `json:"exercise_name" binding:"required"`
	Sex                  string   `json:"sex"`
	SelectedAnatomyNodes []any    `json:"selected_anatomy_nodes"`
	SymptomTags          []string `json:"symptom_tags"`
	UserNote             string   `json:"user_note"`
	TrainingContext      string   `json:"training_context"`
}

type FollowupRequest struct {
	ExerciseName         string       `json:"exercise_name" binding:"required"`
	Sex                  string       `json:"sex"`
	SelectedAnatomyNodes []any        `json:"selected_anatomy_nodes"`
	SymptomTags          []string     `json:"symptom_tags"`
	UserNote             string       `json:"user_note"`
	TrainingContext      string       `json:"training_context"`
	Previous             Prescription `json:"previous" binding:"required"`
	Feedback             string       `json:"feedback" binding:"required"`
}

func stopPrescription() Prescription {
	msg := safety.StopMessage
	return Prescription{
		SafetyAlert:         &msg,
		QuickCues:           []string{},
		CompensatingMuscles: []Muscle{},
		TargetMuscles:       []Muscle{},
		BiomechanicsReason:  "",
		Citations:           []Citation{},
		FollowupQuestions:   []string{},
	}
}

func (s *Server) handleDiagnose(c *gin.Context) {
	var req DiagnoseRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "请求参数无效"})
		return
	}
	s.solveCoach(c, req.ExerciseName, req.Sex, req.SelectedAnatomyNodes, req.SymptomTags, req.UserNote, req.TrainingContext, false, nil, "")
}

func (s *Server) handleFollowup(c *gin.Context) {
	var req FollowupRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": "请求参数无效"})
		return
	}
	s.solveCoach(c, req.ExerciseName, req.Sex, req.SelectedAnatomyNodes, req.SymptomTags, req.UserNote, req.TrainingContext, true, &req.Previous, req.Feedback)
}

func (s *Server) solveCoach(c *gin.Context, exerciseName, sex string, nodeVals []any, symptomTags []string, userNote, trainingCtx string, isFollow bool, prev *Prescription, feedback string) {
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
	if isFollow && prev != nil {
		pb, _ := json.Marshal(prev)
		fields = append(fields, feedback, string(pb))
	}
	if safety.AnyUnsafe(fields...) || (isFollow && prev != nil && prev.SafetyAlert != nil && *prev.SafetyAlert != "") {
		c.Header("X-Coach-Mode", "safety")
		resp := stopPrescription()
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
	ids, err := s.catalog.ResolveNodeIDs(sex, nodeVals)
	if err != nil {
		c.JSON(http.StatusUnprocessableEntity, gin.H{"error": err.Error()})
		return
	}

	tagsStr := strings.Join(append(append([]string{}, symptomTags...), userNote, feedback), " ")
	idSet := make(map[int]struct{}, len(ids))
	nameSet := make(map[string]struct{})
	for _, id := range ids {
		idSet[id] = struct{}{}
		if info, ok := nodes[strconv.Itoa(id)]; ok {
			nameSet[info.Zh] = struct{}{}
		}
	}
	compHit := false
	for _, cid := range roles.Compensation {
		if _, ok := idSet[cid]; ok {
			compHit = true
			break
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
	compare := compHit || (errPrefix != "" && strings.Contains(tagsStr, errPrefix)) || (shrugHit && plan.Contrast == "肩胛骨上提")

	namesList := make([]string, 0, len(nameSet))
	for n := range nameSet {
		namesList = append(namesList, n)
	}
	namesStr := strings.Join(namesList, " ")

	actions := append([]string{}, plan.Actions...)
	if compare || isFollow {
		actions = append(actions, plan.Contrast)
	}
	query := strings.Join(append([]string{e.Zh, e.En, namesStr, tagsStr}, actions...), " ")
	hits, err := s.retriever.Search(c.Request.Context(), query, actions, "", 6)
	if err != nil {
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

	payload := map[string]any{
		"exercise": e.Zh,
		"selected": namesStr,
		"tags":     tagsStr,
		"training": trainingCtx,
		"previous": old,
	}
	key := c.GetHeader("X-API-Key")
	model := c.GetHeader("X-Model")
	result, mode := s.llmClient.ChooseCues(c.Request.Context(), payload, options, refs, key, model)
	c.Header("X-Coach-Mode", mode)
	if result != nil && result.Stop {
		resp := stopPrescription()
		s.logCoach(c, "diagnose", e.Zh, tagsStr, mode, true, resp)
		c.JSON(http.StatusOK, resp)
		return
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
	if result != nil {
		order = result.Order
	}
	if isFollow && sameSet(old, pickStrings(options, order)) {
		order = pickAlternativeOrder(options, old)
	}
	if _, hasContrast := actionSet[plan.Contrast]; !hasContrast && containsInt(order, 1) {
		filtered := make([]int, 0, 2)
		for _, i := range order {
			if i != 1 {
				filtered = append(filtered, i)
			}
		}
		for _, fallbackIdx := range []int{2, 0} {
			if !containsInt(filtered, fallbackIdx) {
				filtered = append(filtered, fallbackIdx)
			}
		}
		order = filtered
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
	if compare {
		comps = buildMuscles(roles.Compensation)
	}

	reason := "按附录核对的目标关节活动为" + strings.Join(plan.Actions, "、") + "。"
	if compare && containsString(plan.Actions, plan.Contrast) {
		reason += "两组肌肉均见于同一活动，不能据此判为代偿。"
	} else if compare && len(comps) > 0 {
		reason += "另对照" + plan.Contrast + "涉及的" + comps[0].NameZh + "。点选只表示感受位置，不能证明发生了代偿。"
	} else if namesStr != "" {
		reason += "你标记了" + namesStr + "，仅凭位置无法判断代偿。"
	}
	reason += "口令由关节功能推导，教材没有给出个体诊断。"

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
	}
	kind := "diagnose"
	if isFollow {
		kind = "followup"
	}
	s.logCoach(c, kind, e.Zh, tagsStr, mode, false, resp)
	c.JSON(http.StatusOK, resp)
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
