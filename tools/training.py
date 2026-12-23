"""Build an offline training catalogue. All source documents are opened read-only."""
from pathlib import Path
import json, re, sys, hashlib
from collections import defaultdict
import openpyxl
import pymupdf

here=Path(__file__).resolve().parent
root=here.parent
out=here/'output'
assets=root/'android/app/src/main/assets'
read=lambda name:json.loads((out/(name+'.json')).read_text(encoding='utf8'))
def emit(name,data):
    raw=json.dumps(data,ensure_ascii=False,separators=(',',':')).encode()
    for folder in (out,assets):
        (folder/(name+'.json')).write_bytes(raw)

ex=read('exercises_v1')
nodes=read('anatomy_nodes')['nodes']
joints=read('joint_muscles')['entries']
source=next(root.glob('*超级套表*.xlsx'))
pdf=next(root.glob('拉伸*.pdf'))
if '--render' in sys.argv:
    folder=out/'stretch-pages'
    folder.mkdir(exist_ok=True)
    with pymupdf.open(pdf) as doc:
        assert len(doc)==17
        for i,p in enumerate(doc,1):
            for w in (360,1440):
                p.get_pixmap(matrix=pymupdf.Matrix(w/p.rect.width,w/p.rect.width)).save(folder/f'{i}-{w}.png')
wb=openpyxl.load_workbook(source,read_only=True,data_only=True)
# Each row selects one of the alternatives on that worksheet. The app uses editable
# three-set starting values; source totals apply to groups of exercises, not individual rows.
choices={
 21:[[(23,1),(27,10),(30,17),(35,33)],[(45,2),(47,8),(57,14),(59,15),(61,36)],[(71,20),(73,3),(78,22),(81,38)]],
 22:[[(23,1),(25,11),(31,33)],[(41,2),(43,8),(53,36)],[(63,20),(65,3),(68,28),(73,38)],[(80,14),(82,15),(84,17)]],
 23:[[(23,1),(27,10),(30,17)],[(40,2),(42,8),(52,14),(54,15)],[(61,20),(63,3),(66,28)],[(77,33),(76,35),(81,36),(83,37),(86,38)]],
 24:[[(26,9),(32,12),(33,17),(36,35)],[(45,6),(46,4),(56,14),(58,15),(60,37)],[(69,21),(70,3),(72,29),(74,38)]]}
labels=['三分化 · 拉推腿','四分化 · 肩单练','四分化 · 手臂单练','居家三分化']
plans=[]
for i,days in choices.items():
    ws=next(s for s in wb if s.title.startswith(str(i)+'训练计划'))
    rows={n:r for n,r in enumerate(ws.iter_rows(max_col=6,values_only=True),1)}
    starts=[r for r,v in rows.items() if re.match(r'Day\d',str(v[1]))]
    assert len(starts)==len(days)
    rep=re.search(r'一般选择能做(\d+[-~]\d+)次',rows[16 if i==24 else 12][2]).group(1)
    assert rep=='8-12'
    plan=dict(code=str(i),name=labels[i-21],source=ws.title,days=[])
    for j,selected in enumerate(days):
        start=starts[j]
        title=rows[start][1].split('：')[1].split('（')[0].replace('+',' · ')
        items=[]
        for r,n in selected:
            assert start<r<(starts+[999])[j+1] and rows[r][3],(i,r)
            group=next(str(rows[k][2]).strip() for k in range(r,start,-1) if rows[k][2])
            items.append(dict(fig=ex[n-1]['fig'],row=r,original=rows[r][3],sheet=i,
                              groupSets=group,sets=3,reps=rep))
        plan['days'].append(dict(title=title,items=items))
    plans.append(plan)
wb.close()
refs={a['fig']:a for p in reversed(plans) for d in p['days'] for a in d['items']}
for code,name,split in [
 ('31','上下肢 · 四日',[('上肢 A',[2,1,14,33]),('下肢 A',[20,3,38]),('上肢 B',[4,10,15,36]),('下肢 B',[22,28,3,38])]),
 ('32','五分化',[('胸',[2,4,8]),('背',[1,10,11]),('腿臀',[20,3,28]),('肩',[14,15,17]),('手臂 · 腹',[33,36,37,38])])]:
    plans.append(dict(code=code,name=name,source='编辑组合 · 套表动作重排',
                      days=[dict(title=t,items=[refs[ex[n-1]['fig']] for n in ns]) for t,ns in split]))
emit('workout_templates',plans)

# The visual transcription is checked in as text. External supplements have no PDF page.
extras={'NHS':'https://www.nhs.uk/live-well/exercise/how-to-stretch-after-exercising/',
        'ACE':'https://www.acefitness.org/resources/everyone/exercise-library/16/cobra/',
        'RM':'https://patientinfolibrary.royalmarsden.nhs.uk/sites/default/files/documents/RS-1554-02.pdf#page=19'}
stretches=[]
for n,line in enumerate((here/'stretch_notes.txt').read_text(encoding='utf8').splitlines(),1):
    page,title,group,target,action,seconds,rounds,cue,warning=line.split('|')
    names=target.split()
    bysex={}
    for sex,values in nodes.items():
        ids=[int(k) for k,v in values.items() if v['zh'] in names and v['system']=='Muscles']
        assert set(names)=={values[str(k)]['zh'] for k in ids},(title,ids)
        bysex[sex]=ids
    assert int(seconds)>0 and int(rounds)>0
    stretches.append(dict(id=f'S{n:02}',title=title,group=group,targets=bysex,
        action=action,jointPage=joints[action]['page'],seconds=int(seconds),rounds=int(rounds),
        cue=cue,warning=warning,source=extras.get(page,f'拉伸合集 · 第 {page} 页'),page=int(page) if page.isdigit() else None))
assert [a['page'] for a in stretches[:16]]==list(range(2,18))
links={}
for e in ex:
    links[e['fig']]={}
    for sex,b in e['roles'].items():
        ranked=[]
        for st in stretches:
            ids=set(st['targets'][sex])
            prime=sorted(ids.intersection(b['prime']))
            assist=sorted(ids.intersection(b['synergist']))
            if prime or assist:
                ranked.append(dict(id=st['id'],prime=prime,assist=assist))
        assert ranked,e['zh']
        links[e['fig']][sex]=ranked
emit('stretches_v1',stretches)
emit('stretch_links',links)
(out/'training_sources.json').write_text(json.dumps({p.name:hashlib.sha256(p.read_bytes()).hexdigest()
    for p in (source,pdf)},ensure_ascii=False,indent=2),encoding='utf8')
print(len(plans),'plans',sum(len(p['days']) for p in plans),'days',len(stretches),'stretches',len(links),'exercise links')