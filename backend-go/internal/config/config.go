package config

import (
	"fmt"
	"net/url"
	"os"
	"strings"

	"github.com/joho/godotenv"
)

type Config struct {
	Port             string
	GinMode          string
	DatabaseURL      string
	ServiceToken     string
	AssetsDir        string
	LLMProvider      string
	LLMBaseURL       string
	LLMModel         string
	LLMAPIKey        string
	EmbeddingBaseURL string
	EmbeddingAPIKey  string
	EmbeddingModel   string
}

var providerURLs = map[string]string{
	"deepseek": "https://api.deepseek.com",
	"openai":   "https://api.openai.com/v1",
	"gemini":   "https://generativelanguage.googleapis.com/v1beta/openai",
}

var providerModels = map[string]string{
	"deepseek": "deepseek-chat",
}

func Load() (*Config, error) {
	_ = godotenv.Load()
	_ = godotenv.Load(".env")

	provider := strings.ToLower(strings.TrimSpace(getEnv("LLM_PROVIDER", getEnv("PROVIDER", "deepseek"))))
	if provider == "" {
		provider = "deepseek"
	}

	baseURL := strings.TrimSpace(getEnv("LLM_BASE_URL", getEnv("BASE_URL", "")))
	if baseURL == "" {
		baseURL = providerURLs[provider]
	}
	baseURL = strings.TrimRight(baseURL, "/")

	model := strings.TrimSpace(getEnv("LLM_MODEL", getEnv("MODEL", "")))
	if model == "" {
		model = providerModels[provider]
	}

	apiKey := strings.TrimSpace(getEnv("DEEPSEEK_API_KEY", ""))
	if apiKey == "" {
		apiKey = strings.TrimSpace(getEnv("API_KEY", ""))
	}

	cfg := &Config{
		Port:             strings.TrimSpace(getEnv("PORT", "8765")),
		GinMode:          strings.TrimSpace(getEnv("GIN_MODE", "release")),
		DatabaseURL:      strings.TrimSpace(getEnv("DATABASE_URL", "")),
		ServiceToken:     strings.TrimSpace(getEnv("SERVICE_TOKEN", "")),
		AssetsDir:        strings.TrimSpace(getEnv("ASSETS_DIR", "../android/app/src/main/assets")),
		LLMProvider:      provider,
		LLMBaseURL:       baseURL,
		LLMModel:         model,
		LLMAPIKey:        apiKey,
		EmbeddingBaseURL: strings.TrimRight(strings.TrimSpace(getEnv("EMBEDDING_BASE_URL", "")), "/"),
		EmbeddingAPIKey:  strings.TrimSpace(getEnv("EMBEDDING_API_KEY", "")),
		EmbeddingModel:   strings.TrimSpace(getEnv("EMBEDDING_MODEL", "BAAI/bge-m3")),
	}

	if cfg.DatabaseURL == "" {
		return nil, fmt.Errorf("DATABASE_URL is required")
	}
	if cfg.LLMBaseURL != "" {
		if err := ValidateEndpoint(cfg.LLMBaseURL); err != nil {
			return nil, fmt.Errorf("invalid LLM_BASE_URL: %w", err)
		}
	}
	if cfg.EmbeddingBaseURL != "" {
		if err := ValidateEndpoint(cfg.EmbeddingBaseURL); err != nil {
			return nil, fmt.Errorf("invalid EMBEDDING_BASE_URL: %w", err)
		}
	}
	return cfg, nil
}

func (c *Config) ModelConfigured() bool {
	return c.LLMAPIKey != "" && c.LLMModel != "" && c.LLMBaseURL != ""
}

func (c *Config) EmbeddingConfigured() bool {
	return c.EmbeddingAPIKey != "" && c.EmbeddingBaseURL != "" && c.EmbeddingModel != ""
}

func ValidateEndpoint(raw string) error {
	u, err := url.Parse(raw)
	if err != nil {
		return err
	}
	if u.Host == "" {
		return fmt.Errorf("missing host")
	}
	host := u.Hostname()
	if u.Scheme != "https" && !(u.Scheme == "http" && (host == "localhost" || host == "127.0.0.1" || host == "::1")) {
		return fmt.Errorf("non-https endpoint allowed only on localhost")
	}
	return nil
}

func getEnv(key, fallback string) string {
	if v, ok := os.LookupEnv(key); ok {
		return v
	}
	return fallback
}
