// Playback LOD. Keep individually selectable role meshes and batch the rest by texture.
import {NodeIO} from '@gltf-transform/core'
import {ALL_EXTENSIONS} from '@gltf-transform/extensions'
import {transformMesh,draco,prune,simplifyPrimitive,joinPrimitives} from '@gltf-transform/functions'
import {MeshoptSimplifier} from 'meshoptimizer'
import codec from 'draco3dgltf'
import assert from 'node:assert/strict'
import {copyFile,stat,readFile,mkdir} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
await MeshoptSimplifier.ready
const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({
 'draco3d.encoder':await codec.createEncoderModule(),'draco3d.decoder':await codec.createDecoderModule()
})
const asset='../android/app/src/main/assets/'
const exercises=JSON.parse(await readFile('output/exercises_v1.json'))
const cams=JSON.parse(await readFile('output/rig/motions.json'))
for(const sex of ['Male','Female']){
 const keep=new Set(exercises.filter(e=>cams[e.fig]).flatMap(e=>['prime','synergist','stabilizer','compensation'].flatMap(k=>e.roles[sex][k])))
 for(const system of ['Muscles','Skeleton']){
   const path='rig/'+sex+'/'+system+'.glb'
   const doc=await io.read('output/'+path),root=doc.getRoot(),scene=root.listScenes()[0]
   const acc=array=>doc.createAccessor().setBuffer(root.listBuffers()[0]).setArray(array).setType('VEC4')

   const bones=system==='Skeleton'
   const skin=root.listSkins()[0]
   const groups=new Map()
   for(const n of root.listNodes()){
     if(!n.getMesh()||n.getName().startsWith('prop:'))continue
     const id=n.getExtras().node
     const mesh=n.getMesh().clone()
     transformMesh(mesh,n.getMatrix())
     n.setMesh(mesh).setScale([1,1,1])
     const p=mesh.listPrimitives()[0]
     if(!bones && !n.getSkin()){
       const idx=skin.listJoints().indexOf(n.getParentNode())
       assert(idx>=0)
       const size=p.getAttribute('POSITION').getCount()*4
       const j=new Uint8Array(size),w=new Float32Array(size)
       for(let i=0;i<size;i+=4){j[i]=idx;w[i]=1}
       p.setAttribute('JOINTS_0',acc(j)).setAttribute('WEIGHTS_0',acc(w))
       scene.addChild(n);n.setSkin(skin)
     }
     const active=keep.has(id)||/斜方肌|腹直肌鞘|腹外斜肌|胸锁乳突肌/.test(n.getName())
     // Keep joint surfaces with their rigid parent; these need no vertex skinning.
     const shell=/顶骨|额骨|枕骨|颅顶腱膜|枕额肌|枕肌|颞顶肌/.test(n.getName())
     const detail=active||/三角肌|肱骨|肩胛骨/.test(n.getName())
     const thinSheet=/胸大肌|背阔肌|斜方肌|腹外斜肌|三角肌|缝匠肌|阔筋膜张肌|臀大肌/.test(n.getName())
     if(!active)p.getMaterial().setAlphaMode('OPAQUE')
     if(!bones && !active && !shell && !thinSheet)p.getMaterial().setDoubleSided(false)
     const bgRatio=bones?.075:.24
     const bgError=bones?.021:.006
     simplifyPrimitive(p,{simplifier:MeshoptSimplifier,ratio:shell?.82:detail?.32:bgRatio,error:shell?.0007:detail?.004:bgError})
     if(active)continue
     const tex=bones?n.getParentNode():p.getMaterial().getBaseColorTexture()
     if(!groups.has(tex))groups.set(tex,[])
     groups.get(tex).push({n,p,id})
   }
   let i=0
   for(const arr of groups.values()){
     const mat=arr[0].p.getMaterial().clone()
     if(bones)mat.setBaseColorTexture(null)
     const parts=arr.map(({p})=>{
       if(bones)p.setAttribute('TEXCOORD_0',null)
       return p.setMaterial(mat)
     })
     const combined=joinPrimitives(parts,{skipValidation:true})
     const parent=bones?arr[0].n.getParentNode():scene
     const group=doc.createNode('batch:'+system+':'+i++).setExtras({members:arr.map(r=>r.id)})
       .setMesh(doc.createMesh().addPrimitive(combined))
     if(!bones)group.setSkin(skin)
     parent.addChild(group)
     for(const {n} of arr)n.dispose()
   }
   // Split the palette by joint subset. The GPU only needs ~2–4 matrices
   // for most muscles. Share identical subsets across renderables.
   const palettes=new Map()
   if(!bones)for(const node of root.listNodes().filter(n=>n.getSkin())){
     const p=node.getMesh().listPrimitives()[0]
     const j=p.getAttribute('JOINTS_0'),w=p.getAttribute('WEIGHTS_0').getArray()
     const old=j.getArray()
     const used=[...new Set(old.filter((_,i)=>w[i]>0))].sort((a,b)=>a-b)
     const key=used.join(',')
     if(!palettes.has(key)){
       const local=doc.createSkin().setSkeleton(skin.getSkeleton())
       const matrices=used.flatMap(i=>{
         local.addJoint(skin.listJoints()[i])
         return skin.getInverseBindMatrices().getElement(i,[])
       })
       local.setInverseBindMatrices(doc.createAccessor().setBuffer(root.listBuffers()[0])
         .setType('MAT4').setArray(new Float32Array(matrices)))
       palettes.set(key,local)
     }
     const remap=new Uint8Array(256)
     used.forEach((id,k)=>remap[id]=k)
     p.setAttribute('JOINTS_0',acc(old.map(id=>remap[id])))
     node.setSkin(palettes.get(key))
   }
   await doc.transform(prune({keepLeaves:true}),draco({method:'edgebreaker',quantizePosition:14,quantizeNormal:9,quantizeTexcoord:11,quantizeGeneric:12}))
   await mkdir('output/playback/'+sex,{recursive:true})
   const out='output/playback/'+sex+'/'+system+'.glb'
   await io.write(out,doc)
   const test=await io.read(out)
   const ns=test.getRoot().listNodes().filter(n=>n.getMesh())
   const ids=ns.flatMap(n=>n.getExtras().members??[n.getExtras().node]).filter(x=>x!=null)
   assert.equal(new Set(ids).size,system==='Skeleton'?642:sex==='Male'?628:624)
   if(system==='Muscles')for(const id of keep)assert(ns.some(n=>n.getExtras().node===id))
   console.log(path,ns.length,'draws', (await stat(out)).size,'bytes')
   await copyFile(out,asset+path)
 }
}