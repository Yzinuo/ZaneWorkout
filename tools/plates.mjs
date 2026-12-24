// Orthographic plates from original anatomy geometry. Z-buffer before applying exercise inks.
import {NodeIO} from '@gltf-transform/core'
import {fileURLToPath} from 'node:url'
import {readFile,mkdir} from 'node:fs/promises'
import sharp from 'sharp'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const library=JSON.parse(await readFile('output/exercises_v1.json','utf8'))
const anatomy=JSON.parse(await readFile('output/anatomy_nodes.json','utf8')).nodes.Male
const out='../android/feature-atlas/src/main/res/drawable-nodpi'
const bodyOut='../android/core-designsystem/src/main/res/drawable-nodpi'
await mkdir(out,{recursive:true})
await mkdir(bodyOut,{recursive:true})
const meshes=[]
for(const system of ['Skeleton','Muscles']){
 const doc=await new NodeIO().read('../CompleteAnatomy/Male/'+system+'.glb')
 for(const n of doc.getRoot().listNodes()){
   const p=n.getMesh().listPrimitives()[0]
   meshes.push([n.getScale()[0],n.getExtras().node,p.getAttribute('POSITION').getArray(),p.getAttribute('NORMAL').getArray(),p.getIndices().getArray()])
 }
}
const w=1440,h=3420,scale=44
function project(yawDeg,peel=false){
 const rad=yawDeg*Math.PI/180,cosY=Math.cos(rad),sinY=Math.sin(rad)
 const z=new Float32Array(w*h).fill(-1000),node=new Int32Array(w*h).fill(-1),light=new Float32Array(w*h)
 for(const [mirror,id,pos,nor,idx] of meshes){
   if(peel&&anatomy[id].zh==='腹直肌鞘')continue
   const px=new Float32Array(pos.length),nl=new Float32Array(pos.length/3)
   for(let i=0;i<pos.length;i+=3){
     const vx=pos[i]*mirror,vy=pos[i+1],vz=pos[i+2]
     const rx=vx*cosY+vz*sinY,rz=-vx*sinY+vz*cosY
     const nx=nor[i]*mirror,ny=nor[i+1],nz=nor[i+2]
     const rnx=nx*cosY+nz*sinY,rnz=-nx*sinY+nz*cosY
     px[i]=w/2+rx*scale;px[i+1]=(24-vy)*scale;px[i+2]=rz
     nl[i/3]=Math.min(1,Math.max(0,Math.abs(.70*rnz+.52*ny-.44*rnx)))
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
       if(dep<=z[r])continue
       z[r]=dep;node[r]=id;light[r]=l*nl[a/3]+m*nl[b/3]+n*nl[c/3]
     }
   }
 }
 return {node,light}
}
const views={
  front:project(0),
  back:project(180),
  frontR:project(28),
  frontL:project(-28),
  backR:project(152),
  backL:project(-152),
  frontPeel:project(0,true)
}
const viewMap={
  'FIG.001':'back','FIG.002':'front','FIG.003':'backR','FIG.004':'frontR','FIG.005':'frontL',
  'FIG.006':'frontR','FIG.007':'frontL','FIG.008':'front','FIG.009':'backR','FIG.010':'back',
  'FIG.011':'backL','FIG.012':'backR','FIG.013':'backL','FIG.014':'frontR','FIG.015':'front',
  'FIG.016':'frontL','FIG.017':'backR','FIG.018':'back','FIG.019':'backL','FIG.020':'frontR',
  'FIG.021':'front','FIG.022':'frontL','FIG.023':'front','FIG.024':'back','FIG.025':'backR',
  'FIG.026':'back','FIG.027':'backL','FIG.028':'back','FIG.029':'backL','FIG.030':'backR',
  'FIG.031':'backL','FIG.032':'back','FIG.033':'front','FIG.034':'frontR','FIG.035':'frontL',
  'FIG.036':'back','FIG.037':'backR','FIG.038':'frontPeel','FIG.039':'frontPeel','FIG.040':'frontR'
}
const wideFigs=new Set(['FIG.003','FIG.020','FIG.021','FIG.022','FIG.024','FIG.025','FIG.028','FIG.029','FIG.030','FIG.031'])
function smoothstep(t){const c=Math.max(0,Math.min(1,t));return c*c*(3-2*c)}
for(const e of library){
 const roles=e.roles.Male
 const primeSet=new Set(roles.prime),synSet=new Set(roles.synergist),stabSet=new Set(roles.stabilizer)
 const first=anatomy[roles.prime[0]]
 const viewKey=viewMap[e.fig] || (first.zh==='腹直肌'?'frontPeel':'front')
 const {node,light}=views[viewKey]
 const size=wideFigs.has(e.fig)?1200:1040
 const yShift=wideFigs.has(e.fig)?20:0
 const top=Math.max(0,Math.min(h-size,Math.round((24-first.center[1])*scale-size/2+yShift)))
 const left=Math.round((w-size)/2)
 const buf=Buffer.alloc(size*size*4)
 const margin=size*0.13
 for(let y=0;y<size;y++)for(let x=0;x<size;x++){
   const gx=x+left,gy=y+top
   const p=gy*w+gx,id=node[p],i=(y*size+x)*4
   if(id<0)continue
   const edge=gx>0&&gx<w-1&&gy>0&&gy<h-1&&(node[p+1]!=id||node[p-1]!=id||node[p+w]!=id||node[p-w]!=id)
   const intensity=edge?.36:.50+.56*light[p]
   let rgb
   if(primeSet.has(id))rgb=[178,56,44]
   else if(synSet.has(id))rgb=[194,122,42]
   else if(stabSet.has(id))rgb=[58,108,112]
   else if(anatomy[id].system==='Skeleton')rgb=[132,119,101]
   else rgb=[212,203,187]
   const fx=Math.min(x,size-1-x)/margin,fy=Math.min(y,size-1-y)/margin
   const alpha=smoothstep(Math.min(fx,fy,1))
   for(let c=0;c<3;c++)buf[i+c]=Math.min(255,Math.round(rgb[c]*intensity))
   buf[i+3]=Math.round(255*alpha)
 }
 await sharp(buf,{raw:{width:size,height:size,channels:4}}).resize(240).webp({quality:90}).toFile(out+'/plate_'+e.fig.slice(4)+'.webp')
}
console.log('Generated 40 multi-angle tri-pigment plates')

// Zero-GPU full-body silhouette + 7 region masks for live Today anatomy map.
let minX=w,maxX=0,minY=h,maxY=0
for(const key of ['front','back']){
 const {node}=views[key]
 for(let y=0;y<h;y++)for(let x=0;x<w;x++){
   if(node[y*w+x]>=0){
     if(x<minX)minX=x;if(x>maxX)maxX=x;if(y<minY)minY=y;if(y>maxY)maxY=y
   }
 }
}
const pad=24
minX=Math.max(0,minX-pad);maxX=Math.min(w-1,maxX+pad)
minY=Math.max(0,minY-pad);maxY=Math.min(h-1,maxY+pad)
const bw=maxX-minX+1,bh=maxY-minY+1
const targetW=160,targetH=Math.round(bh*targetW/bw)
async function emitMask(viewKey,filename,predicate,isBase=false){
 const {node,light}=views[viewKey]
 const buf=Buffer.alloc(bw*bh*4)
 let hit=0
 for(let y=0;y<bh;y++)for(let x=0;x<bw;x++){
   const gx=x+minX,gy=y+minY,p=gy*w+gx,id=node[p],i=(y*bw+x)*4
   if(id<0||!predicate(id))continue
   hit++
   const edge=gx>0&&gx<w-1&&gy>0&&gy<h-1&&(node[p+1]!=id||node[p-1]!=id||node[p+w]!=id||node[p-w]!=id)
   const alpha=isBase?(edge?.92:.52+.40*light[p]):(edge?1.0:.74+.26*light[p])
   buf[i]=255;buf[i+1]=255;buf[i+2]=255
   buf[i+3]=Math.min(255,Math.round(255*alpha))
 }
 await sharp(buf,{raw:{width:bw,height:bh,channels:4}}).resize(targetW,targetH).webp({quality:88}).toFile(bodyOut+'/'+filename)
 return hit
}
await emitMask('front','body_front.webp',()=>true,true)
await emitMask('back','body_back.webp',()=>true,true)
const regionKeyMap={'胸':'chest','背':'back','肩':'shoulder','腿':'leg','臀':'glute','手臂':'arm','核心':'core'}
const regionIds={}
for(const e of library){
 const rk=regionKeyMap[e.region]
 if(!rk)continue
 if(!regionIds[rk])regionIds[rk]=new Set()
 for(const id of e.roles.Male.prime)regionIds[rk].add(id)
}
for(const [rk,ids] of Object.entries(regionIds)){
 const fView=rk==='core'?'frontPeel':'front'
 const fHit=await emitMask(fView,`body_mask_${rk}_front.webp`,id=>ids.has(id))
 const bHit=await emitMask('back',`body_mask_${rk}_back.webp`,id=>ids.has(id))
 console.log(`body_mask_${rk}: front=${fHit} back=${bHit}`)
}
