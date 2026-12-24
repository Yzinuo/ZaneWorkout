package safety

import (
	"regexp"
	"strings"
	"unicode"
)

// StopMessage matches Python backend/app/api/main.py and Android Guide.kt verbatim.
const StopMessage = "请立即停练，不要带痛继续。请咨询运动医学医生或物理治疗师。"

var acuteRe = regexp.MustCompile(
	"锐痛|刺痛|刺疼|剧痛|关节痛|弹响伴痛|麻木|发麻|麻了|酥麻|麻痹|针刺|放射|拉伤|扭伤|受伤|肿胀|关节不适|关节弹响|脱臼|撕裂|胸闷|头晕|呼吸困难|pain|numb|tingl|sharp|radiat|injury|sprain|strain|hurts",
)
var benignNegRe = regexp.MustCompile("(没|没有|不|无|不算|并非|不是)(什么)?(酸|胀)?[痛疼](感)?")
var benignSoreRe = regexp.MustCompile("酸[痛疼]")
var barePainRe = regexp.MustCompile("痛|疼")

// Normalize keeps Unicode letters only after lowercasing (matching Python unicodedata NFKC + isalpha).
// We also fold fullwidth ASCII characters (U+FF01..U+FF5E) and fullwidth space to ASCII equivalents.
func normalizeLetters(s string) string {
	var b strings.Builder
	b.Grow(len(s))
	for _, r := range s {
		if r >= 0xFF01 && r <= 0xFF5E {
			r -= 0xFEE0
		} else if r == 0x3000 {
			r = ' '
		}
		if unicode.IsLetter(r) {
			b.WriteRune(unicode.ToLower(r))
		}
	}
	return b.String()
}

// IsUnsafe returns true if text contains any red-flag pain/injury signal.
func IsUnsafe(s string) bool {
	if s == "" {
		return false
	}
	text := normalizeLetters(s)
	if acuteRe.MatchString(text) {
		return true
	}
	residual := benignNegRe.ReplaceAllString(text, "")
	residual = benignSoreRe.ReplaceAllString(residual, "")
	return barePainRe.MatchString(residual)
}

// AnyUnsafe checks multiple text fragments.
func AnyUnsafe(parts ...string) bool {
	for _, p := range parts {
		if IsUnsafe(p) {
			return true
		}
	}
	return false
}
