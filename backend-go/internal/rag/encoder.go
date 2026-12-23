package rag

import (
	"hash/crc32"
	"math"
	"regexp"
	"sort"
	"strings"

	"github.com/pgvector/pgvector-go"
)

const (
	HashDims    = 384
	ConceptDims = 256
	VectorDims  = HashDims + ConceptDims // 640
)

var tokenRe = regexp.MustCompile(`[a-z]{2,}|[\x{3400}-\x{9fff}]+|\d+`)

type Encoder struct {
	groups    []string
	terms     map[string]int
	conceptRe *regexp.Regexp
}

func NewEncoder(groups []string) *Encoder {
	terms := make(map[string]int)
	keys := make([]string, 0)
	for i, g := range groups {
		for _, tok := range strings.Fields(strings.ToLower(g)) {
			t := strings.ReplaceAll(tok, "_", " ")
			if t == "" {
				continue
			}
			if _, exists := terms[t]; !exists {
				terms[t] = i
				keys = append(keys, t)
			}
		}
	}
	sort.Slice(keys, func(i, j int) bool {
		if len(keys[i]) != len(keys[j]) {
			return len(keys[i]) > len(keys[j])
		}
		return keys[i] < keys[j]
	})
	var re *regexp.Regexp
	if len(keys) > 0 {
		escaped := make([]string, len(keys))
		for i, k := range keys {
			escaped[i] = regexp.QuoteMeta(k)
		}
		re = regexp.MustCompile(strings.Join(escaped, "|"))
	}
	copied := make([]string, len(groups))
	copy(copied, groups)
	return &Encoder{
		groups:    copied,
		terms:     terms,
		conceptRe: re,
	}
}

func Tokenize(s string) []string {
	matches := tokenRe.FindAllString(strings.ToLower(s), -1)
	out := make([]string, 0, len(matches)*2)
	for _, x := range matches {
		runes := []rune(x)
		if len(runes) == 0 {
			continue
		}
		if runes[0] < 0x3400 || len(runes) < 3 {
			out = append(out, x)
		} else {
			for i := 0; i < len(runes)-1; i++ {
				out = append(out, string(runes[i:i+2]))
			}
		}
	}
	return out
}

func (e *Encoder) Expand(s string) string {
	low := strings.ReplaceAll(strings.ToLower(s), "_", " ")
	addSet := make(map[string]struct{})
	if e.conceptRe != nil {
		for _, m := range e.conceptRe.FindAllString(low, -1) {
			idx := e.terms[m]
			addSet[strings.ReplaceAll(e.groups[idx], "_", " ")] = struct{}{}
		}
	}
	for _, kw := range []string{"耸肩", "上斜方", "斜方肌降部", "upper trapezius"} {
		if strings.Contains(low, kw) {
			addSet["肩胛提肌 肩胛骨上提"] = struct{}{}
			break
		}
	}
	if len(addSet) == 0 {
		return low
	}
	adds := make([]string, 0, len(addSet))
	for k := range addSet {
		adds = append(adds, k)
	}
	sort.Strings(adds)
	return low + " " + strings.Join(adds, " ")
}

func (e *Encoder) Encode(s string) (string, pgvector.Vector) {
	low := strings.ToLower(s)
	tokens := Tokenize(low)
	freq := make(map[string]int, len(tokens))
	for _, tok := range tokens {
		freq[tok]++
	}
	vec := make([]float32, VectorDims)
	for word, n := range freq {
		dim := int(crc32.ChecksumIEEE([]byte(word)) % HashDims)
		vec[dim] += float32(1.0 + math.Log(float64(n)))
	}
	if e.conceptRe != nil {
		seen := make(map[int]struct{})
		for _, m := range e.conceptRe.FindAllString(low, -1) {
			idx := e.terms[m]
			if _, ok := seen[idx]; ok {
				continue
			}
			seen[idx] = struct{}{}
			vec[HashDims+(idx%ConceptDims)] += 10.0
		}
	}
	var sumSq float64
	for _, v := range vec {
		sumSq += float64(v) * float64(v)
	}
	norm := float32(math.Sqrt(sumSq))
	if norm < 0.001 {
		norm = 0.001
	}
	for i := range vec {
		vec[i] /= norm
	}

	// Keep search tokens deterministic and unique-preserving for PostgreSQL simple tsvector
	uniq := make([]string, 0, len(tokens))
	seenTok := make(map[string]struct{}, len(tokens))
	for _, tok := range tokens {
		if _, ok := seenTok[tok]; ok {
			continue
		}
		seenTok[tok] = struct{}{}
		uniq = append(uniq, tok)
	}
	return strings.Join(uniq, " "), pgvector.NewVector(vec)
}

func SanitizeTSQueryTokens(searchTokens string, maxTokens int) string {
	parts := strings.Fields(searchTokens)
	if len(parts) == 0 {
		return ""
	}
	seen := make(map[string]struct{}, len(parts))
	clean := make([]string, 0, maxTokens)
	for _, p := range parts {
		if len(clean) >= maxTokens {
			break
		}
		var b strings.Builder
		for _, r := range p {
			if (r >= 'a' && r <= 'z') || (r >= '0' && r <= '9') || (r >= 0x3400 && r <= 0x9fff) {
				b.WriteRune(r)
			}
		}
		tok := b.String()
		if tok == "" {
			continue
		}
		if _, ok := seen[tok]; ok {
			continue
		}
		seen[tok] = struct{}{}
		clean = append(clean, tok)
	}
	return strings.Join(clean, " | ")
}
