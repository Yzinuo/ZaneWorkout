package assets

import (
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
)

type RoleSet struct {
	Prime        []int `json:"prime"`
	Synergist    []int `json:"synergist"`
	Stabilizer   []int `json:"stabilizer"`
	Compensation []int `json:"compensation"`
}

type Exercise struct {
	Fig    string             `json:"fig"`
	Region string             `json:"region"`
	Zh     string             `json:"zh"`
	En     string             `json:"en"`
	Joint  string             `json:"joint"`
	Page   string             `json:"page"`
	Cues   []string           `json:"cues"`
	Error  string             `json:"error"`
	Roles  map[string]RoleSet `json:"roles"`
}

type EvidenceRow struct {
	Key     string `json:"key"`
	Page    string `json:"page"`
	Excerpt string `json:"excerpt"`
}

type BookCue struct {
	Name     string        `json:"name"`
	Actions  []string      `json:"actions"`
	Contrast string        `json:"contrast"`
	Cues     []string      `json:"cues"`
	Evidence []EvidenceRow `json:"evidence"`
}

type NodeInfo struct {
	Zh     string `json:"zh"`
	En     string `json:"en"`
	System string `json:"system"`
}

type AttachmentInfo struct {
	Origin    string `json:"origin"`
	Insertion string `json:"insertion"`
	Action    string `json:"action"`
}

type anatomyFile struct {
	Nodes       map[string]map[string]NodeInfo `json:"nodes"`
	Attachments map[string]AttachmentInfo      `json:"attachments"`
}

type jointMusclesFile struct {
	Source  string                     `json:"source"`
	Entries map[string]json.RawMessage `json:"entries"`
}

const JointSource = "推拿按摩的解剖学基础 · 附录"

type Catalog struct {
	Exercises     []Exercise
	BookCues      map[string]BookCue
	Nodes         map[string]map[string]NodeInfo
	Attachments   map[string]AttachmentInfo
	ConceptGroups []string
}

var baseConceptGroups = []string{
	"斜方肌降部 上斜方肌 上斜方 upper_trapezius trapezius_upper 斜方肌上部 肩胛骨上提 耸肩",
	"肩胛提肌 levator_scapulae",
	"背阔肌 latissimus_dorsi 高位下拉 lat_pulldown pull-down",
	"卧推 bench_press",
	"硬拉 deadlift",
	"罗马尼亚硬拉 romanian_deadlift rdl",
	"深蹲 squat squats",
	"俯卧撑 push-up pushup",
	"划船 rowing",
	"肌力 strength 力量",
	"肌肉 muscle muscles",
	"力量训练 阻力训练 抗阻训练 resistance_training weight_training",
	"肌肥大 hypertrophy 增肌",
	"乳酸 lactate",
	"疲劳 fatigue 力竭",
	"蛋白质 protein",
	"营养 nutrition 膳食",
	"碳水化合物 carbohydrate carbs",
	"脂肪 fat lipid",
	"热量 calorie energy",
	"减脂 fat_loss cutting",
	"渐进超负荷 progressive_overload",
	"收缩 contraction",
	"离心 eccentric",
	"向心 concentric",
	"柔韧性 flexibility",
	"拉伸 stretching",
	"髋关节 hip",
	"肩关节 shoulder",
	"膝关节 knee",
	"肘关节 elbow",
	"代偿 compensation",
	"肌糖原 glycogen",
	"能量 energy",
	"动作技术 technique",
	"关节活动度 range_of_motion",
	"训练负荷 training_load",
}

func Load(assetsDir string) (*Catalog, error) {
	readJSON := func(name string, target any) error {
		b, err := os.ReadFile(filepath.Join(assetsDir, name))
		if err != nil {
			return fmt.Errorf("read %s: %w", name, err)
		}
		if err := json.Unmarshal(b, target); err != nil {
			return fmt.Errorf("parse %s: %w", name, err)
		}
		return nil
	}

	var exercises []Exercise
	if err := readJSON("exercises_v1.json", &exercises); err != nil {
		return nil, err
	}
	var bookCues map[string]BookCue
	if err := readJSON("book_cues.json", &bookCues); err != nil {
		return nil, err
	}
	var anatomy anatomyFile
	if err := readJSON("anatomy_nodes.json", &anatomy); err != nil {
		return nil, err
	}
	var joint jointMusclesFile
	if err := readJSON("joint_muscles.json", &joint); err != nil {
		return nil, err
	}

	groups := make([]string, 0, len(baseConceptGroups)+len(anatomy.Attachments)+len(joint.Entries))
	groups = append(groups, baseConceptGroups...)

	names := make(map[string]string)
	for _, v := range anatomy.Nodes["Male"] {
		if _, ok := anatomy.Attachments[v.Zh]; ok {
			if v.Zh != "背阔肌" && v.Zh != "斜方肌降部" {
				names[v.Zh] = strings.ToLower(strings.TrimSpace(v.En))
			}
		}
	}
	zhKeys := make([]string, 0, len(names))
	for k := range names {
		zhKeys = append(zhKeys, k)
	}
	sort.Strings(zhKeys)
	for _, zh := range zhKeys {
		en := strings.ReplaceAll(names[zh], " ", "_")
		groups = append(groups, zh+" "+en)
	}

	jointKeys := make([]string, 0, len(joint.Entries))
	for k := range joint.Entries {
		jointKeys = append(jointKeys, k)
	}
	sort.Strings(jointKeys)
	groups = append(groups, jointKeys...)

	return &Catalog{
		Exercises:     exercises,
		BookCues:      bookCues,
		Nodes:         anatomy.Nodes,
		Attachments:   anatomy.Attachments,
		ConceptGroups: groups,
	}, nil
}

func (c *Catalog) FindExercise(name string) (*Exercise, bool) {
	key := strings.ToLower(strings.TrimSpace(name))
	if key == "" {
		return nil, false
	}
	for i := range c.Exercises {
		e := &c.Exercises[i]
		if key == strings.ToLower(e.Zh) || key == strings.ToLower(e.Fig) || key == strings.ToLower(e.En) {
			return e, true
		}
	}
	return nil, false
}

var nodeAliases = map[string]string{
	"上斜方肌":            "斜方肌降部",
	"upper trapezius": "斜方肌降部",
	"trapezius upper": "斜方肌降部",
}

func (c *Catalog) ResolveNodeIDs(sex string, values []any) ([]int, error) {
	nodes, ok := c.Nodes[sex]
	if !ok {
		return nil, fmt.Errorf("未知性别模型")
	}
	seen := make(map[int]struct{})
	for _, raw := range values {
		var name string
		switch v := raw.(type) {
		case float64:
			name = strconv.Itoa(int(v))
		case int:
			name = strconv.Itoa(v)
		case string:
			name = v
		default:
			return nil, fmt.Errorf("节点与模型不匹配")
		}
		name = strings.TrimLeft(strings.TrimSpace(strings.ReplaceAll(strings.ToLower(name), "_", " ")), "#")
		if mapped, ok := nodeAliases[name]; ok {
			name = mapped
		}
		if name == "" {
			return nil, fmt.Errorf("节点与模型不匹配")
		}
		matched := false
		for idStr, info := range nodes {
			if name == idStr || name == strings.ToLower(info.Zh) || name == strings.ToLower(info.En) {
				id, err := strconv.Atoi(idStr)
				if err == nil {
					seen[id] = struct{}{}
					matched = true
				}
			}
		}
		if !matched {
			return nil, fmt.Errorf("节点与模型不匹配")
		}
	}
	out := make([]int, 0, len(seen))
	for id := range seen {
		out = append(out, id)
	}
	sort.Ints(out)
	return out, nil
}
