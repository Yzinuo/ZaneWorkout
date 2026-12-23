"""Rebuild offline anatomy and exercise data from the read-only source tree."""
import csv, json, shutil, struct
from pathlib import Path

tools = Path(__file__).resolve().parent
root = tools.parent
out = tools/'output'
assets = root/'android/app/src/main/assets'
out.mkdir(exist_ok=True)
assets.mkdir(parents=True, exist_ok=True)

def read(path):
    with (root/path).open(encoding='utf-8-sig',newline='') as f:
        return list(csv.DictReader(f))

def emit(name, data):
    path = out/(name+'.json')
    path.write_text(json.dumps(data,ensure_ascii=False,separators=(',',':')),encoding='utf8')
    shutil.copyfile(path,assets/path.name)

def lines(name):
    return (tools/(name+'.txt')).read_text(encoding='utf8').splitlines()

joints={}
for line in lines('joints'):
    page,joint,direction,*muscles=line.split()
    label=joint+direction
    assert label not in joints and muscles
    joints[label]=dict(page=page,joint=joint,direction=direction,muscles=muscles)
joints['足和趾踇趾的外展']['review']='原图同内收条目，疑似印刷错误，禁用作推荐'
assert len(joints)==75
emit('joint_muscles',dict(source=next(root.glob('*关节活动*pdf')).name,entries=joints))

groups=dict(上斜方='斜方肌降部',中斜方='斜方肌横部',下斜方='斜方肌升部',二头='肱二头肌长头 肱二头肌短头',
          三头='肱三头肌长头 肱三头肌内侧头 肱三头肌外侧头',三头外='肱三头肌外侧头',
          前束='三角肌锁骨部',中束='三角肌肩峰部',后束='三角肌肩胛冈部',菱形='大菱形肌 小菱形肌',
          竖脊='胸最长肌 腰髂肋肌 胸棘肌',腘绳='半腱肌 半膜肌 股二头肌长头',
          股四头='股直肌 股外侧肌 股内侧肌 股中间肌',腓肠='腓肠肌内侧头 腓肠肌外侧头')
aliases=dict(上斜方='上斜方肌',中斜方='中斜方肌',下斜方='下斜方肌',二头='肱二头肌',三头='肱三头肌',
             竖脊='竖脊肌',腘绳='腘绳肌',股四头='股四头肌',前束='三角肌前束',中束='三角肌中束',后束='三角肌后束')
directions=dict(肩内收='肩关节内收',肩水平内收='肩关节横向内收',髋伸='髋关节伸直',肩屈='肩关节屈曲',
                肩胛骨收='回缩（肩胛骨内收）',肩伸='伸直和过伸',肩外展='肩关节外展',肩水平外展='肩关节横向外展',
                肩外旋='上臂外旋（独立）',膝伸='膝关节伸直',膝屈='膝关节屈曲',踝跖屈='足跖屈',髋展='髋关节外展',
                肘伸='肘关节伸直',肘屈='肘关节屈曲',脊柱屈='躯干屈曲',脊柱旋转='脊柱旋转')
notes={}
if (tools/'attachments.txt').exists():
    for line in lines('attachments'):
        names,origin,insertion,function=line.split('|')
        for name in names.split():
            notes[name]=dict(origin=origin,insertion=insertion,function=function)
nodes={}
lookup={}
for sex in ['Male','Female']:
    nodes[sex]={}
    lookup[sex]={}
    index={int(r['node']):r for r in read(f'CompleteAnatomy/{sex}/Index.csv') if r['system'] in ('Muscles','Skeleton')}
    for system in ['Muscles','Skeleton']:
        with (assets/f'models/{sex}/{system}.glb').open('rb') as f:
            size=struct.unpack('<5I',f.read(20))[3]
            glb=json.loads(f.read(size))
        for node in glb['nodes']:
            extras=node['extras']
            key=extras['node']
            r=index[key]
            assert r['node_id']==extras['node_id'] and r['name_zh']==extras['name_zh'] and key not in nodes[sex]
            acc=glb['accessors'][glb['meshes'][node['mesh']]['primitives'][0]['attributes']['POSITION']]
            xyz=[round((a+b)/2,3) for a,b in zip(acc['min'],acc['max'])]
            xyz[0] *= node.get("scale",[1])[0]
            nodes[sex][key]=dict(zh=r['name_zh'],en=r['name_en'],system=system,cid=int(r['cid']),node_id=r['node_id'],center=xyz)
            if system=='Muscles':
                lookup[sex].setdefault(r['name_zh'],[]).append(key)
    assert nodes[sex].keys()==index.keys()
motions=read('Animated/Motion/Actions.csv')
for m in motions:
    m['timing']=json.loads(m['timing'])
    m['target_nodes']=list(map(int,m['target_nodes'].split()))
    for key in ['cid','start','end']: m[key]=int(m[key])
assert len(motions)==556
emit('anatomy_nodes',dict(nodes=nodes,motions=motions,attachments=notes))

def resolve(sex,words):
    return [i for word in words.split() for n in groups.get(word,word).split() for i in lookup[sex][n]]

exercises=[]
used=set()
for i,(line,reference) in enumerate(zip(lines('exercises'),lines('book_cues'),strict=True),1):
    region,zh,en,joint,p,s,t,c,_,_,error=line.split('|')
    title,contrast,*cues=reference.split('|')
    assert zh==title and contrast in joints and len(cues)==3
    error=error.split('，')[0]+'，'+cues[1]
    roles={}
    for sex in nodes:
        ids=[resolve(sex,words) for words in [p,s,t,c]]
        flat=sum(ids,[])
        assert all(ids) and len(set(flat))==len(flat),zh
        used.update(nodes[sex][k]['zh'] for k in flat)
        candidates=[m for m in motions if m['model']==sex and m['zh'].endswith(directions[joint])
                    and set(ids[0]+ids[1]) & set(m['target_nodes'])]
        motion=max(candidates,key=lambda m:len(set(ids[0]) & set(m['target_nodes'])))
        angles=list(dict.fromkeys(int(f['angle']) for f in motion['timing'] if 'angle' in f))
        assert len(angles)>=2
        roles[sex]=dict(prime=ids[0],synergist=ids[1],stabilizer=ids[2],compensation=ids[3],
                        motionCid=motion['cid'],rom=angles)
    exercises.append(dict(fig=f'FIG.{i:03}',region=region,zh=zh,en=en,joint=joint,page=joints[joint]['page'],
                          direction=directions[joint],cues=cues,error=error,roles=roles,
                          aliases=[aliases.get(w,w) for w in (p+' '+s+' '+t+' '+c).split()]))
assert len(exercises)==len(set(e['zh'] for e in exercises))==40
print('Missing attachments:',sorted(used-notes.keys()))
if notes: assert not used-notes.keys()
emit('exercises_v1',exercises)
print(len(joints),'joint entries,',len(motions),'motions,',len(exercises),'exercises', {s:len(n) for s,n in nodes.items()})
