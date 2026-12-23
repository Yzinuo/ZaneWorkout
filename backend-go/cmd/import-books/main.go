package main

import (
	"bufio"
	"compress/gzip"
	"context"
	"encoding/json"
	"flag"
	"io"
	"log"
	"os"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	pgxvec "github.com/pgvector/pgvector-go/pgx"

	"zaneworkout-backend/internal/assets"
	"zaneworkout-backend/internal/config"
	"zaneworkout-backend/internal/rag"
)

type exportRecord struct {
	Type    string `json:"type"`
	Source  string `json:"source"`
	Digest  string `json:"digest"`
	Pages   int    `json:"pages"`
	Chunks  int    `json:"chunks"`
	ID      int64  `json:"id"`
	Section string `json:"section"`
	Locator string `json:"locator"`
	Kind    string `json:"kind"`
	Body    string `json:"body"`
}

func main() {
	filePath := flag.String("file", "data/library_export.jsonl.gz", "path to exported jsonl or jsonl.gz")
	assetsDir := flag.String("assets", "", "override ASSETS_DIR")
	force := flag.Bool("force", false, "re-import even if book digest matches")
	skipIndex := flag.Bool("skip-index", false, "skip building pgvector index after import")
	flag.Parse()

	cfg, err := config.Load()
	if err != nil {
		log.Fatalf("load config: %v", err)
	}
	dir := cfg.AssetsDir
	if *assetsDir != "" {
		dir = *assetsDir
	}
	catalog, err := assets.Load(dir)
	if err != nil {
		log.Fatalf("load assets from %s: %v", dir, err)
	}
	encoder := rag.NewEncoder(catalog.ConceptGroups)

	ctx := context.Background()
	poolCfg, err := pgxpool.ParseConfig(cfg.DatabaseURL)
	if err != nil {
		log.Fatalf("parse database url: %v", err)
	}
	poolCfg.AfterConnect = func(ctx context.Context, conn *pgx.Conn) error {
		return pgxvec.RegisterTypes(ctx, conn)
	}
	pool, err := pgxpool.NewWithConfig(ctx, poolCfg)
	if err != nil {
		log.Fatalf("connect postgres: %v", err)
	}
	defer pool.Close()

	if err := pool.Ping(ctx); err != nil {
		log.Fatalf("ping postgres: %v", err)
	}

	f, err := os.Open(*filePath)
	if err != nil {
		log.Fatalf("open %s: %v", *filePath, err)
	}
	defer f.Close()

	var reader io.Reader = f
	if strings.HasSuffix(strings.ToLower(*filePath), ".gz") {
		gz, err := gzip.NewReader(f)
		if err != nil {
			log.Fatalf("open gzip: %v", err)
		}
		defer gz.Close()
		reader = gz
	}

	// Pass 1: collect existing book digests.
	existing := make(map[string]string)
	rows, err := pool.Query(ctx, `SELECT source, digest FROM books`)
	if err != nil {
		log.Fatalf("query books: %v", err)
	}
	for rows.Next() {
		var src, dig string
		if err := rows.Scan(&src, &dig); err == nil {
			existing[src] = dig
		}
	}
	rows.Close()

	// Stream file, upserting books and bulk-copying chunks for new/changed books.
	skipBooks := make(map[string]bool)
	importedBooks := 0
	importedChunks := 0
	batch := make([][]any, 0, 2000)

	flush := func() {
		if len(batch) == 0 {
			return
		}
		_, err := pool.CopyFrom(
			ctx,
			pgx.Identifier{"chunks"},
			[]string{"id", "source", "section", "locator", "kind", "body", "search_tokens", "concept_vec"},
			pgx.CopyFromRows(batch),
		)
		if err != nil {
			log.Fatalf("copy chunks batch (size %d): %v", len(batch), err)
		}
		importedChunks += len(batch)
		if importedChunks%6000 == 0 {
			log.Printf("imported %d chunks...", importedChunks)
		}
		batch = batch[:0]
	}

	scanner := bufio.NewScanner(reader)
	scanner.Buffer(make([]byte, 64*1024), 4*1024*1024)
	start := time.Now()
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if line == "" {
			continue
		}
		var rec exportRecord
		if err := json.Unmarshal([]byte(line), &rec); err != nil {
			log.Fatalf("decode line: %v", err)
		}
		switch rec.Type {
		case "book":
			if !*force && existing[rec.Source] == rec.Digest {
				skipBooks[rec.Source] = true
				log.Printf("skip cached book: %s", rec.Source)
				continue
			}
			// Remove old chunks for this book before inserting fresh rows.
			if _, err := pool.Exec(ctx, `DELETE FROM chunks WHERE source = $1`, rec.Source); err != nil {
				log.Fatalf("delete old chunks for %s: %v", rec.Source, err)
			}
			if _, err := pool.Exec(ctx,
				`INSERT INTO books (source, digest, pages, chunks, updated_at)
				 VALUES ($1, $2, $3, $4, NOW())
				 ON CONFLICT (source) DO UPDATE SET
				   digest = EXCLUDED.digest, pages = EXCLUDED.pages, chunks = EXCLUDED.chunks, updated_at = NOW()`,
				rec.Source, rec.Digest, rec.Pages, rec.Chunks); err != nil {
				log.Fatalf("upsert book %s: %v", rec.Source, err)
			}
			importedBooks++
		case "chunk":
			if skipBooks[rec.Source] {
				continue
			}
			sec := cleanUTF8(rec.Section)
			loc := cleanUTF8(rec.Locator)
			kind := cleanUTF8(rec.Kind)
			body := cleanUTF8(rec.Body)
			src := cleanUTF8(rec.Source)
			tokens, vec := encoder.Encode(sec + " " + body)
			batch = append(batch, []any{
				rec.ID, src, sec, loc, kind, body, tokens, vec,
			})
			if len(batch) >= 2000 {
				flush()
			}
		}
	}
	if err := scanner.Err(); err != nil {
		log.Fatalf("scan file: %v", err)
	}
	flush()

	log.Printf("import done in %s: %d books updated, %d chunks copied", time.Since(start).Round(time.Millisecond), importedBooks, importedChunks)

	if !*skipIndex && (importedChunks > 0 || *force) {
		log.Println("building pgvector HNSW index on concept_vec...")
		idxStart := time.Now()
		conn, err := pool.Acquire(ctx)
		if err != nil {
			log.Fatalf("acquire conn: %v", err)
		}
		defer conn.Release()
		_, _ = conn.Exec(ctx, `SET maintenance_work_mem = '256MB'`)
		_, err = conn.Exec(ctx, `CREATE INDEX IF NOT EXISTS idx_chunks_concept_vec ON chunks USING hnsw (concept_vec vector_cosine_ops) WITH (m = 12, ef_construction = 48)`)
		if err != nil {
			log.Printf("HNSW index failed (%v), falling back to IVFFlat...", err)
			_, err = conn.Exec(ctx, `CREATE INDEX IF NOT EXISTS idx_chunks_concept_vec ON chunks USING ivfflat (concept_vec vector_cosine_ops) WITH (lists = 100)`)
			if err != nil {
				log.Fatalf("vector index creation failed: %v", err)
			}
		}
		_, _ = conn.Exec(ctx, `ANALYZE chunks`)
		log.Printf("vector index ready in %s", time.Since(idxStart).Round(time.Millisecond))
	}

	var bCount, cCount int
	_ = pool.QueryRow(ctx, `SELECT COUNT(*) FROM books`).Scan(&bCount)
	_ = pool.QueryRow(ctx, `SELECT COUNT(*) FROM chunks`).Scan(&cCount)
	log.Printf("totals in postgres: books=%d chunks=%d", bCount, cCount)
}

func cleanUTF8(s string) string {
	return strings.ReplaceAll(strings.ToValidUTF8(s, ""), "\x00", "")
}
