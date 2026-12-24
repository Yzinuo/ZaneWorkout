// Render the shipped LOD at start and peak for visual QA, without an Android device.
import {NodeIO} from '@gltf-transform/core'
import {ALL_EXTENSIONS} from '@gltf-transform/extensions'
import codec from 'draco3dgltf'
import {mat4} from 'gl-matrix'
import {fileURLToPath} from 'node:url'
import {readFile,mkdir} from 'node:fs/promises'
import sharp from 'sharp'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const sex=process.argv[2]??'Male'
const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({'draco3d.decoder':await codec.createDecoderModule()})
const roots=await Promise.all(['Muscles','Skeleton'].map(async name=>(await io.read('output/playback/'+sex+'/'+name+'.glb')).getRoot()))
const cams=JSON.parse(await readFile('output/rig/motions.json'))
const exercises=JSON.parse(await readFile('output/exercises_v1.json'))
const warmup=process.argv.includes('--warmup')
const w=warmup?400:236,h=warmup?332:196
function draw(e,peak){
 const {x,y,z,yaw,pitch,size,prop}=cams[e.fig]
 const Y=yaw*Math.PI/180,P=pitch*Math.PI/180
 const mask=prop.split('+')
 const img=Buffer.alloc(w*h*3),depth=new Float32Array(w*h).fill(-999)
 for(let i=0;i<w*h;i++)img.writeUIntBE(0xf3efe6,i*3,3)
 for(const root of roots){
   const transforms=new Map()
   for(const c of root.listAnimations().find(a=>a.getName()===e.fig).listChannels()){
     const node=c.getTargetNode(),acc=c.getSampler().getOutput()
     if(!transforms.has(node))transforms.set(node,{scale:[1,1,1]})
     transforms.get(node)[c.getTargetPath()]=acc.getElement(peak?Math.round((acc.getCount()-1)/2):0,[])
   }
   const matrices=new Map([...transforms].map(([node,t])=>[node,mat4.fromRotationTranslationScale([],t.rotation,t.translation,t.scale)]))
   
   for(const n of root.listNodes()){
     if(!n.getMesh())continue
     if(['FIG.038','FIG.039'].includes(e.fig)&&n.getName().startsWith('腹直肌鞘'))continue
     const prop=n.getName().startsWith('prop:')
     if(prop&&!mask.includes(n.getName().slice(5)))continue
     const b=n.getMesh().listPrimitives()[0],p=b.getAttribute('POSITION').getArray(),idx=b.getIndices().getArray()
     const j=b.getAttribute('JOINTS_0')?.getArray(),weights=b.getAttribute('WEIGHTS_0')?.getArray()
     const joints=n.getSkin()?.listJoints().map(n=>matrices.get(n))
     const parent=matrices.get(n.getParentNode())
     const pts=new Float32Array(p.length)
     const id=n.getExtras().node,r=e.roles[sex]
     const color=prop?[76,70,65]:root===roots[1]?[142,128,105]:r.prime.includes(id)?[190,49,35]:r.synergist.includes(id)?[190,124,45]:r.stabilizer.includes(id)?[33,115,94]:[222,211,192]
     for(let i=0,k=0;i<p.length;i+=3,k+=4){
       let a=0,b=0,c=0
       for(let l=0;l<(j?4:1);l++){
         const f=j?weights[k+l]:1
         if(!f)continue
         const t=j?joints[j[k+l]]:parent
         a+=f*(t[0]*p[i]+t[4]*p[i+1]+t[8]*p[i+2]+t[12])
         b+=f*(t[1]*p[i]+t[5]*p[i+1]+t[9]*p[i+2]+t[13])
         c+=f*(t[2]*p[i]+t[6]*p[i+1]+t[10]*p[i+2]+t[14])
       }
       a-=x;b-=y;c-=z
       const d=Math.sin(Y)*a+Math.cos(Y)*c,dep=d*Math.cos(P)+b*Math.sin(P),scale=h/(size-dep*.65)
       pts[i]=w/2+scale*(Math.cos(Y)*a-Math.sin(Y)*c)
       pts[i+1]=h/2-scale*(Math.cos(P)*b-Math.sin(P)*d)
       pts[i+2]=dep
     }
     for(let i=0;i<idx.length;i+=3){
       const a=idx[i]*3,b=idx[i+1]*3,c=idx[i+2]*3
       const x=pts[a],y=pts[a+1],u=pts[b]-x,v=pts[b+1]-y,s=pts[c]-x,t=pts[c+1]-y,d=u*t-s*v
       if(Math.abs(d)<.001)continue
       const xmin=Math.max(0,Math.ceil(x+Math.min(0,u,s))),xmax=Math.min(w-1,x+Math.max(0,u,s))
       const ymin=Math.max(0,Math.ceil(y+Math.min(0,v,t))),ymax=Math.min(h-1,y+Math.max(0,v,t))
       const dz1=pts[b+2]-pts[a+2],dz2=pts[c+2]-pts[a+2]
       const nx=(v*dz2-t*dz1)*h/size,ny=(s*dz1-u*dz2)*h/size
       const shade=.56+.53*Math.abs(.83*d-.29*nx-.48*ny)/Math.hypot(d,nx,ny)
       for(let j=ymin;j<=ymax;j++)for(let k=xmin;k<=xmax;k++){
         const l=((k-x)*t-(j-y)*s)/d,m=((j-y)*u-(k-x)*v)/d
         if(l<0||m<0||l+m>1)continue
         const at=j*w+k,dep=pts[a+2]+l*dz1+m*dz2
         if(dep<=depth[at])continue
         depth[at]=dep
         for(let k=0;k<3;k++)img[3*at+k]=shade*color[k]
       }
     }
   }
 }
 return img
}
if(warmup){
 const dir='../android/app/src/main/assets/warmup/'+sex
 await mkdir(dir,{recursive:true})
 for(const e of exercises){
   const tiles=[0,1].map(peak=>({input:draw(e,peak),raw:{width:w,height:h,channels:3},left:peak*w,top:0}))
   await sharp({create:{width:2*w,height:h,channels:3,background:'#f3efe6'}})
     .composite(tiles).webp({quality:88}).toFile(dir+'/'+e.fig+'.webp')
 }
}else for(let k=0;k<40;k+=10){
 const tiles=[]
 for(let i=0;i<10;i++)for(const peak of [0,1]){
   const e=exercises[k+i],left=(i%2*2+peak)*w,top=Math.floor(i/2)*h
   const input=draw(e,peak)
   tiles.push({input,raw:{width:w,height:h,channels:3},left,top})
   if(!peak)tiles.push({input:Buffer.from('<svg width="45" height="24"><text x="6" y="18" font-size="16" fill="#1d6b57">'+(k+i+1)+'</text></svg>'),left,top})
 }
 await sharp({create:{width:w*4,height:h*5,channels:3,background:'#f3efe6'}}).composite(tiles).png().toFile('output/review-'+sex+'-'+(k+1)+'.png')
}
