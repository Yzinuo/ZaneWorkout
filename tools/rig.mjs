import {NodeIO} from '@gltf-transform/core'
import {ALL_EXTENSIONS} from '@gltf-transform/extensions'
import {transformMesh,draco,prune} from '@gltf-transform/functions'
import codec from 'draco3dgltf'
import {quat, vec3, mat4} from 'gl-matrix'
import assert from 'node:assert/strict'
import {mkdir,stat,writeFile,readFile} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
import {clips,fig,sample} from './poses.mjs'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({
 'draco3d.encoder':await codec.createEncoderModule(),'draco3d.decoder':await codec.createDecoderModule()
})
const data=JSON.parse(await readFile('output/anatomy_nodes.json')).nodes
const exercises=JSON.parse(await readFile('output/exercises_v1.json'))
const asset='../android/app/src/main/assets/'
const smooth=(x,a,b)=>{let u=Math.max(0,Math.min(1,(x-a)/(b-a)));return u*u*(3-2*u)}
const sides=(name,s)=>['trunk','pelvis','lumbar','neck'].includes(name)?name:name+s
function group(id,zh,x,y){
 if(id<1500){
   if(id<82)return 'neck'
   if(id>=183&&id<197)return 'lumbar'
   if(id>=197&&id<=202)return 'pelvis'
   if(id<272)return 'trunk'
   if(id<444){
     const i=id>=358?id-86:id
     if(i<275)return 'clav'
     if(i<278)return 'scap'
     if(i<281)return 'arm'
     if(i<287)return 'fore'
     if(i>=323&&i<=334)return 'finger'
     if(i>=335&&i<=356&&i!==347&&i!==348)return 'tip'
     return 'hand'
   }
   const i=id>=543?id-99:id
   return i<449?'pelvis':i<454?'leg':i<461?'calf':'foot'
 }
 if(y>14)return 'neck'
 if(/三角肌|肱二头肌|肱三头肌|肱肌|喙肱肌|二头肌腱膜|肘肌/.test(zh))return 'arm'
 if(/冈[上下]肌|肩胛下肌|[大小]圆肌|前锯肌|斜方肌|菱形肌|肩胛提肌|胸[大小]肌|背阔肌|锁骨下肌/.test(zh))return 'scap'
 if(y< -42)return 'foot'
 if(y< -27)return 'calf'
 if(/臀[大中小]肌|阔筋膜张肌|髂胫束|梨状肌|闭孔[内外]肌|[上下]孖肌|股方肌|腰大肌|髂肌|缝匠肌|股[直外内中薄二]|股四头|髌韧带|膝关节肌|耻骨肌|[长短大]收肌|半腱肌|半膜肌/.test(zh))return 'leg'
 if(x>7.5&&y<0)return y< -12?'hand':'fore'
 return 'torso'
}
function blend(type,name,x,y,z,shoulder,elbow,wrist,hip,knee,ankle){
 const S=shoulder[0],E=elbow[1],W=wrist[1],H=hip[1],K=knee[1],A=ankle[1]
 function split(a,b,t){return [[a,1-t],[b,t]]}
 if(type==='torso'){
   if(y>9)return split('trunk','neck',smooth(y,10,14))
   return y< -4?split('pelvis','lumbar',smooth(y,-8,-4)):split('lumbar','trunk',smooth(y,-4,1))
 }
 if(type==='scap'){
   const beyond=smooth(x,S-1.25,S+.42)
   if(/背阔肌|胸大肌/.test(name)){
     const f=smooth(x,S-2.8,S+.55)*smooth(y,2.6,6.3)
     return [['trunk',1-f],['scap',f*(1-beyond)],['arm',f*beyond]]
   }
   if(/斜方肌|菱形肌|肩胛提肌|胸小肌|前锯肌|锁骨下肌/.test(name))return split('trunk','scap',smooth(x,1.1,S-1.45))
   return split('scap','arm',beyond)
 }
 if(type==='arm'){
   if(/三角肌/.test(name)){
     const lift=smooth(x,S-1.55,S+1.25)
     const distal=smooth(shoulder[1]-y,.3,4.0)
     return [['scap',(1-lift)*(1-distal)],['cap',lift*(1-distal)],['arm',distal]]
   }
   if(y>4)return split('arm','scap',Math.max(smooth(y,6.8,9.6)*.72,1-smooth(x,S-1.35,S+.2)))
   return split('arm','fore',smooth(y,E+1.35,E-.9))
 }
 if(type==='fore'||type==='hand'){
   if(y>E-2.4)return split('arm','fore',smooth(y,E+.9,E-1.35))
   if(y<W-2.4)return split('hand','finger',smooth(y,W-2.4,W-4.2))
   return split('fore','hand',smooth(y,W+1,W-1.5))
 }
 if(type==='leg'){
   if(y>H-5.5)return split('pelvis','leg',smooth(y,H+1.6,H-2.4))
   return split('leg','calf',smooth(y,K+1.35,K-1.35))
 }
 if(type==='calf')return y>K-3.5?split('leg','calf',smooth(y,K+1.35,K-1.8)):split('calf','foot',smooth(y,A+1.6,A-1.6))
 return [[type,1]]
}
const count=60
function bake(nodes){
 const poses={}
 for(const key in clips){
   const i=+key
   assert.equal(exercises[i-1].zh,clips[i][0])
   const frames=[]
   for(let k=0;k<=count;k++){
     const t=k/count,u=t<.46?smooth(t,0,.46):t>.54?smooth(t,1,.54):1
     const {m,feet,grips}=sample(i,u,nodes)
     if(k===0)frames.feet=feet
     if([3,20].includes(i))feet.forEach((p,s)=>assert(vec3.distance(p,frames.feet[s])<.05))
     if([1,2,3,20,33].includes(i))assert(Math.hypot(grips[0][1]-grips[1][1],grips[0][2]-grips[1][2])<.35)
     for(const [j,tr] of Object.entries(m)){
       assert([...tr.rotation,...tr.translation].every(Number.isFinite))
       if(k){
         const prev=frames[k-1][j].rotation
         if(quat.dot(prev,tr.rotation)<0)tr.rotation=tr.rotation.map(x=>-x)
         assert(quat.dot(prev,tr.rotation)>.93,i+': discontinuity '+j)
       }
     }
     frames.push(m)
   }
   poses[fig(i)]=frames
 }
 return poses
}
function gear(doc,scene,joints,acc){
 const mat=doc.createMaterial('iron').setBaseColorFactor([.108,.104,.089,1]).setMetallicFactor(.24).setRoughnessFactor(.59)
 function make(name,parent,build){
   const pos=[],norm=[],ind=[]
   function quad(a,b,c,d){
     const k=pos.length/3
     const n=vec3.normalize([],vec3.cross([],vec3.sub([],b,a),vec3.sub([],c,a)))
     pos.push(...a,...b,...c,...d);norm.push(...n,...n,...n,...n)
     ind.push(k,k+1,k+2,k,k+2,k+3)
   }
   function tube(x,len,r){
     const p=(i,t,radius)=>[x+t*len/2,radius*Math.cos(i*Math.PI/16),radius*Math.sin(i*Math.PI/16)]
     for(let i=0;i<32;i++){
       quad(p(i,-1,r),p(i+1,-1,r),p(i+1,1,r),p(i,1,r))
       for(const t of [1,-1])quad(p(i,t,r),p(i+t,t,r),p(i+t,t,.02),p(i,t,.02))
     }
   }
   function pad(x,y,z,l,h,d){
     const p=(i,j,k)=>[x+i*l,y+j*h,z+k*d]
     for(const t of [1,-1]){
       quad(p(t,-t,-1),p(t,t,-1),p(t,t,1),p(t,-t,1))
       quad(p(-1,t,-t),p(-1,t,t),p(1,t,t),p(1,t,-t))
       quad(p(-t,-1,t),p(t,-1,t),p(t,1,t),p(-t,1,t))
     }
   }
   build(tube,pad)
   const prim=doc.createPrimitive().setAttribute('POSITION',acc('VEC3',new Float32Array(pos)))
     .setAttribute('NORMAL',acc('VEC3',new Float32Array(norm))).setIndices(acc('SCALAR',new Uint16Array(ind))).setMaterial(mat.setDoubleSided(true))
   joints[parent].addChild(doc.createNode('prop:'+name).setMesh(doc.createMesh().addPrimitive(prim)))
 }
 make('pull','bar',tube=>{tube(0,36,.44);tube(0,1.7,.85);for(const s of [-1,1])tube(14*s,6,.55)})
 make('bar','bar',tube=>{tube(0,52,.43);for(const s of [-1,1]){tube(21*s,8,.78);tube(20*s,2.4,6.6);tube(22*s,.7,2.1)}})
 for(const s of [-1,1])make('db'+s,'db'+s,tube=>{tube(0,8,.47);for(const d of [-1,1])tube(d*3,1.85,2.85)})
 make('bench','bench',(_,pad)=>pad(0,0,0,5.1,18,.95))
 make('seat','seat',(_,pad)=>pad(0,0,0,7,1,8))
 make('brace','brace',(tube,pad)=>{
   tube(0,26,.5)
   for(const s of [-1,1])pad(s*12.6,-20,0,.5,20,.5)
 })
 make('rail','bar',tube=>tube(0,43,.47))
 make('mat','mat',(_,pad)=>pad(0,0,0,15,.32,34))
 make('step','step',(_,pad)=>pad(0,0,0,9,.8,2.2))
 make('support','support',(_,pad)=>pad(0,0,0,7,1.25,4.8))
 make('flat','flat',(_,pad)=>pad(0,0,0,6.7,.94,21))
 make('roller','roller',tube=>tube(0,15,1.42))
 make('sled','sled',(_,pad)=>pad(0,0,0,12,.85,9))
 make('cuff','cuff',(_,pad)=>pad(0,0,0,1.8,1,2))
 make('goblet','bar',(tube,pad)=>{
   pad(0,-1.3,0,.55,3.5,.55)
   for(const y of [1.55,-4.3])pad(0,y,0,2.7,.83,2.7)
 })
 for(const s of [-1,1]){
   make('pad','pad'+s,(_,pad)=>pad(0,0,0,.65,3,3))
   make('grip'+s,'grip'+s,(_,pad)=>pad(0,0,0,.43,2.25,.43))
   make('wire'+s,'wire'+s,tube=>tube(.5,1,.139))
 }
}
function equipment(spec){
 const both=name=>[name+'1',name+'-1']
 const aliases={bench:['bench','bar'],dbBench:[...both('db'),'bench'],db:both('db'),pull:['pull','seat'],
   grip:both('grip'),wire:both('wire'),oneGrip:['grip1'],oneWire:['wire1'],single:['db1'],fly:both('wire'),back:['bench']}
 return spec.split('+').flatMap(a=>aliases[a]??[a]).filter(Boolean)
}
const cams={}
for(const sex of Object.keys(data)){
 const nodes=data[sex],poses=bake(nodes)
 const keys=Object.keys(poses['FIG.001'][0])
 for(const system of ['Muscles','Skeleton']){
   const doc=await io.read('output/models/'+sex+'/'+system+'.glb'),root=doc.getRoot(),scene=root.listScenes()[0],buf=root.listBuffers()[0]
   const acc=(type,array)=>doc.createAccessor().setType(type).setArray(array).setBuffer(buf)
   const original=root.listNodes()
   const joints=Object.fromEntries(keys.map(key=>[key,doc.createNode('rig:'+key)]))
   const rig=doc.createNode('kinematics')
   scene.addChild(rig)
   const skin=doc.createSkin().setSkeleton(rig)
   for(const j of Object.values(joints)){rig.addChild(j);skin.addJoint(j)}
   skin.setInverseBindMatrices(acc('MAT4',new Float32Array(keys.flatMap(()=>Array.from(mat4.create())))))
   let skinned=0
   for(const node of original){
     const id=node.getExtras().node,{zh,center:[cx,y]}=nodes[id],s=cx<0?-1:1
     const type=group(id,zh,Math.abs(cx),y),label=sides(type,s)
     if(system==='Skeleton'||type==='neck'||type==='foot'){
       if(system==='Skeleton' && !['neck','hand','finger','tip','foot'].includes(type)){
         // Deflate rigid body/limb bones slightly inward along their surface normals + radial axis
         // so curved ribs, scapulae, iliac crests, and long-bone shafts stay safely inside muscle fascia
         // even under peak flexion LBS compression, while preserving joint lengths and silhouettes.
         const bMesh=node.getMesh().clone()
         transformMesh(bMesh,node.getMatrix())
         node.setMesh(bMesh).setScale([1,1,1])
         const bPrim=bMesh.listPrimitives()[0],bPos=bPrim.getAttribute('POSITION'),bNrm=bPrim.getAttribute('NORMAL'),bN=bPos.getCount()
         let bx=0,by=0,bz=0
         const bp=[0,0,0],bn=[0,0,0]
         for(let i=0;i<bN;i++){bPos.getElement(i,bp);bx+=bp[0];by+=bp[1];bz+=bp[2]}
         bx/=Math.max(1,bN);by/=Math.max(1,bN);bz/=Math.max(1,bN)
         let bAvgDot=0
         if(bNrm){
           for(let i=0;i<bN;i++){bPos.getElement(i,bp);bNrm.getElement(i,bn);bAvgDot+=(bp[0]-bx)*bn[0]+(bp[1]-by)*bn[1]+(bp[2]-bz)*bn[2]}
         }
         const bSign=bAvgDot>=0?1:-1
         const isVerticalLong=['arm','fore','leg','calf'].includes(type)
         const radial=isVerticalLong?0.88:0.95
         const axial=isVerticalLong?0.985:0.96
         const inset=isVerticalLong?0.12:0.18
         for(let i=0;i<bN;i++){
           bPos.getElement(i,bp)
           let nx=bx+(bp[0]-bx)*radial
           let ny=by+(bp[1]-by)*axial
           let nz=bz+(bp[2]-bz)*radial
           if(bNrm){
             bNrm.getElement(i,bn)
             nx-=bSign*bn[0]*inset; ny-=bSign*bn[1]*inset; nz-=bSign*bn[2]*inset
           }
           bPos.setElement(i,[nx,ny,nz])
         }
       }
       joints[label].addChild(node);continue
     }
     const mesh=node.getMesh().clone()
     transformMesh(mesh,node.getMatrix())
     node.setMesh(mesh).setScale([1,1,1])
     const prim=mesh.listPrimitives()[0],pos=prim.getAttribute('POSITION'),nrm=prim.getAttribute('NORMAL'),N=pos.getCount()
     const idx=new Uint8Array(N*4),weights=new Float32Array(N*4)
     const landmarks=[279,280,286,450,451,457].map(i=>nodes[i].center)
     const [shL,elL,wrL,hiL,knL,anL]=landmarks
     const segAxis=(a,b,py)=>{
       const t=Math.max(0,Math.min(1,(py-a[1])/(b[1]-a[1]||1)))
       return [s*(a[0]+(b[0]-a[0])*t),py,a[2]+(b[2]-a[2])*t]
     }
     const boneCore=(py)=>{
       if(type==='arm')return segAxis(shL,elL,py)
       if(type==='fore'||type==='hand')return segAxis(elL,wrL,py)
       if(type==='leg')return segAxis(hiL,knL,py)
       if(type==='calf')return segAxis(knL,anL,py)
       return [0,py,-2.5]
     }
     const mp=[0,0,0]
     for(let i=0;i<N;i++){
       const [x,y,z]=pos.getElement(i,mp)
       const entries=blend(type,zh,Math.abs(x),y,z,...landmarks)
       let maxW=0
       entries.forEach(([name,w],k)=>{
         idx[4*i+k]=keys.indexOf(sides(name,s));weights[4*i+k]=w
         if(w>maxW)maxW=w
       })
       // Push cross-joint skinned vertices radially AWAY from the bone axis (never into the bone)
       // to counteract LBS radial collapse during deep flexion/extension.
       const blendFactor=4*maxW*(1-maxW)
       if(blendFactor>0.02){
         const [cx,cy,cz]=boneCore(y)
         const dx=x-cx, dz=z-cz
         const r=Math.hypot(dx,dz)
         if(r>0.4){
           const loft=0.28*blendFactor
           pos.setElement(i,[x+(dx/r)*loft,y,z+(dz/r)*loft])
         }
       }
     }
     if(idx.every((v,i)=>v===idx[i%4]) && weights.every((w,i)=>w===weights[i%4]) && weights.includes(1)){
       joints[keys[idx[weights.indexOf(1)]]].addChild(node);continue
     }
     prim.setAttribute('JOINTS_0',acc('VEC4',idx)).setAttribute('WEIGHTS_0',acc('VEC4',weights))
     node.setSkin(skin);skinned++
   }
   if(system==='Muscles')gear(doc,scene,joints,acc)
   const rest=Object.fromEntries(keys.map(k=>[k,{rotation:[0,0,0,1],translation:[0,0,0],scale:[1,1,1]}]))
   for(const [name,frames] of Object.entries({...poses,REST:[rest,rest]})){
     const anim=doc.createAnimation(name)
     const ends=acc("SCALAR",new Float32Array([0,4]))
     const time=acc('SCALAR',new Float32Array(frames.map((_,i)=>4*i/(frames.length-1))))
     for(const key of keys)for(const path of (key.startsWith('wire')?['rotation','translation','scale']:['rotation','translation'])){
       const prop=/^(wire|pad|db|grip|bar|brace|seat|bench|roller|sled|mat|flat|step|support|cuff)/.test(key)
       if(prop){
         if(system==='Skeleton')continue
         const mask=equipment(clips[Number(name.slice(-3))]?.[7]??'')
         if(!joints[key].listChildren().some(n=>mask.includes(n.getName().slice(5))))continue
       }
       const samples=frames.map(m=>m[key][path])
       const fixed=samples.every(value=>value.every((x,i)=>Math.abs(x-samples[0][i])<1e-7))
       const values=acc(path==='rotation'?'VEC4':'VEC3',new Float32Array(fixed?[...samples[0],...samples[0]]:samples.flat()))
       const sampler=doc.createAnimationSampler().setInput(fixed?ends:time).setOutput(values).setInterpolation('LINEAR')
       anim.addSampler(sampler).addChannel(doc.createAnimationChannel().setSampler(sampler).setTargetNode(joints[key]).setTargetPath(path))
     }
   }
   await doc.transform(prune({keepLeaves:true}),draco({method:'edgebreaker',quantizePosition:14,quantizeNormal:9,quantizeTexcoord:11,quantizeGeneric:12}))
   const path='rig/'+sex+'/'+system+'.glb'
   for(const dir of ['output/',asset])await mkdir(dir+'rig/'+sex,{recursive:true})
   await io.write('output/'+path,doc)
   const test=await io.read('output/'+path)
   const names=test.getRoot().listNodes().map(n=>n.getName())
   assert(original.every(n=>names.includes(n.getName())))
   assert.equal(test.getRoot().listAnimations().length,Object.keys(clips).length+1)
   console.log(path,skinned,'skinned', (await stat('output/'+path)).size,'bytes')
   // Full detail is retained for offline inspection. Playback uses the batched derivative.
 }
}
for(const [i,[name,x,y,z,yaw,pitch,size,prop]] of Object.entries(clips))cams[fig(i)]={name,x,y,z,yaw,pitch,size,prop:equipment(prop).join('+')}
for(const dir of ['output/',asset])await writeFile(dir+'rig/motions.json',JSON.stringify(cams))
