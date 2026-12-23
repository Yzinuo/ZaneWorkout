import {NodeIO} from '@gltf-transform/core'
import {ALL_EXTENSIONS} from '@gltf-transform/extensions'
import codec from 'draco3dgltf'
import {vec3,quat} from 'gl-matrix'
import {readFile,writeFile} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
import assert from 'node:assert/strict'
import {sample,at,clips,fig} from './poses.mjs'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({'draco3d.decoder':await codec.createDecoderModule()})
const data=JSON.parse(await readFile('output/anatomy_nodes.json')).nodes
const cams=JSON.parse(await readFile('output/rig/motions.json'))
assert.deepEqual(Object.keys(cams),Object.keys(clips).map(fig))
const report=[]
const exercises=JSON.parse(await readFile('output/exercises_v1.json'))
assert.deepEqual(Object.keys(cams),exercises.map(e=>e.fig))
assert.deepEqual(cams,JSON.parse(await readFile('../android/app/src/main/assets/rig/motions.json')))
for(const [sex,nodes] of Object.entries(data)){
 const names=new Set()
 for(const system of ['Muscles','Skeleton']){
   const path='rig/'+sex+'/'+system+'.glb'
   const file=await readFile('output/'+path)
   const lod=await readFile('output/playback/'+sex+'/'+system+'.glb')
   assert(lod.equals(await readFile('../android/app/src/main/assets/'+path)))
   const root=(await io.readBinary(file)).getRoot()
   const anims=root.listAnimations()
   assert.equal(anims.length,Object.keys(clips).length+1)
   const item={sex,system,bytes:file.length,skinned:0,vertices:0,clips:anims.length-1}
   const mobile=(await io.readBinary(lod)).getRoot()
   const ms=mobile.listNodes().filter(n=>n.getMesh())
   item.mobileBytes=lod.length
   item.mobileDraws=ms.length
   item.paletteMatrices=ms.reduce((sum,n)=>sum+(n.getSkin()?.listJoints().length??0),0)
   if(system==='Muscles')assert(item.paletteMatrices<ms.length*5)
   for(const clip of mobile.listAnimations()){
     const spec=cams[clip.getName()]
     if(!spec)continue
     const bound=new Set(clip.listChannels().map(c=>c.getTargetNode()))
     for(const n of ms){
       if(n.getSkin())for(const j of n.getSkin().listJoints())assert(bound.has(j))
       else if(!n.getName().startsWith('prop:'))assert(bound.has(n.getParentNode()))
     }
     if(system==='Muscles')for(const prop of spec.prop.split('+').filter(Boolean)){
       const objects=ms.filter(n=>n.getName()==='prop:'+prop)
       assert(objects.length,clip.getName()+' missing '+prop)
       for(const n of objects)assert(bound.has(n.getParentNode()),clip.getName()+' untracked '+prop)
     }
   }
   assert.deepEqual(mobile.listAnimations().map(a=>a.getName()),anims.map(a=>a.getName()))
   const ids=ms.flatMap(n=>n.getExtras().members??[n.getExtras().node]).filter(x=>x!=null)
   assert.equal(ids.length,new Set(ids).size)
   for(const n of ms){
     if(n.getName().startsWith('prop:'))continue
     if(system==='Skeleton'){
       assert(n.getParentNode().getName().startsWith('rig:'))
       assert(!n.getSkin())
       continue
     }
     const size=n.getSkin().listJoints().length
     for(const p of n.getMesh().listPrimitives()){
       const w=p.getAttribute('WEIGHTS_0'),j=p.getAttribute('JOINTS_0')
       for(let i=0;i<w.getCount();i++){
          assert(j.getElement(i,[]).every(id=>id>=0&&id<size))
          assert(Math.abs(w.getElement(i,[]).reduce((a,b)=>a+b,0)-1)<.002)
       }
     }
   }
   if(system==='Muscles')for(const e of exercises.filter(e=>cams[e.fig])){
     assert.equal(e.zh,cams[e.fig].name)
     for(const r of ['prime','synergist','stabilizer','compensation'])
       for(const id of e.roles[sex][r])assert(ms.some(n=>n.getExtras().node===id))
   }
   root.listScenes()[0].traverse(n=>{
     if(!n.getMesh()||n.getName().startsWith('prop:'))return
     const id=n.getExtras().node
     assert.equal(n.getName(),nodes[id].zh+' #'+id)
     assert(ids.includes(id))
     assert(!names.has(id));names.add(id)
     if(!n.getSkin())return
     item.skinned++
     const count=n.getSkin().listJoints().length
     for(const p of n.getMesh().listPrimitives()){
       const w=p.getAttribute('WEIGHTS_0'),j=p.getAttribute('JOINTS_0')
       assert.equal(w.getCount(),p.getAttribute('POSITION').getCount())
       item.vertices+=w.getCount()
       for(let i=0;i<w.getCount();i++){
         const weights=w.getElement(i,[])
         assert(Math.abs(weights.reduce((a,b)=>a+b,0)-1)<.002)
         assert(weights.every(x=>x>=0&&x<=1))
         assert(j.getElement(i,[]).every(i=>Number.isInteger(i)&&i>=0&&i<count))
       }
     }
   })
   if(system==='Muscles')assert(item.skinned>100)
   for(const i of Object.keys(clips).map(Number)){
     const channels=anims.find(a=>a.getName()===fig(i)).listChannels()
     const shipped=mobile.listAnimations().find(a=>a.getName()===fig(i)).listChannels()
     assert.equal(shipped.length,channels.length)
     const poses=[0,1,0].map(t=>sample(i,t,nodes).m)

     for(const c of channels){
       const j=c.getTargetNode().getName().slice(4),path=c.getTargetPath()
       const acc=c.getSampler().getOutput()
       const match=shipped.find(s=>s.getTargetNode().getName()===c.getTargetNode().getName() && s.getTargetPath()===path)
       assert(match)
       assert.deepEqual(match.getSampler().getOutput().getArray(),acc.getArray())
       assert.deepEqual(match.getSampler().getInput().getArray(),c.getSampler().getInput().getArray())
       const N=acc.getCount()
       assert.equal(c.getSampler().getInput().getScalar(N-1),4)
       for(const [n,index] of [0,(N-1)/2,N-1].entries()){
         const p=acc.getElement(Math.round(index),[]),expected=poses[n][j][path]
         assert(path==='rotation'?Math.abs(quat.dot(p,expected))>.9999:vec3.distance(p,expected)<.001)
       }
     }
     // Verify actual motion at the distal joint in each clip.
     const [joint,id]=[22,23,24,25,31,32].includes(i)?['calf1',457]:
       [3,6,9,20,21,30,38,39,40].includes(i)?['trunk',279]:
       [26,27].includes(i)?['foot1',466]:[28,29].includes(i)?['pelvis',450]:['fore1',286]
     const travel=vec3.distance(...poses.slice(0,2).map(m=>at(m[joint],nodes[id].center)))
     assert(travel>([26,27].includes(i)?2:i===38?5:6),fig(i)+' travel '+travel)
   }
   console.log(item)
   report.push(item)
 }
 assert.equal(names.size,Object.keys(nodes).length)
}
await writeFile('output/rig-check.json',JSON.stringify(report,null,2))