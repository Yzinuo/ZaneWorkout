// Global joint transforms baked into glTF clips. Each transform maps a bind-space
// coordinate to world space. Axes: +Y up, +Z anterior, +X subject's left.
import {vec3 as v, quat as q, mat3} from 'gl-matrix'
import assert from 'node:assert/strict'
const add=(a,b)=>v.add([],a,b), sub=(a,b)=>v.sub([],a,b), scale=(a,w)=>v.scale([],a,w)
const rot=(r,p)=>v.transformQuat([],p,r), norm=a=>v.normalize([],a)
const cross=(a,b)=>norm(v.cross([],a,b)), mul=(a,b)=>q.multiply([],a,b)
const mix=(x,y,u)=>x+(y-x)*u, axis=(a,d)=>q.setAxisAngle([],a,d*Math.PI/180)
const Y=d=>axis([0,1,0],d), X=d=>axis([1,0,0],d), Z=d=>axis([0,0,1],d)
const I=[0,0,0,1],O=[0,0,0]
function frame(d,palm){
 const y=scale(norm(d),-1),x=cross(y,palm),z=cross(x,y)
 assert(v.length(x)>.9)
 return q.normalize([],q.fromMat3([],mat3.fromValues(...x,...y,...z)))
}
function orient(rest,dir,front){
 return mul(frame(dir,front),q.invert([],frame(rest,[0,0,1])))
}
function map(r,origin=O,dest=O){return {rotation:r,translation:sub(dest,rot(r,origin))}}
export function at(m,p){return add(m.translation,rot(m.rotation,p))}
function compose(a,b){return {rotation:mul(a.rotation,b.rotation),translation:at(a,b.translation)}}
function ik(S,goal,pole,a,b){
 const dir=norm(sub(goal,S)), L=Math.min(a+b-.04,Math.max(Math.abs(a-b)+.04,v.distance(S,goal)))
 const along=(a*a-b*b+L*L)/(2*L)
 const off=norm(sub(pole,scale(dir,v.dot(dir,pole))))
 const E=add(add(S,scale(dir,along)),scale(off,Math.sqrt(Math.max(0,a*a-along*along))))
 return [E,add(S,scale(dir,L))]
}
// Camera centres are bind-space units. Actual distance is fitted for the device aspect.
export const clips={
 1:['高位下拉',0,9,3,163,3,59,'pull'],
 2:['杠铃卧推',0,9,-3,33,24,57,'bench'],
 3:['罗马尼亚硬拉',0,-13,2,119,5,83,'bar'],
 4:['哑铃卧推',0,9,-3,33,24,57,'dbBench'],
 5:['上斜哑铃卧推',0,12,-1,38,18,56,'dbBench'],
 6:['俯卧撑',0,-5,0,64,-21,80,''],
 7:['绳索夹胸',0,6,8,20,28,70,'wire+grip'],
 8:['蝴蝶机夹胸',0,6,8,26,27,69,'seat+grip+fly+back'],
 9:['引体向上',0,11,0,154,4,82,'rail'],
 10:['坐姿划船',0,1,10,118,14,61,'seat+grip+wire'],
 11:['杠铃俯身划船',0,-12,4,125,13,74,'bar'],
 12:['单臂哑铃划船',0,-10,6,115,30,70,'single+support'],
 13:['直臂下压',0,4,12,62,12,68,'grip+wire'],
 14:['哑铃推举',0,13,0,18,5,63,'db'],
 15:['哑铃侧平举',0,2,0,12,8,68,'db'],
 16:['哑铃前平举',0,1,6,53,8,57,'db'],
 17:['反向飞鸟',0,-3,11,153,42,77,'db'],
 18:['绳索面拉',0,10,9,45,17,57,'grip+wire'],
 19:['绳索肩外旋',5,3,4,133,31,50,'oneGrip+oneWire'],
 20:['杠铃深蹲',0,-13,0,52,6,80,'bar'],
 21:['高脚杯深蹲',0,-13,0,39,7,80,'goblet'],
 22:['倒蹬腿举',0,-1,6,69,12,68,'back+sled'],
 23:['坐姿腿屈伸',0,-10,12,68,5,71,'seat+roller'],
 24:['俯卧腿弯举',0,-5,0,67,19,78,'flat+roller'],
 25:['坐姿腿弯举',0,-10,12,68,5,71,'seat+roller'],
 26:['站姿提踵',0,-32,-1,132,5,40,'step'],
 27:['坐姿提踵',0,-21,10,65,10,54,'seat+step'],
 28:['杠铃臀推',0,-7,1,106,9,70,'bar+support'],
 29:['臀桥',0,-5,0,71,9,71,'mat'],
 30:['保加利亚分腿蹲',0,-13,0,65,7,80,'support'],
 31:['绳索后踢腿',0,-12,-5,116,8,78,'oneWire+cuff+brace'],
 32:['坐姿髋外展',0,-6,9,10,27,66,'seat+pad'],
 33:['杠铃弯举',0,0,3,35,8,53,'bar'],
 34:['锤式弯举',0,0,3,35,8,53,'db'],
 35:['上斜哑铃弯举',0,1,-1,50,7,60,'dbBench+seat'],
 36:['绳索下压',0,0,6,108,6,53,'grip+wire'],
 37:['过顶臂屈伸',0,17,-2,115,7,55,'db'],
 38:['仰卧卷腹',0,-6,1,65,21,66,'mat'],
 39:['跪姿绳索卷腹',0,-5,1,46,6,65,'wire+grip'],
 40:['绳索躯干旋转',0,4,7,16,30,62,'grip+wire']
}
export const fig=i=>'FIG.'+String(i).padStart(3,'0')
export function sample(index,u,nodes){
 const m={},feet=[],grips=[]
 const bench=[2,4,5].includes(index), incline=index===5, seated=[1,8,10,23,25,27,32,35].includes(index)
 const curl=[33,34,35].includes(index), squat=[20,21].includes(index), hinge=index===3
 const bridge=[28,29].includes(index), toes=[26,27].includes(index)
 const row=[10,11,12,17].includes(index), pull=[1,9].includes(index)
 const push=index===6, prone=index===24, split=index===30
 const toe=nodes[532].center
 const shoulderY=nodes[279].center[1]
 let tilt=bench?(incline?-58:-90):hinge?mix(70,0,u):squat?mix(33,2,u):index===1?-8:index===35?-26:0
 if(push)tilt=mix(86,74,u)
 if(row)tilt=({10:-5,11:56,12:72,17:66})[index]
 if(bridge)tilt=index===28?mix(-53,-89,u):mix(-87,-116,u)
 if(split)tilt=mix(21,8,u)
 if([7,13,31,36,39].includes(index))tilt=({7:7,13:15,31:19,36:7,39:18})[index]
 if(prone)tilt=90
 if(index===22)tilt=-48
 if(index===38)tilt=-90
 const hip=nodes[450].center,mid=[0,hip[1],hip[2]]
 // Supine torso pivots around the hip, planted legs solve from ankle to pelvis.
 let root=map(X(tilt),mid,bench?[0,0,11]:mid)
 if(push)root=map(X(tilt),[0,toe[1],toe[2]],[0,-17,-33])
 if(prone)root=map(X(90),mid,[0,-8,4])
 if(bridge)root=map(X(tilt),[0,shoulderY,-2],[0,index===28?0:-4,-19])
 if(split)root=map(X(tilt),mid,[0,mix(-23,-12.8,u),mix(-3,0,u)])
 if(index===38)root=map(X(-90),mid,[0,-5,1])
 if(index===39)root=map(X(tilt),mid,[0,-9,-1])
 const pivot=(r,p)=>map(r,p,p)
 for(const side of [1,-1]){
   const h=i=>nodes[i+(side<0?99:0)].center
   const H=h(450),K=h(451),A=h(457)
   let thigh=hinge?mix(-20,-2,u):squat?mix(-74,-2,u):seated?-90:bench?-57:0
   let shin=hinge?mix(4,0,u):squat?mix(26,0,u):bench?13:0
   if(index===23||index===25)shin=-83*(index===23?u:1-u)
   if(row&&index!==10){thigh=-26;shin=8}
   if(index===10)shin=-58
   if(push){thigh=tilt;shin=tilt}
   if(prone){thigh=90;shin=90+108*u}
   if(index===9){thigh=3;shin=23}
   if(index===31&&side===1){thigh=mix(-8,24,u);shin=thigh+13}
   if(index===38){thigh=-135;shin=-43}
   if(index===39){thigh=-7;shin=90}
   const spread=squat?9:hinge?5:seated||bench?5:3
   let T=mul(X(thigh),Z(side*spread)),L=mul(X(shin),Z(side*(squat?3:1)))
   if(index===32){
     const out=Y(side*mix(5,47,u))
     T=mul(out,T);L=mul(out,L)
   }
   if((hinge||squat||row&&!seated||curl&&!seated||index===26) && side===1){
     const dest=sub(sub(A,rot(L,sub(A,K))),rot(T,sub(K,H)))
     root=map(X(tilt),mid,add(mid,[0,dest[1]-H[1],dest[2]-H[2]]))
   }
   const toeRot=X(u*32)
   if(index===26&&side===1){
     const d=sub(at(pivot(toeRot,toe),A),A)
     root.translation=add(root.translation,d)
   }
   const pelvis=at(root,H)
   let ankleRot=[6,9,23,24,25,31,32,39].includes(index)?L:toes?toeRot:I
   if(bridge||split||[22,27].includes(index)){
     const legLength=v.distance(H,K)+v.distance(K,A)
     let dest
     if(bridge)dest=[side*5,index===28?-17:-7,16]
     if(split){
       dest=side===1?[5,-41.4,10]:[-5,-29,-22]
       ankleRot=side===1?I:X(108)
     }
     if(index===22){
       dest=add(pelvis,scale([side*.058,.68,.73],legLength*mix(.59,.978,u)))
       ankleRot=X(-133)
     }
     if(index===27){
       const base=at(map(L,K,at(map(T,H,pelvis),K)),A)
       dest=add(base,sub(at(pivot(toeRot,h(532)),A),A))
     }
     const pole=split&&side<0?[0,-1,.3]:index===22||bridge?[side*.1,1,-.4]:[side*.07,1,1]
     const [k,a]=ik(pelvis,dest,pole,v.distance(H,K),v.distance(K,A))
     T=q.rotationTo([],norm(sub(K,H)),norm(sub(k,pelvis)))
     L=q.rotationTo([],norm(sub(A,K)),norm(sub(a,k)))
     if(index===22){
       // Avoid the antiparallel quaternion singularity on deep knee flexion.
       const d=sub(k,pelvis)
       T=orient(sub(K,H),d,[0,-d[2],d[1]])
     }
   }
   const leg=map(T,H,pelvis),calf=map(L,K,at(leg,K))
   const foot=map(ankleRot,A,at(calf,A))
   m['leg'+side]=leg;m['calf'+side]=calf;m['foot'+side]=foot
   feet.push(at(foot,A))
 }
 m.pelvis=root
 const bend=index===38?32*u:index===39?42*u:0
 const twist=index===40?mix(-38,38,u):0
 m.lumbar=compose(root,pivot(mul(Y(twist*.4),X(bend*.45)),nodes[191].center))
 root=compose(m.lumbar,pivot(mul(Y(twist*.6),X(bend*.55)),nodes[182].center))
 m.trunk=root
 m.neck=bridge?compose(root,pivot(X(-84-tilt),nodes[82].center)):root
 const local=p=>rot(q.invert([],root.rotation),sub(p,root.translation))
 const vector=d=>rot(q.invert([],root.rotation),d)
 for(const s of [1,-1]){
   const c=i=>nodes[i+(s<0?86:0)].center
   const shoulder=c(279), elbow=c(280), wrist=scale(add(c(283),c(286)),.5)
   const up=sub(elbow,shoulder),lo=sub(wrist,elbow),a=v.length(up),b=v.length(lo)
   const lift=u-.16*u*(1-u)
   const high=pull?1-u-.25*u*(1-u):index===14?lift:index===15?lift*.58:index===16?lift*.35:0
   const reach=bench||push?u*u*.72:row&&(index!==12||s===1)||index===18?mix(1.15,-.85,u):[7,8].includes(index)?mix(-.55,1.2,u):0
   const scap=map(mul(Y(-s*reach*4),Z(s*high*26)),shoulder,add(shoulder,[-s*high*.85,high*2.15,reach]))
   const S=at(scap,shoulder)
   const clav=map(q.rotationTo([],norm(sub(shoulder,c(273))),norm(sub(S,c(273)))),c(273),c(273))
   let E,W,palm=[0,0,1],upperFront,handRot
   const center=add(c(313),[0,.36,.96])
   // Constrain the grip centre rather than letting the wrists slide along a bar.
   function hold(target,dir,front,pole){
     palm=front
     handRot=orient(sub(c(313),wrist),dir,front)
     solve(sub(target,rot(handRot,sub(center,wrist))),pole)
   }
   function solve(goal,pole){[E,W]=ik(S,goal,pole,a,b)}
   function swing(d,f){E=add(S,scale(norm(d),a));W=add(E,scale(norm(f),b))}
   if(pull){
     hold([s*12.8,mix(shoulder[1]+a+b+2.35,9.2,u),5.6+1.35*Math.sin(Math.PI*u)],[0,1,0],[0,0,1],[s*mix(1,.36,u),-1,-.42])
   } else if(bench){
     const slope=incline?.48:0
     const top=shoulder[2]+a+b+(incline?.05:1.65)
     hold([s*(index===2?12.3:mix(14,5.1,u)),mix(4.2,8.7+slope*17,1-(1-u)**1.4),mix(5.25,top,u)],
       [0,slope,1],[0,-1,slope],[s,-.68,-.25])
   } else if(push){
     const target=local([s*11.6,-15.9,18.5])
     handRot=orient(sub(c(313),wrist),vector([0,0,1]),vector([0,-1,0]))
     palm=vector([0,0,-1])
     solve(target,[s,-.9,-.1])
   } else if(index===7||index===8||index===17){
     const t=index===17?1-u:u
     const angle=mix(88,index===8?4:index===17?7:-1,t)
     const dir=rot(Y(s*angle),[0,index===7?-.22:index===17?-.29:-.08,1])
     swing(dir,rot(Y(-s*(index===8?24:14)),dir))
     palm=rot(Y(s*(angle-12)),[-s,0,0])
   } else if(index===10){
     hold([s*4.7,mix(5,2,u),mix(21,6.6,u)],[0,0,1],[-s,0,0],[s*.35,-1,-.45])
   } else if(index===11||index===12){
     const single=index===12, t=single&&s<0?0:u
     const end=[s*(single?10:9.5),mix(-3.5,.8,t),mix(18,6,t)]
     hold(end,[0,-.33,1],single?[-s,0,0]:[0,1,.33],[s*.48,-.63,-1])
   } else if(index===13){
     const angle=mix(133,29,u)
     swing(rot(X(-angle),[0,-1,0]),rot(X(-angle-9),[-s*.18,-1,0]))
     palm=[-s,0,0]
   } else if(index===18){
     solve([s*mix(3.8,11,u),mix(11,16,u),mix(19,3,u)],[s,-.14,-.46])
     palm=[-s,0,0]
   } else if(index===19&&s===1){
     const r=Y(mix(-34,53,u))
     swing([.13,-1,.06],rot(r,[0,.03,1]))
     palm=rot(r,[-1,0,0])
   } else if(index===14){
     solve([s*mix(16,8,u),S[1]+mix(6,a+b-.28,u),mix(3,-.3,u)],[s,-.15,.15])
   } else if(index===15){
     const dir=rot(Z(s*mix(17,87,u)),[0,-1,.14])
     swing(dir,add(dir,[0,0,.23]));palm=rot(Z(s*mix(17,87,u)),[-s,0,0])
   } else if(index===16){
     const d=rot(X(-mix(5,89,u)),[s*.18,-1,0])
     swing(d,rot(X(-9),d));palm=rot(X(-mix(5,89,u)),[0,0,-1])
   } else if(curl){
     const f=mix(index===33?16:9,124,u)
     swing(rot(X(tilt*-1),[s*.14,-1,.08]),rot(X(-f-tilt),[s*.04,-1,0]))
     palm=index===34?[-s,0,0]:rot(X(-f-tilt),[0,0,1])
   } else if(hinge){
     // Keep the load close to the shin and clear of the knees.
     const world=at(root,S)
     const K=at(m['leg'+s],nodes[s===1?451:550].center)
     const h=at(root,nodes[s===1?450:549].center)[2]+4.55
     const depth=.5*(K[2]+4+h+Math.hypot(K[2]+4-h,.9))
     const d=rot(X(-tilt),[s*.076,-1,(depth-world[2])/(a+b+3)])
     swing(d,rot(X(-2),d));palm=rot(X(-tilt),[0,0,-1])
   } else if(index===21){
     hold([s*2.5,7,8],[0,1,.12],[-s,0,0],[s*.4,-1,.22])
   } else if(index===28){
     hold([s*8.8,mid[1],5.2],[0,-1,0],[0,0,-1],[s,.15,-.7])
   } else if(index===29){
     solve(local([s*13,-8.9,-.2]),vector([s,-.2,-.3]));palm=vector([0,-1,0])
   } else if(index===36){
     const angle=mix(110,17,u)
     swing([s*.10,-1,.14],rot(X(-angle),[s*mix(-.26,.01,u),-1,0]))
     palm=[-s,0,0]
   } else if(index===37){
     const dir=[s*.14,1,.08]
     swing(dir,rot(X(-mix(120,13,u)),[s*.06,1,0]))
     palm=[-s,0,0]
   } else if(index===38||index===39){
     hold([s*4.9,16,2.6],[0,1,0],[-s,0,0],[s*.8,-.6,.92])
   } else if(index===40){
     hold([s*1.88,6.6,21],[0,0,1],[-s,0,0],[s,-.7,0])
   } else if(index===22){
     swing([s*.22,-1,-.07],[s*.07,-1,.17]);palm=[-s,0,0]
   } else if(index===31||prone){
     hold([s*10,1,14],[0,-.2,1],[0,-1,-.2],[s*.4,-1,0])
   } else if(squat){
     hold([s*14.8,10,-5.7],[0,1,-.18],[0,.18,1],[s,-1,-.45])
   } else {
     swing([s*.14,-1,.03],[s*.13,-1,.13]);palm=[-s,0,0]
   }
   const d=sub(E,S),f=sub(W,E)
   upperFront=norm(sub(norm(f),scale(norm(d),v.dot(norm(f),norm(d)))))
   if(hinge||[15,16,23,25,27,32,35].includes(index))upperFront=rot(X(-tilt),[0,0,1])
   if(index===16)upperFront=rot(X(-mix(5,89,u)),[0,0,1])
   const arm=map(orient(up,d,upperFront),shoulder,S)
   const fore=map(orient(lo,f,palm),elbow,E)
   // A swing-only shoulder cap preserves volume during humeral twist.
   const swingQ=q.rotationTo([],norm(rot(scap.rotation,up)),norm(d))
   const cap=map(mul(q.slerp([],I,swingQ,.53),scap.rotation),shoulder,S)
   const hand=map(handRot??orient(sub(c(313),wrist),f,palm),wrist,W)
   const open=push||[23,24,25,26,27,29,30,32,38].includes(index)
   const finger=compose(hand,map(X(open?-5:-73),c(327),c(327)))
   const tip=compose(finger,map(X(open?-5:-78),c(339),c(339)))
   for(const [key,j] of Object.entries({arm,fore,hand,finger,tip,scap,clav,cap}))m[key+s]=compose(root,j)
   const grip=at(m['hand'+s],center)
   grips.push(grip)
   const handle=cross(handRot?rot(handRot,norm(sub(c(313),wrist))):norm(f),palm)
   const dbRot=clips[index][7].startsWith('db')||index===12?
     q.rotationTo([],[1,0,0],rot(root.rotation,scale(handle,s))):I
   m['db'+s]=map(dbRot,O,grip)
   for(const [j,k,p] of [['arm','fore',elbow],['fore','hand',wrist]]){
     assert(v.distance(at(m[j+s],p),at(m[k+s],p))<.001)
   }
 }
 if(index===9){
   const shift=sub([0,32,3],scale(add(grips[0],grips[1]),.5))
   for(const j of new Set(Object.values(m)))j.translation=add(j.translation,shift)
   for(const p of [...feet,...grips])v.add(p,p,shift)
 }
 m.bar=map(I,O,scale(add(grips[0],grips[1]),.5))
 m.bench=compose(root,map(I,O,[0,4,-6.8]))
 m.seat=map(I,O,[0,mid[1]-4.4,4])
 const ankle=scale(add(...feet),.5)
 const knees=[at(m.leg1,nodes[451].center),at(m['leg-1'],nodes[550].center)]
 const knee=scale(add(...knees),.5)
 const roller=add(ankle,scale(norm(sub(knee,ankle)),2.6))
 m.roller=map(I,O,add(roller,rot(m.calf1.rotation,[0,0,index===23?3:-2.2])))
 m.sled=map(X(-133),O,add(ankle,rot(X(-133),[0,-4.2,1.6])))
 m.flat=map(I,O,[0,-13.4,10])
 m.mat=map(I,O,[0,index===29?-10.5:-11,0])
 m.step=map(I,O,add(at(m.foot1,toe),[-at(m.foot1,toe)[0],-1.3,-1]))
 m.support=map(I,O,index===12?add(grips[1],[0,-2,0]):index===30?[-5,-36,-23]:[0,-5.7,-20])
 m.cuff=map(I,O,feet[0])
 m.brace=map(I,O,scale(add(grips[0],grips[1]),.5))
 for(const s of [1,-1]){
   const p=s===1?0:1
   const g=grips[p]
   m['pad'+s]=map(Y(s*mix(5,47,u)),O,add(knees[p],rot(Y(s*mix(5,47,u)),[s*3,0,-2])))
   m['grip'+s]=map(index===36?X(-25):I,O,g)
   // Cable length follows each grip while the pulley stays in world space.
   const start=index===31?feet[0]:g
   const end=({7:[s*39,10,-12],8:[s*11,30,-3],10:[s*2,0,43],13:[s*2,34,34],
     18:[s*2,13,42],19:[-30,-1,12],31:[4,-40,28],36:[s*2,35,14],39:[s*8,39,26],
     40:[-40,7,22]})[index]??add(g,[0,10,0])
   const delta=sub(end,start)
   m['wire'+s]={...map(q.rotationTo([],[1,0,0],norm(delta)),O,start),scale:[v.length(delta),index===8?4:1,index===8?4:1]}
 }
 return {m,feet,grips}
}
