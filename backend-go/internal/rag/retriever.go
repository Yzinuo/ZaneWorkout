package rag

import (
	"context"
	"sort"
	"strings"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/pgvector/pgvector-go"
)

type Chunk struct {
	ID      int64  `json:"id"`
	Source  string `json:"source"`
	Section string `json:"section"`
	Locator string `json:"locator"`
	Kind    string `json:"kind"`
	Body    string `json:"body"`
}

type Retriever struct {
	pool    *pgxpool.Pool
	encoder *Encoder
}

func NewRetriever(pool *pgxpool.Pool, encoder *Encoder) *Retriever {
	return &Retriever{pool: pool, encoder: encoder}
}

func (r *Retriever) Search(ctx context.Context, query string, required []string, sourceFilter string, limit int) ([]Chunk, error) {
	return r.SearchWithDense(ctx, query, nil, required, sourceFilter, limit)
}

func (r *Retriever) SearchWithDense(ctx context.Context, query string, denseVec *pgvector.Vector, required []string, sourceFilter string, limit int) ([]Chunk, error) {
	if limit <= 0 {
		limit = 6
	}
	if limit > 30 {
		limit = 30
	}
	expanded := r.encoder.Expand(query)
	tokens, conceptVec := r.encoder.Encode(expanded)
	tsExpr := SanitizeTSQueryTokens(tokens, 48)
	sourceFilter = strings.TrimSpace(sourceFilter)

	scores := make(map[int64]float64, 160)
	addRanking := func(ids []int64, weight float64) {
		for rank, id := range ids {
			scores[id] += weight / float64(60+rank)
		}
	}

	// 1. Lexical FTS5-equivalent ranking via PostgreSQL GIN tsvector
	if tsExpr != "" {
		var ftsIDs []int64
		var err error
		if sourceFilter != "" {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks WHERE source = $1 AND fts @@ to_tsquery('simple', $2) ORDER BY ts_rank_cd(fts, to_tsquery('simple', $2)) DESC LIMIT 60`,
				sourceFilter, tsExpr)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						ftsIDs = append(ftsIDs, id)
					}
				}
				rows.Close()
			}
		} else {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks WHERE fts @@ to_tsquery('simple', $1) ORDER BY ts_rank_cd(fts, to_tsquery('simple', $1)) DESC LIMIT 60`,
				tsExpr)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						ftsIDs = append(ftsIDs, id)
					}
				}
				rows.Close()
			}
		}
		if err == nil {
			addRanking(ftsIDs, 1.0)
		}
	}

	// 2. pgvector concept cosine ranking
	{
		var vecIDs []int64
		var err error
		if sourceFilter != "" {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks WHERE source = $1 ORDER BY concept_vec <=> $2 LIMIT 60`,
				sourceFilter, conceptVec)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						vecIDs = append(vecIDs, id)
					}
				}
				rows.Close()
			}
		} else {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks ORDER BY concept_vec <=> $1 LIMIT 60`,
				conceptVec)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						vecIDs = append(vecIDs, id)
					}
				}
				rows.Close()
			}
		}
		if err != nil {
			return nil, err
		}
		addRanking(vecIDs, 1.0)
	}

	// 3. Optional pgvector dense semantic ranking (when external embedding API populated dense_vec)
	if denseVec != nil {
		var denseIDs []int64
		var err error
		if sourceFilter != "" {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks WHERE source = $1 AND dense_vec IS NOT NULL ORDER BY dense_vec <=> $2 LIMIT 60`,
				sourceFilter, *denseVec)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						denseIDs = append(denseIDs, id)
					}
				}
				rows.Close()
			}
		} else {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks WHERE dense_vec IS NOT NULL ORDER BY dense_vec <=> $1 LIMIT 60`,
				*denseVec)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						denseIDs = append(denseIDs, id)
					}
				}
				rows.Close()
			}
		}
		if err == nil && len(denseIDs) > 0 {
			addRanking(denseIDs, 1.2)
		}
	}

	// 4. Optional trigram exact substring boost for concise queries
	trimmed := strings.TrimSpace(query)
	if len([]rune(trimmed)) >= 2 && len([]rune(trimmed)) <= 40 {
		var trgmIDs []int64
		var err error
		if sourceFilter != "" {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks WHERE source = $1 AND (section % $2 OR body % $2) ORDER BY GREATEST(similarity(section, $2), similarity(body, $2)) DESC LIMIT 30`,
				sourceFilter, trimmed)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						trgmIDs = append(trgmIDs, id)
					}
				}
				rows.Close()
			}
		} else {
			rows, qErr := r.pool.Query(ctx,
				`SELECT id FROM chunks WHERE section % $1 OR body % $1 ORDER BY GREATEST(similarity(section, $1), similarity(body, $1)) DESC LIMIT 30`,
				trimmed)
			err = qErr
			if err == nil {
				for rows.Next() {
					var id int64
					if sErr := rows.Scan(&id); sErr == nil {
						trgmIDs = append(trgmIDs, id)
					}
				}
				rows.Close()
			}
		}
		if err == nil {
			addRanking(trgmIDs, 0.5)
		}
	}

	// 5. Prepend pinned reviewed table rows (matching Python backend behavior)
	selected := make([]int64, 0, limit+len(required))
	seen := make(map[int64]struct{}, limit+len(required))
	for _, sec := range required {
		if sec == "" {
			continue
		}
		var id int64
		err := r.pool.QueryRow(ctx,
			`SELECT id FROM chunks WHERE kind = 'table' AND section = $1 ORDER BY id LIMIT 1`,
			sec).Scan(&id)
		if err == nil {
			if _, ok := seen[id]; !ok {
				seen[id] = struct{}{}
				selected = append(selected, id)
			}
		}
	}

	type scored struct {
		id    int64
		score float64
	}
	ranked := make([]scored, 0, len(scores))
	for id, sc := range scores {
		ranked = append(ranked, scored{id: id, score: sc})
	}
	sort.Slice(ranked, func(i, j int) bool {
		if ranked[i].score != ranked[j].score {
			return ranked[i].score > ranked[j].score
		}
		return ranked[i].id < ranked[j].id
	})
	for _, item := range ranked {
		if len(selected) >= limit {
			break
		}
		if _, ok := seen[item.id]; ok {
			continue
		}
		seen[item.id] = struct{}{}
		selected = append(selected, item.id)
	}
	if len(selected) > limit {
		selected = selected[:limit]
	}
	if len(selected) == 0 {
		return []Chunk{}, nil
	}

	rows, err := r.pool.Query(ctx,
		`SELECT id, source, section, locator, kind, body FROM chunks WHERE id = ANY($1)`,
		selected)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	byID := make(map[int64]Chunk, len(selected))
	for rows.Next() {
		var c Chunk
		if err := rows.Scan(&c.ID, &c.Source, &c.Section, &c.Locator, &c.Kind, &c.Body); err != nil {
			return nil, err
		}
		byID[c.ID] = c
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	out := make([]Chunk, 0, len(selected))
	for _, id := range selected {
		if c, ok := byID[id]; ok {
			out = append(out, c)
		}
	}
	return out, nil
}
