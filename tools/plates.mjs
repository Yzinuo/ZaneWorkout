// Orthographic plates from original anatomy geometry. Z-buffer before applying exercise inks.
import {NodeIO} from '@gltf-transform/core'
import {fileURLToPath} from 'node:url'
import {readFile,mkdir} from 'node:fs/promises'
import sharp from 'sharp'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const library=JSON.parse(await readFile('output/exercises_v1.json','utf8'))
const anatomy=JSON.parse(await readFile('output/anatomy_nodes.json','utf8')).nodes.Male
const out='../android/feature-atlas/src/main/res/drawable-nodpi'
await mkdir(out,{recursive:true})
const meshes=[]
for(const system of ['Skeleton','Muscles']){
 const doc=await new NodeIO().read('../CompleteAnatomy/Male/'+system+'.glb')
 for(const n of doc.getRoot().listNodes()){
   const p=n.getMesh().listPrimitives()[0]
   meshes.push([n.getScale()[0],n.getExtras().node,p.getAttribute('POSITION').getArray(),p.getAttribute('NORMAL').getArray(),p.getIndices().getArray()])
 }
}
const w=1320,h=3420,scale=44
function project(sign,peel=false){
 const z=new Float32Array(w*h).fill(-1000),node=new Int32Array(w*h).fill(-1),light=new Float32Array(w*h)
 for(const [mirror,id,pos,nor,idx] of meshes){
   if(peel&&anatomy[id].zh==='腹直肌鞘')continue
   const px=new Float32Array(pos.length),nl=new Float32Array(pos.length/3)
   for(let i=0;i<pos.length;i+=3){
     px[i]=w/2+pos[i]*mirror*sign*scale;px[i+1]=(24-pos[i+1])*scale;px[i+2]=pos[i+2]*sign
     nl[i/3]=Math.abs(.72*sign*nor[i+2]+.51*nor[i+1]-.40*mirror*sign*nor[i])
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
const faces=[project(1),project(-1),project(1,true)]
for(const e of library){
 const ids=e.roles.Male.prime,first=anatomy[ids[0]],back=/背阔|斜方|菱形|臀|半腱|半膜|股二头|腓肠|冈下|三头肌|肩胛冈|比目鱼/.test(first.zh)
 const {node,light}=faces[first.zh==='腹直肌'?2:Number(back)]
 const size=1000,top=Math.max(0,Math.min(h-size,Math.round((24-first.center[1])*scale-size/2)))
 const buf=Buffer.alloc(size*size*4)
 for(let y=0;y<size;y++)for(let x=0;x<size;x++){
   const p=(y+top)*w+x+(w-size)/2,id=node[p],i=(y*size+x)*4
   if(id<0)continue
   let edge=node[p+1]!=id||node[p-1]!=id||node[p+w]!=id||node[p-w]!=id
   const intensity=edge?.34:.48+.57*light[p]
   const rgb=ids.includes(id)?[190,54,39]:[229,220,202]
   for(let c=0;c<3;c++)buf[i+c]=Math.round(rgb[c]*intensity)
   buf[i+3]=255
 }
 await sharp(buf,{raw:{width:size,height:size,channels:4}}).resize(240).webp({quality:90}).toFile(out+'/plate_'+e.fig.slice(4)+'.webp')
}
