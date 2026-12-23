import {NodeIO} from '@gltf-transform/core'
import {ALL_EXTENSIONS} from '@gltf-transform/extensions'
import {weld, draco, dedup} from '@gltf-transform/functions'
import codec from 'draco3dgltf'
import sharp from 'sharp'
import {mkdir,copyFile,stat,writeFile} from 'node:fs/promises'
import assert from 'node:assert/strict'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({
 'draco3d.encoder':await codec.createEncoderModule(),
 'draco3d.decoder':await codec.createDecoderModule()
})
const report=[]
for(const sex of ['Male','Female']) for(const system of ['Muscles','Skeleton']){
 const name=sex+'/'+system+'.glb', src='../CompleteAnatomy/'+name, out='output/models/'+name
 const asset='../android/app/src/main/assets/models/'
 for(const path of ['output/models/',asset])await mkdir(path+sex,{recursive:true})
 const doc=await io.read(src), root=doc.getRoot()
 const keys=d=>d.getRoot().listNodes().map(n=>[n.getName(),n.getExtras().node,n.getExtras().node_id,n.getExtras().cid,n.getMesh().listPrimitives().length])
 const original=keys(doc)
 // Preserve fiber detail as luminance. Tinting is per node in Filament.
 for(const tex of root.listTextures()){
   const bytes=await sharp(tex.getImage()).resize(512,512,{fit:'inside',withoutEnlargement:true})
    .greyscale().linear(.48,126).jpeg({quality:76}).toBuffer()
   tex.setImage(bytes).setMimeType('image/jpeg')
 }
 for(const n of root.listNodes()) for(const p of n.getMesh().listPrimitives()){
   const m=p.getMaterial().clone().setName(n.getName())
   if(system==='Muscles')m.setAlphaMode('BLEND')
   p.setMaterial(m)
 }
 for(const m of root.listMaterials())if(!m.listParents().some(p=>p.propertyType==='Primitive'))m.dispose()
 await doc.transform(dedup({propertyTypes:['Accessor','Texture']}),weld(),draco({method:'edgebreaker',quantizePosition:14,quantizeNormal:9,quantizeTexcoord:11}))
 await io.write(out,doc)
 const roundtrip=await io.read(out)
 assert.deepEqual(keys(roundtrip),original)
 for(const mesh of roundtrip.getRoot().listMeshes())for(const p of mesh.listPrimitives())assert(p.getAttribute('POSITION').getCount()>0)
 await copyFile(out,asset+name)
 report.push({name,nodes:original.length,source:(await stat(src)).size,bytes:(await stat(out)).size})
 console.log(report.at(-1))
}
await writeFile('output/models.json',JSON.stringify(report,null,2))
