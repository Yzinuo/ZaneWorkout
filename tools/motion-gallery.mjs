import {readFile,writeFile} from 'node:fs/promises'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const list=JSON.parse(await readFile('output/exercises_v1.json'))
const panels=[]
for(const sex of ['Male','Female']){
 let html=''
 for(let i=0;i<list.length;i+=10){
   const data=(await readFile('output/review-'+sex+'-'+(i+1)+'.png')).toString('base64')
   html+='<section style="--sheet:url(data:image/png;base64,'+data+')">'
   for(const [j,e] of list.slice(i,i+10).entries()){
     html+='<article><h2><small>'+e.fig+'</small> '+e.zh+'</h2><div style="background-position:'+j%2*100+'% '+Math.floor(j/2)*25+'%"></div></article>'
   }
   html+='</section>'
 }
 panels.push('<main id="'+sex+'">'+html+'</main>')
}
await writeFile('output/ZaneWorkOut-0.6-review.html',`<!doctype html><html lang="zh"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Vesalius · 40 个动作</title>
<style>
body{max-width:1080px;margin:auto;padding:0 4%;background:#f3efe6;color:#171614;font:16px/1.6 "Noto Sans SC","Microsoft YaHei",sans-serif}
h1,h2{font-family:"Noto Serif SC",SimSun,serif}h1{margin-bottom:0}h2{font-size:20px;margin:10px 0 0}
small{font:14px monospace;color:#1d6b57;margin-right:10px}
nav{position:sticky;top:0;display:flex;background:#faf7f1;align-items:center;gap:8px;padding:10px;font-size:14px}
label{display:inline-block;padding:6px 14px;cursor:pointer;border-radius:3px}
input{position:absolute;opacity:0}#m:checked~nav [for=m],#f:checked~nav [for=f]{background:#1d6b57;color:#faf7f1}
input:focus-visible~nav{outline:2px solid #1d6b57}
#m:checked~#Female,#f:checked~#Male{display:none}
section{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,400px),1fr));gap:0 28px}
article{border-top:1px solid #d8d1c3}article div{aspect-ratio:472/196;background-image:var(--sheet);background-size:200% 500%}
</style>
<h1>Vesalius · 动作图版</h1>
<p>每组左图为起点，右图为顶峰。图版来自 0.6 离线动画模型，供检查姿势和器械位置。实际光照与高亮请在应用中查看。</p>
<input type=radio name=sex id=m checked><input type=radio name=sex id=f>
<nav><label for=m>男性</label><label for=f>女性</label>40 个动作 · 逐组对照</nav>
${panels.join('')}</html>`)

