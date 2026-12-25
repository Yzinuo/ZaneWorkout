"""Run after generating assets. No third-party dependencies."""
import csv
from hashlib import sha256
import json
from pathlib import Path
import struct

tools=Path(__file__).resolve().parent
out=tools/'output'
root=tools.parent
assets=root/'android/app/src/main/assets'
with (root/'SHA256.csv').open(encoding='utf-8-sig',newline='') as f:
    source={r['Path'].replace(chr(92),'/'):r['SHA256'] for r in csv.DictReader(f)}

def verify(path):
    assert sha256((root/path).read_bytes()).hexdigest().upper()==source[path],path

def load(file):
    data=(assets/file).read_bytes()
    assert data==(out/file).read_bytes()
    return json.loads(data)

verify('Animated/Motion/Actions.csv')
anatomy=load('anatomy_nodes.json')
exercises=load('exercises_v1.json')
reviewed=load('book_cues.json')
lessons=load('lessons.json')
joints=load('joint_muscles.json')['entries']
assert set(lessons)==set(reviewed)
for e in exercises:
    lesson=lessons[e['fig']]
    assert lesson['name']==e['zh'] and all(lesson.values()) and lesson['question'].endswith('？')
    for key in ('cycle','check','mistake'):
        assert len(lesson[key])>=10
    steps=lesson['steps']
    assert 3 <= len(steps) <= 8 and len(lesson['faults']) >= 2
    assert all(set(s)=={'title','body'} and 0<len(s['body'])<=48 for s in steps)
    for fault in lesson['faults']:
        proof=fault['proof']
        row=joints[proof['key']]
        assert proof['page']==row['page'] and proof['excerpt']==' '.join([row['joint'],row['direction'],*row['muscles']])
        assert all(fault[k] for k in ('label','why','cue','check'))
        for sex, data in anatomy['nodes'].items():
            for name in fault['muscles']:
                ids={int(key) for key,node in data.items() if node['zh']==name}
                assert ids and ids.isdisjoint(e['roles'][sex]['prime']), (sex,lesson['name'],name)
    for key in ('reading','progression'):
        ref=lesson[key]
        assert ref['source'].endswith('.pdf') and all(ref.values())
        assert ref['locator'].startswith('PDF 页 ') and len(ref['anchor'])>=8
print(len(lessons),'lessons /',sum(len(l['steps']) for l in lessons.values()),'steps OK')
assert len(reviewed)==40
for e in exercises:
    entry=reviewed[e['fig']]
    assert entry['name']==e['zh'] and e['cues']==entry['cues'] and e['error'].endswith(e['cues'][1])
    assert e['joint'] in entry['actions'] and {r['key'] for r in entry['evidence']}==set(entry['actions']+[entry['contrast']])
cameras=load('cameras.json')
audit=json.loads((out/'visibility.json').read_text(encoding='utf8'))
views={(v['sex'],v['fig'],v['mode']):v for v in audit}
assert len(views)==len(audit)==160
assert len(exercises)==40 and len(joints)==75 and len(anatomy['motions'])==556
for sex,count in [('Male',628),('Female',624)]:
    verify(f'CompleteAnatomy/{sex}/Index.csv')
    index=anatomy['nodes'][sex]
    size=0
    for system,expected in [('Muscles',count),('Skeleton',642)]:
        path=f'{sex}/{system}.glb'
        verify('CompleteAnatomy/'+path)
        data=(out/'models'/path).read_bytes()
        assert data==(assets/'models'/path).read_bytes()
        size+=len(data)
        header=struct.unpack('<5I',data[:20])
        glb=json.loads(data[20:20+header[3]])
        assert len(glb['nodes'])==expected
        assert 'KHR_draco_mesh_compression' in glb['extensionsRequired']
        for node in glb['nodes']:
            key=node['extras']['node']
            entry=index[str(key)]
            assert node['name']==entry['zh']+' #'+str(key)
            assert node['extras']['node_id']==entry['node_id']
    assert size<=15_000_000
    motions=[m for m in anatomy['motions'] if m['model']==sex]
    assert all(str(i) in index for m in motions for i in m['target_nodes'])
    for e in exercises:
        assert e['joint'] in joints and e['page']==joints[e['joint']]['page']
        assert len(e['cues']) in range(2,5) and e['error']
        b=e['roles'][sex]
        for mode in ('normal','compare'):
            pose=cameras[sex][e['fig']][mode]
            view=views[sex,e['fig'],mode]
            assert pose['yaw']==view['yaw'] and view['prime']>0
            assert mode=='normal' or view['comp']>0
            assert all(str(i) in index for i in pose['fade'])
            assert not (set(pose['fade']) & set(b['prime']+b['compensation']))
        assert any(m['cid']==b['motionCid'] and set(m['target_nodes']) & set(b['prime']+b['synergist']) for m in motions)
        for role in ['prime','synergist','stabilizer','compensation']:
            assert b[role] and all(index[str(i)]['zh'] in anatomy['attachments'] for i in b[role])
        assert (root/'android/feature-atlas/src/main/res/drawable-nodpi'/('plate_'+e['fig'][-3:]+'.webp')).is_file()
    print(sex,len(index),'nodes,',size,'bytes OK')
print('Source hashes, GLB, motions, attachments, plates, 160 views and exercise references OK')

# Training data is built from read-only workbook cells and a curated transcription.
plans=load("workout_templates.json")
stretches=load("stretches_v1.json")
links=load("stretch_links.json")
assert len(plans)==6 and sum(len(p["days"]) for p in plans)==23
assert len(stretches)==16 and [s["page"] for s in stretches]==list(range(2,18))
assert set(links)=={e["fig"] for e in exercises}
for st in stretches:
    data=(assets/'stretches'/(st['id']+'.webp')).read_bytes()
    assert data==(out/'stretches'/(st['id']+'.webp')).read_bytes()
    assert data[:4]==b'RIFF' and data[8:12]==b'WEBP' and len(data)>4000
for p in plans:
    for day in p["days"]:
        assert day["items"]
        for item in day["items"]:
            assert item["fig"] in links and item["sets"]>0 and item["reps"]=="8-12"
            assert item["original"] and item["row"] and item["groupSets"]
for sex,index in anatomy["nodes"].items():
    for st in stretches:
        assert st["jointPage"]==joints[st["action"]]["page"]
        ids=st["targets"][sex]
        assert ids and all(index[str(i)]["system"]=="Muscles" for i in ids)
    linked=0
    for e in exercises:
        rows=links[e["fig"]][sex]
        if rows:
            linked+=1
        for row in rows:
            st=next(s for s in stretches if s["id"]==row["id"])
            for key,role in [("prime","prime"),("assist","synergist")]:
                assert set(row[key])==set(e["roles"][sex][role]).intersection(st["targets"][sex])
    assert linked>=35
for file,digest in json.loads((out/"training_sources.json").read_text(encoding="utf8")).items():
    assert sha256((root/file).read_bytes()).hexdigest()==digest
print("6 plans / 23 days, 16 illustrated stretches, mappings and source hashes OK")
