// Rank candidate azimuths by visible area of both roles using the Android camera.
// The reference grid matches the default 720x580 stage at half resolution.
import {NodeIO} from '@gltf-transform/core'
import {ALL_EXTENSIONS} from '@gltf-transform/extensions'
import codec from 'draco3dgltf'
import {readFile,writeFile,copyFile} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({'draco3d.decoder':await codec.createDecoderModule()})
const read=async name=>JSON.parse(await readFile('output/'+name+'.json','utf8'))
const library=await read('exercises_v1'), nodes=(await read('anatomy_nodes')).nodes
const cameras={}, audit=[]
const w=360,h=290,scale=(h/2)/Math.tan(Math.PI/10)

function project(meshes,angle,[cx,cy,cz],hidden) {
 const depth=new Float32Array(w*h),node=new Int32Array(w*h).fill(-1)
 const co=Math.cos(angle*Math.PI/180),si=Math.sin(angle*Math.PI/180)
 for(const {mirror,id,pos,idx,min,max} of meshes){
   if(hidden.has(id)||min>cy+26||max<cy-26)continue
   const px=new Float32Array(pos.length)
   for(let i=0;i<pos.length;i+=3){
     const dx=pos[i]*mirror-cx,dz=pos[i+2]-cz,inv=1/(48-si*dx-co*dz)
     px[i]=w/2+(dx*co-dz*si)*scale*inv
     px[i+1]=h/2+(cy-pos[i+1])*scale*inv
     px[i+2]=inv
   }
   for(let i=0;i<idx.length;i+=3){
     const a=idx[i]*3,b=idx[i+1]*3,c=idx[i+2]*3
     const x=px[a],y=px[a+1],u=px[b]-x,v=px[b+1]-y,s=px[c]-x,t=px[c+1]-y,d=u*t-s*v
     if(Math.abs(d)<.001)continue
     const xmin=Math.max(0,Math.ceil(x+Math.min(0,u,s))),xmax=Math.min(w-1,x+Math.max(0,u,s))
     const ymin=Math.max(0,Math.ceil(y+Math.min(0,v,t))),ymax=Math.min(h-1,y+Math.max(0,v,t))
     for(let j=ymin;j<=ymax;j++)for(let k=xmin;k<=xmax;k++){
       const m=((k-x)*t-(j-y)*s)/d,n=((j-y)*u-(k-x)*v)/d
       if(m<0||n<0||m+n>1)continue
       const l=1-m-n,r=j*w+k,dep=l*px[a+2]+m*px[b+2]+n*px[c+2]
       if(dep<=depth[r])continue
       depth[r]=dep;node[r]=id
     }
   }
 }

 const counts=new Int32Array(4096)
 for(const id of node)if(id>=0)counts[id]++
 return counts
}

for(const sex of ['Male','Female']){
 const anatomy=nodes[sex], meshes=[], cache=new Map()
 cameras[sex]={}
 for(const system of ['Skeleton','Muscles']){
   const doc=await io.read('output/models/'+sex+'/'+system+'.glb')
   for(const n of doc.getRoot().listNodes()){
     const p=n.getMesh().listPrimitives()[0],a=p.getAttribute('POSITION')
     meshes.push({mirror:n.getScale()[0],id:n.getExtras().node,pos:a.getArray(),idx:p.getIndices().getArray(),
       min:a.getMin([])[1],max:a.getMax([])[1]})
   }
 }
 for(const e of library){
   const b=e.roles[sex]
   const entry=cameras[sex][e.fig]={}
   for(const mode of ['normal','compare']){
     const compare=mode==='compare',ids=compare?[...b.prime,...b.compensation]:b.prime
     const center=[0,1,2].map(i=>ids.reduce((s,id)=>s+anatomy[id].center[i],0)/ids.length)
     const fadeNames=new Set()
     if(ids.some(id=>anatomy[id].zh==='腹直肌'))fadeNames.add('腹直肌鞘')
     if(compare && b.compensation.some(id=>anatomy[id].zh==='腰大肌')){
       for(const name of ['腹直肌鞘','腹外斜肌','腹内斜肌','腹横肌','腹股沟韧带'])fadeNames.add(name)
     }
     const hidden=new Set(Object.keys(anatomy).map(Number).filter(id=>fadeNames.has(anatomy[id].zh)&&!ids.includes(id)))
     const candidates=[0,180,45,75,90,105,135,25,155].map(angle=>{
       const key=[angle,...center,...hidden].join(',')
       if(!cache.has(key))cache.set(key,project(meshes,angle,center,hidden))
       const counts=cache.get(key)
       const area=group=>group.reduce((s,id)=>s+counts[id],0)
       const prime=area(b.prime),comp=compare?area(b.compensation):null
       const score=(compare?Math.sqrt(prime*comp)*Math.min(1,prime/300,comp/180):prime)*
          (angle===0||angle===180?1.18:1)
       return {angle,prime,comp,score}
     })
     // Shoulder elevation is hard to distinguish in a head-on chest view.
     const chest=compare&&['杠铃卧推','上斜哑铃卧推','蝴蝶机夹胸'].includes(e.zh)
     const best=chest ? candidates.find(c=>c.angle===75) : candidates.sort((a,b)=>b.score-a.score)[0]
     if(!best.prime || (compare && !best.comp))throw Error('Invisible role '+sex+' '+e.fig+' '+mode)
     entry[mode]={yaw:best.angle,fade:[...hidden]}
     audit.push({sex,fig:e.fig,name:e.zh,mode,yaw:best.angle,prime:best.prime,comp:best.comp})
     if(best.prime<100||compare&&best.comp<80)console.log(audit.at(-1))
   }
 }
 console.log(sex,cache.size,'projections')
}
await writeFile('output/visibility.json',JSON.stringify(audit,null,2))
await writeFile('output/cameras.json',JSON.stringify(cameras))
await copyFile('output/cameras.json','../android/app/src/main/assets/cameras.json')
