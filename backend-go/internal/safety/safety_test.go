package safety

import "testing"

func TestIsUnsafe(t *testing.T) {
	flags := []string{
		"卧推时肩前侧锐痛伴弹响",
		"关节锐痛",
		"刺 痛",
		"麻木",
		"放射痛",
		"弹响伴痛",
		"急性拉伤",
		"关节不适/弹响",
		"sharp pain",
		"numbness",
		"胸闷头晕",
	}
	for _, f := range flags {
		if !IsUnsafe(f) {
			t.Errorf("expected unsafe for %q", f)
		}
	}
	safe := []string{
		"背阔肌没感觉",
		"减脂期蛋白质吃多少不会掉肌肉",
		"高位下拉耸肩",
		"lat pulldown technique",
		"肌肉没酸痛感",
		"不痛",
		"肩前侧有点紧绷发酸",
		"关节轻微卡顿不舒服",
	}
	for _, s := range safe {
		if IsUnsafe(s) {
			t.Errorf("expected safe for %q", s)
		}
	}
}
