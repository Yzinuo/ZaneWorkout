package main

import (
	"context"
	"log"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	pgxvec "github.com/pgvector/pgvector-go/pgx"

	"zaneworkout-backend/internal/api"
	"zaneworkout-backend/internal/assets"
	"zaneworkout-backend/internal/config"
	"zaneworkout-backend/internal/llm"
	"zaneworkout-backend/internal/rag"
	"zaneworkout-backend/internal/workout"
)

func main() {
	cfg, err := config.Load()
	if err != nil {
		log.Fatalf("load config: %v", err)
	}

	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()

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

	if migPath := findMigration(); migPath != "" {
		sqlBytes, err := os.ReadFile(migPath)
		if err != nil {
			log.Fatalf("read migration %s: %v", migPath, err)
		}
		if _, err := pool.Exec(ctx, string(sqlBytes)); err != nil {
			log.Fatalf("apply migration: %v", err)
		}
	}

	catalog, err := assets.Load(cfg.AssetsDir)
	if err != nil {
		log.Fatalf("load anatomy assets from %s: %v", cfg.AssetsDir, err)
	}

	encoder := rag.NewEncoder(catalog.ConceptGroups)
	retriever := rag.NewRetriever(pool, encoder)
	llmClient := llm.NewClient(cfg)
	workouts := workout.NewStore(pool)

	srv := api.NewServer(cfg, pool, catalog, retriever, llmClient, workouts)
	httpSrv := &http.Server{
		Addr:              ":" + cfg.Port,
		Handler:           srv.Router(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      60 * time.Second,
		IdleTimeout:       90 * time.Second,
	}

	go func() {
		log.Printf("zaneworkout-backend listening on :%s (provider=%s, model=%s, configured=%v)",
			cfg.Port, cfg.LLMProvider, cfg.LLMModel, cfg.ModelConfigured())
		if err := httpSrv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			log.Fatalf("listen: %v", err)
		}
	}()

	quit := make(chan os.Signal, 1)
	signal.Notify(quit, syscall.SIGINT, syscall.SIGTERM)
	<-quit
	log.Println("shutting down gracefully...")
	shutdownCtx, shutdownCancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer shutdownCancel()
	if err := httpSrv.Shutdown(shutdownCtx); err != nil {
		log.Printf("shutdown error: %v", err)
	}
}

func findMigration() string {
	candidates := []string{
		"migrations/001_init.sql",
		filepath.Join("src", "migrations", "001_init.sql"),
		"/opt/zaneworkout/src/migrations/001_init.sql",
	}
	for _, p := range candidates {
		if _, err := os.Stat(p); err == nil {
			return p
		}
	}
	return ""
}
