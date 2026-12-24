"""Build offline teaching notes without changing the reviewed textbook cues."""
import json
import sqlite3
from contextlib import closing
from pathlib import Path

tools = Path(__file__).resolve().parent
assets = tools.parent / 'android/app/src/main/assets'
catalog = json.loads((assets / 'exercises_v1.json').read_text('utf8'))
def rows(name):
    return [line.split('|') for line in (tools / name).read_text('utf8').splitlines() if line.strip()]

def checked_readings():
    path = tools.parent / 'backend/data/library.sqlite'
    readings = {}
    with closing(sqlite3.connect(path.as_uri() + '?mode=ro', uri=True)) as db:
        for key, title, page, anchor, scope, summary in rows('lesson_books.txt'):
            source, locator = title + '.pdf', 'PDF 页 ' + page
            matches = db.execute(
                'SELECT DISTINCT section FROM chunks WHERE source=? AND locator=? AND instr(body,?)>0',
                (source, locator, anchor)
            ).fetchall()
            if len(matches) != 1 or key in readings:
                raise ValueError(f'Recheck {title} / {locator} / {key}')
            readings[key] = dict(source=source, locator=locator, section=matches[0][0],
                                 anchor=anchor, scope=scope, summary=summary)
    return readings

readings = checked_readings()
def howto():
    result = {}
    joints = json.loads((assets / "joint_muscles.json").read_text("utf8"))["entries"]
    for block in (tools / 'howto.txt').read_text('utf8').strip().split('\n\n'):
        title, *lines = block.splitlines()
        steps, faults = [], []
        for line in lines:
            fields = line.split('|')
            if not all(fields):
                raise ValueError(line)
            if line.startswith('!'):
                label, why, cue, check, muscles, key = fields
                row = joints[key]
                proof = dict(key=key, page=row["page"], excerpt=" ".join([row["joint"], row["direction"], *row["muscles"]]))
                faults.append(dict(label=label[1:], proof=proof, why=why, cue=cue, check=check,
                                   muscles=[] if muscles == '-' else muscles.split(',')))
            else:
                label, body = fields
                if faults or len(body) > 48 or body.count('。') not in (1, 2):
                    raise ValueError(line)
                steps.append(dict(title=label, body=body))
        if (title in result or not 3 <= len(steps) <= 8 or len(faults) < 2
                or len({f['label'] for f in faults}) != len(faults)):
            raise ValueError(title)
        result[title] = dict(steps=steps, faults=faults)
    return result

instructions = howto()
assert set(instructions) == {e['zh'] for e in catalog}
lessons = {}
for exercise, base, entry, guide in zip(catalog, rows('exercises.txt'), rows('lessons.txt'), rows('beginner.txt'), strict=True):
    name, reason, variation, question, change, stable, warmup = entry
    fig = exercise['fig']
    title, key, cycle, mistake, check = guide
    assert title == name == base[1] == exercise['zh'] and fig not in lessons and all(guide)
    assert all(entry) and question.endswith('？')
    lessons[fig] = dict(name=name, setup=base[8], move=base[9], reason=reason, variation=variation,
                        question=question, change=change, stable=stable, warmup=warmup,
                        cycle=cycle, mistake=mistake, check=check, reading=readings[key],
                        progression=readings['load'], **instructions[name])
for folder in (tools / 'output', assets):
    (folder / 'lessons.json').write_text(json.dumps(lessons, ensure_ascii=False, indent=2)+'\n', 'utf8')
print(len(lessons), 'exercise lessons')

def review_copy():
    yield '# 动作要点 · 从摆位到收尾'
    yield '以下步骤与应用同步。先用能稳稳控制的轻负荷熟悉路线。器械的安全挡和调节方式以现场机型为准。出现锐痛、麻木、放射痛或弹响伴痛请立即停练，并咨询运动医学医生或物理治疗师。'
    for fig, lesson in sorted(lessons.items(), key=lambda item: item[0]!='FIG.002'):
        yield f"## {fig} · {lesson['name']}"
        if lesson["name"] == "杠铃卧推":
            yield "先用轻杆试好保护杆高度，或请人保护。"
        for i, step in enumerate(lesson['steps'], 1):
            yield f"**{i:02d}　{step['title']}**　{step['body']}"
        yield '**自检**　' + lesson['question']
        yield '<details><summary>易错点</summary>'
        for fault in lesson['faults']:
            yield f"**{fault['label']}**　{fault['why']}"
            yield f"怎么改　{fault['cue']}。  \n复查　{fault['check']}。"
            proof = fault['proof']
            yield f"关节功能　《推拿按摩的解剖学基础》附录 p.{proof['page']} · {proof['key']}"
        yield '</details>'
        yield '<details><summary>动作原理</summary>'
        yield lesson['reason']
        yield '</details>'
        yield '<details><summary>教材依据</summary>'
        ref = lesson['reading']
        yield f"**{ref['scope']}**　{ref['summary']} 《{ref['source'].removesuffix('.pdf')}》 · {ref['locator']} · {ref['section']}"
        yield '</details>'

(tools/'output'/'动作要点·逐步练习.md').write_text('\n\n'.join(review_copy())+'\n', 'utf8')
