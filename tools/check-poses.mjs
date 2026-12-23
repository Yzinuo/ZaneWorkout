// Source-space checks. Use denser samples than the animation bake to catch singularities.
import {sample,at,clips,fig} from './poses.mjs'
import {vec3,quat} from 'gl-matrix'
import {readFile} from 'node:fs/promises'
import assert from 'node:assert/strict'
const data=JSON.parse(await readFile(new URL('./output/anatomy_nodes.json',import.meta.url))).nodes
let checked=0
for(const [sex,n] of Object.entries(data)){
 for(const i of Object.keys(clips).map(Number)){
   const ref=sample(i,0,n)
   let prev=ref
   for(let k=0;k<=100;k++){
     const pose=sample(i,k/100,n),{m,feet,grips}=pose
     const check=(condition,note)=>assert(condition,sex+' '+fig(i)+' sample '+k+' '+note)
     for(const [name,t] of Object.entries(m)){
       check(Math.abs(quat.length(t.rotation)-1)<1e-5,name+' rotation')
       check(Math.abs(quat.dot(t.rotation,prev.m[name].rotation))>.975,name+' rotation jump')
       check(t.translation.every(Number.isFinite),name+' translation')
     }
     for(let p=0;p<2;p++){
       const s=p===0?1:-1
       const a=id=>n[id+p*99].center
       if([3,20,21,28,29,30].includes(i))check(vec3.distance(ref.feet[p],feet[p])<.06,'sliding ankle '+p)
       if([6,9].includes(i))check(vec3.distance(grips[p],ref.grips[p])<.01,'hand contact '+p)
       if([6,26,27].includes(i)){
         const toe=at(m['foot'+s],a(532))
         const initial=at(ref.m['foot'+s],a(532))
         check(vec3.distance(initial,toe)<.15,'toe contact '+p+' '+vec3.distance(initial,toe))
       }
       if([1,2,3,9,11,20,28,33].includes(i)){
         check(Math.abs(grips[p][0]-ref.grips[p][0])<(i===3?.16:.01),'grip drift')
         check(Math.hypot(grips[p][1]-m.bar.translation[1],grips[p][2]-m.bar.translation[2])<.2,'tilted bar')
       }
       if(i===30&&s<0)check(at(m['leg-1'],a(451))[1]<at(m.pelvis,a(450))[1],'rear knee inverted')
     }
     if([1,9].includes(i)){
       const face=at(m.neck,n[13].center)
       check(Math.hypot(face[1]-m.bar.translation[1],face[2]-m.bar.translation[2])>1.5,'face/bar clearance')
     }
     if(i===38||i===39||i===40)check(vec3.distance(at(m.pelvis,n[450].center),at(ref.m.pelvis,n[450].center))<.001,'pelvis drift')
     prev=pose;checked++
   }
 }
}
console.log(checked,'pose samples OK')
