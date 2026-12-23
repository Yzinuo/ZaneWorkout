package workout

import (
	"context"
	"fmt"
	"math/big"
	"strconv"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
)

type SetLog struct {
	Kg   string `json:"kg"`
	Reps string `json:"reps"`
	Done bool   `json:"done"`
}

type Lift struct {
	ID   string   `json:"id"`
	Fig  string   `json:"fig"`
	Goal string   `json:"goal"`
	Sets []SetLog `json:"sets"`
}

type Session struct {
	Date        string    `json:"date"`
	Template    string    `json:"template"`
	Ordinal     int       `json:"dayIndex"`
	Title       string    `json:"title"`
	VolumeGrams int64     `json:"volumeGrams"`
	VolumeKg    string    `json:"volumeKg"`
	UpdatedAt   time.Time `json:"updatedAt"`
	Deleted     bool      `json:"deleted,omitempty"`
	Items       []Lift    `json:"items"`
}

type Note struct {
	Fig       string    `json:"fig"`
	Cue       string    `json:"cue"`
	UpdatedAt time.Time `json:"updatedAt"`
}

type SyncRequest struct {
	Sessions []Session `json:"sessions"`
	Notes    []Note    `json:"notes"`
}

type SyncResponse struct {
	ServerTime string            `json:"serverTime"`
	Uploaded   int               `json:"uploaded"`
	Updated    int               `json:"updated"`
	Total      int               `json:"total"`
	Sessions   []Session         `json:"sessions"`
	Notes      map[string]string `json:"notes"`
	NoteItems  []Note            `json:"noteItems"`
}

type ExerciseStat struct {
	Fig           string `json:"fig"`
	CompletedSets int    `json:"completedSets"`
	TotalVolumeKg string `json:"totalVolumeKg"`
	TopKg         string `json:"topKg"`
	TopReps       string `json:"topReps"`
	LastDate      string `json:"lastDate"`
}

type Summary struct {
	Days          int            `json:"days"`
	TrainingDays  int            `json:"trainingDays"`
	TotalSets     int            `json:"totalSets"`
	TotalVolumeKg string         `json:"totalVolumeKg"`
	Exercises     []ExerciseStat `json:"exercises"`
	Digest        string         `json:"digest"`
}

type Store struct {
	pool *pgxpool.Pool
}

func NewStore(pool *pgxpool.Pool) *Store {
	return &Store{pool: pool}
}

func FormatKg(grams int64) string {
	r := new(big.Rat).SetFrac(big.NewInt(grams), big.NewInt(1000))
	s := r.FloatString(3)
	s = strings.TrimRight(s, "0")
	s = strings.TrimRight(s, ".")
	if s == "" || s == "-0" {
		return "0"
	}
	return s
}

// SetGrams computes grams = kg * 1000 * reps accurately using rational arithmetic.
func SetGrams(s SetLog) int64 {
	if !s.Done {
		return 0
	}
	kgStr := strings.TrimSpace(s.Kg)
	repsStr := strings.TrimSpace(s.Reps)
	if kgStr == "" || repsStr == "" {
		return 0
	}
	reps, err := strconv.ParseInt(repsStr, 10, 64)
	if err != nil || reps <= 0 {
		return 0
	}
	kgRat, ok := new(big.Rat).SetString(kgStr)
	if !ok || kgRat.Sign() < 0 {
		return 0
	}
	gramsRat := new(big.Rat).Mul(kgRat, big.NewRat(1000, 1))
	gramsFloat, _ := gramsRat.Float64()
	gramsPerRep := int64(gramsFloat + 0.5)
	if gramsPerRep < 0 {
		return 0
	}
	return gramsPerRep * reps
}

func ComputeVolumeGrams(items []Lift) int64 {
	var total int64
	for _, lift := range items {
		for _, s := range lift.Sets {
			total += SetGrams(s)
		}
	}
	return total
}

func (s *Store) CountSessions(ctx context.Context) (int, error) {
	var n int
	err := s.pool.QueryRow(ctx, `SELECT COUNT(*) FROM workout_sessions WHERE NOT deleted`).Scan(&n)
	return n, err
}

func (s *Store) ListSessions(ctx context.Context, from, to string, includeDeleted bool) ([]Session, error) {
	query := `SELECT date, template, ordinal, title, volume_grams, updated_at, deleted FROM workout_sessions WHERE 1=1`
	args := make([]any, 0, 2)
	if !includeDeleted {
		query += ` AND NOT deleted`
	}
	if from != "" {
		args = append(args, from)
		query += fmt.Sprintf(` AND date >= $%d`, len(args))
	}
	if to != "" {
		args = append(args, to)
		query += fmt.Sprintf(` AND date <= $%d`, len(args))
	}
	query += ` ORDER BY date DESC`

	rows, err := s.pool.Query(ctx, query, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	sessions := make([]Session, 0)
	dates := make([]string, 0)
	idxByDate := make(map[string]int)
	for rows.Next() {
		var sess Session
		if err := rows.Scan(&sess.Date, &sess.Template, &sess.Ordinal, &sess.Title, &sess.VolumeGrams, &sess.UpdatedAt, &sess.Deleted); err != nil {
			return nil, err
		}
		sess.VolumeKg = FormatKg(sess.VolumeGrams)
		sess.Items = []Lift{}
		idxByDate[sess.Date] = len(sessions)
		dates = append(dates, sess.Date)
		sessions = append(sessions, sess)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	if len(dates) == 0 {
		return sessions, nil
	}

	itemRows, err := s.pool.Query(ctx,
		`SELECT id, date, fig, goal, position FROM workout_exercise_items WHERE date = ANY($1) ORDER BY date DESC, position ASC`,
		dates)
	if err != nil {
		return nil, err
	}
	defer itemRows.Close()

	type itemRef struct {
		sessIdx int
		liftIdx int
	}
	itemRefs := make(map[string]itemRef)
	itemIDs := make([]string, 0)
	for itemRows.Next() {
		var id, date, fig, goal string
		var pos int
		if err := itemRows.Scan(&id, &date, &fig, &goal, &pos); err != nil {
			return nil, err
		}
		sIdx, ok := idxByDate[date]
		if !ok {
			continue
		}
		liftIdx := len(sessions[sIdx].Items)
		sessions[sIdx].Items = append(sessions[sIdx].Items, Lift{
			ID:   id,
			Fig:  fig,
			Goal: goal,
			Sets: []SetLog{},
		})
		itemRefs[id] = itemRef{sessIdx: sIdx, liftIdx: liftIdx}
		itemIDs = append(itemIDs, id)
	}
	if err := itemRows.Err(); err != nil {
		return nil, err
	}
	if len(itemIDs) == 0 {
		return sessions, nil
	}

	setRows, err := s.pool.Query(ctx,
		`SELECT item_id, weight, reps, done FROM workout_set_logs WHERE item_id = ANY($1) ORDER BY item_id, position ASC`,
		itemIDs)
	if err != nil {
		return nil, err
	}
	defer setRows.Close()

	for setRows.Next() {
		var itemID string
		var log SetLog
		if err := setRows.Scan(&itemID, &log.Kg, &log.Reps, &log.Done); err != nil {
			return nil, err
		}
		if ref, ok := itemRefs[itemID]; ok {
			sessions[ref.sessIdx].Items[ref.liftIdx].Sets = append(sessions[ref.sessIdx].Items[ref.liftIdx].Sets, log)
		}
	}
	return sessions, setRows.Err()
}

func (s *Store) GetSession(ctx context.Context, date string) (*Session, error) {
	list, err := s.ListSessions(ctx, date, date, false)
	if err != nil {
		return nil, err
	}
	if len(list) == 0 {
		return nil, pgx.ErrNoRows
	}
	return &list[0], nil
}

func upsertSessionTx(ctx context.Context, tx pgx.Tx, sess Session) error {
	if sess.Date == "" {
		return fmt.Errorf("date is required")
	}
	if sess.Title == "" {
		sess.Title = "自由训练"
	}
	if sess.UpdatedAt.IsZero() {
		sess.UpdatedAt = time.Now().UTC()
	}
	if sess.Deleted {
		_, err := tx.Exec(ctx,
			`INSERT INTO workout_sessions (date, template, ordinal, title, volume_grams, updated_at, deleted)
			 VALUES ($1, $2, $3, $4, 0, $5, TRUE)
			 ON CONFLICT (date) DO UPDATE SET updated_at = EXCLUDED.updated_at, deleted = TRUE`,
			sess.Date, sess.Template, sess.Ordinal, sess.Title, sess.UpdatedAt)
		if err != nil {
			return err
		}
		_, err = tx.Exec(ctx, `DELETE FROM workout_exercise_items WHERE date = $1`, sess.Date)
		return err
	}

	vol := ComputeVolumeGrams(sess.Items)
	_, err := tx.Exec(ctx,
		`INSERT INTO workout_sessions (date, template, ordinal, title, volume_grams, updated_at, deleted)
		 VALUES ($1, $2, $3, $4, $5, $6, FALSE)
		 ON CONFLICT (date) DO UPDATE SET
		   template = EXCLUDED.template,
		   ordinal = EXCLUDED.ordinal,
		   title = EXCLUDED.title,
		   volume_grams = EXCLUDED.volume_grams,
		   updated_at = EXCLUDED.updated_at,
		   deleted = FALSE`,
		sess.Date, sess.Template, sess.Ordinal, sess.Title, vol, sess.UpdatedAt)
	if err != nil {
		return err
	}
	if _, err := tx.Exec(ctx, `DELETE FROM workout_exercise_items WHERE date = $1`, sess.Date); err != nil {
		return err
	}
	for pos, lift := range sess.Items {
		itemID := strings.TrimSpace(lift.ID)
		if itemID == "" {
			itemID = fmt.Sprintf("%s-%d-%s", sess.Date, pos, lift.Fig)
		}
		goal := strings.TrimSpace(lift.Goal)
		if goal == "" {
			goal = "8-12"
		}
		if _, err := tx.Exec(ctx,
			`INSERT INTO workout_exercise_items (id, date, fig, goal, position) VALUES ($1, $2, $3, $4, $5)`,
			itemID, sess.Date, lift.Fig, goal, pos); err != nil {
			return err
		}
		for sIdx, set := range lift.Sets {
			if _, err := tx.Exec(ctx,
				`INSERT INTO workout_set_logs (item_id, position, weight, reps, done) VALUES ($1, $2, $3, $4, $5)`,
				itemID, sIdx, strings.TrimSpace(set.Kg), strings.TrimSpace(set.Reps), set.Done); err != nil {
				return err
			}
		}
	}
	return nil
}

func (s *Store) UpsertSession(ctx context.Context, sess Session) (*Session, error) {
	tx, err := s.pool.Begin(ctx)
	if err != nil {
		return nil, err
	}
	defer tx.Rollback(ctx)
	if err := upsertSessionTx(ctx, tx, sess); err != nil {
		return nil, err
	}
	if err := tx.Commit(ctx); err != nil {
		return nil, err
	}
	return s.GetSession(ctx, sess.Date)
}

func (s *Store) DeleteSession(ctx context.Context, date string) error {
	tx, err := s.pool.Begin(ctx)
	if err != nil {
		return err
	}
	defer tx.Rollback(ctx)
	err = upsertSessionTx(ctx, tx, Session{Date: date, Deleted: true, UpdatedAt: time.Now().UTC()})
	if err != nil {
		return err
	}
	return tx.Commit(ctx)
}

func (s *Store) ListNotes(ctx context.Context) ([]Note, error) {
	rows, err := s.pool.Query(ctx, `SELECT fig, cue, updated_at FROM exercise_personal_notes ORDER BY fig`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]Note, 0)
	for rows.Next() {
		var n Note
		if err := rows.Scan(&n.Fig, &n.Cue, &n.UpdatedAt); err != nil {
			return nil, err
		}
		out = append(out, n)
	}
	return out, rows.Err()
}

func (s *Store) UpsertNote(ctx context.Context, fig, cue string, updatedAt time.Time) error {
	if updatedAt.IsZero() {
		updatedAt = time.Now().UTC()
	}
	_, err := s.pool.Exec(ctx,
		`INSERT INTO exercise_personal_notes (fig, cue, updated_at) VALUES ($1, $2, $3)
		 ON CONFLICT (fig) DO UPDATE SET cue = EXCLUDED.cue, updated_at = EXCLUDED.updated_at`,
		strings.TrimSpace(fig), strings.TrimSpace(cue), updatedAt)
	return err
}

func (s *Store) Sync(ctx context.Context, req SyncRequest) (*SyncResponse, error) {
	now := time.Now().UTC()
	tx, err := s.pool.Begin(ctx)
	if err != nil {
		return nil, err
	}
	defer tx.Rollback(ctx)

	uploaded := 0
	for _, incoming := range req.Sessions {
		if strings.TrimSpace(incoming.Date) == "" {
			continue
		}
		if incoming.UpdatedAt.IsZero() {
			incoming.UpdatedAt = now
		}
		var existingTime time.Time
		err := tx.QueryRow(ctx, `SELECT updated_at FROM workout_sessions WHERE date = $1`, incoming.Date).Scan(&existingTime)
		if err == pgx.ErrNoRows || (err == nil && !incoming.UpdatedAt.Before(existingTime)) {
			if err := upsertSessionTx(ctx, tx, incoming); err != nil {
				return nil, err
			}
			uploaded++
		} else if err != nil {
			return nil, err
		}
	}

	for _, n := range req.Notes {
		if strings.TrimSpace(n.Fig) == "" {
			continue
		}
		if n.UpdatedAt.IsZero() {
			n.UpdatedAt = now
		}
		var existingTime time.Time
		err := tx.QueryRow(ctx, `SELECT updated_at FROM exercise_personal_notes WHERE fig = $1`, n.Fig).Scan(&existingTime)
		if err == pgx.ErrNoRows || (err == nil && !n.UpdatedAt.Before(existingTime)) {
			if _, err := tx.Exec(ctx,
				`INSERT INTO exercise_personal_notes (fig, cue, updated_at) VALUES ($1, $2, $3)
				 ON CONFLICT (fig) DO UPDATE SET cue = EXCLUDED.cue, updated_at = EXCLUDED.updated_at`,
				strings.TrimSpace(n.Fig), strings.TrimSpace(n.Cue), n.UpdatedAt); err != nil {
				return nil, err
			}
			uploaded++
		} else if err != nil {
			return nil, err
		}
	}

	if err := tx.Commit(ctx); err != nil {
		return nil, err
	}

	sessions, err := s.ListSessions(ctx, "", "", false)
	if err != nil {
		return nil, err
	}
	noteItems, err := s.ListNotes(ctx)
	if err != nil {
		return nil, err
	}
	notesMap := make(map[string]string, len(noteItems))
	for _, n := range noteItems {
		if strings.TrimSpace(n.Cue) != "" {
			notesMap[n.Fig] = n.Cue
		}
	}
	return &SyncResponse{
		ServerTime: now.Format(time.RFC3339),
		Uploaded:   uploaded,
		Updated:    len(sessions),
		Total:      len(sessions),
		Sessions:   sessions,
		Notes:      notesMap,
		NoteItems:  noteItems,
	}, nil
}

func (s *Store) Summary(ctx context.Context, days int, nameOf func(fig string) string) (*Summary, error) {
	if days <= 0 {
		days = 28
	}
	if days > 365 {
		days = 365
	}
	from := time.Now().AddDate(0, 0, -days).Format("2006-01-02")
	sessions, err := s.ListSessions(ctx, from, "", false)
	if err != nil {
		return nil, err
	}
	trainingDays := 0
	totalSets := 0
	var totalGrams int64

	type agg struct {
		sets     int
		grams    int64
		topGrams int64
		topKg    string
		topReps  string
		lastDate string
	}
	byFig := make(map[string]*agg)
	for _, sess := range sessions {
		daySets := 0
		for _, lift := range sess.Items {
			for _, set := range lift.Sets {
				if !set.Done {
					continue
				}
				daySets++
				totalSets++
				g := SetGrams(set)
				totalGrams += g
				a, ok := byFig[lift.Fig]
				if !ok {
					a = &agg{lastDate: sess.Date}
					byFig[lift.Fig] = a
				}
				if sess.Date > a.lastDate {
					a.lastDate = sess.Date
				}
				a.sets++
				a.grams += g
				kgRat, ok := new(big.Rat).SetString(strings.TrimSpace(set.Kg))
				if ok {
					kf, _ := kgRat.Float64()
					kgG := int64(kf*1000 + 0.5)
					if kgG > a.topGrams {
						a.topGrams = kgG
						a.topKg = set.Kg
						a.topReps = set.Reps
					}
				}
			}
		}
		if daySets > 0 {
			trainingDays++
		}
	}

	stats := make([]ExerciseStat, 0, len(byFig))
	parts := make([]string, 0, len(byFig))
	for fig, a := range byFig {
		stats = append(stats, ExerciseStat{
			Fig:           fig,
			CompletedSets: a.sets,
			TotalVolumeKg: FormatKg(a.grams),
			TopKg:         a.topKg,
			TopReps:       a.topReps,
			LastDate:      a.lastDate,
		})
		label := fig
		if nameOf != nil {
			if zh := nameOf(fig); zh != "" {
				label = zh
			}
		}
		if a.topKg != "" {
			parts = append(parts, fmt.Sprintf("%s %d组(最高%skg×%s)", label, a.sets, a.topKg, a.topReps))
		} else {
			parts = append(parts, fmt.Sprintf("%s %d组", label, a.sets))
		}
	}

	digest := "近" + strconv.Itoa(days) + "天暂无已记录训练。"
	if trainingDays > 0 {
		digest = fmt.Sprintf("近%d天训练%d天，共完成%d组，总容量%s kg。", days, trainingDays, totalSets, FormatKg(totalGrams))
		if len(parts) > 0 {
			if len(parts) > 8 {
				parts = parts[:8]
			}
			digest += " 主要动作：" + strings.Join(parts, "、") + "。"
		}
	}
	return &Summary{
		Days:          days,
		TrainingDays:  trainingDays,
		TotalSets:     totalSets,
		TotalVolumeKg: FormatKg(totalGrams),
		Exercises:     stats,
		Digest:        digest,
	}, nil
}
