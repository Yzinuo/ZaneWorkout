package rag

import (
	"math"
	"testing"
)

func TestEncodeAndExpand(t *testing.T) {
	enc := NewEncoder([]string{
		"斜方肌降部 上斜方肌 upper_trapezius 肩胛骨上提 耸肩",
		"蛋白质 protein",
		"肌肥大 hypertrophy 增肌",
	})
	expanded := enc.Expand("upper trapezius")
	if expanded == "" || expanded == "upper trapezius" {
		t.Fatalf("expected synonym expansion, got %q", expanded)
	}
	tokens, vec := enc.Encode("高位下拉 斜方肌降部 蛋白质 protein")
	if tokens == "" {
		t.Fatal("expected non-empty tokens")
	}
	slice := vec.Slice()
	if len(slice) != VectorDims {
		t.Fatalf("expected dim %d, got %d", VectorDims, len(slice))
	}
	var sum float64
	for _, v := range slice {
		sum += float64(v) * float64(v)
	}
	if math.Abs(math.Sqrt(sum)-1.0) > 0.01 {
		t.Fatalf("expected L2-normalized vector, norm=%v", math.Sqrt(sum))
	}
	q := SanitizeTSQueryTokens(tokens, 10)
	if q == "" {
		t.Fatal("expected non-empty tsquery")
	}
}
