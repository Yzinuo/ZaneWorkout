package com.zane.workout.coreanatomy3d

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.ui.geometry.Offset
import com.google.android.filament.*
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.*
import com.zane.workout.coredatabase.*
import com.zane.workout.coredesignsystem.Paper
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.*

interface AnatomyAssetProvider {
    fun paths(sex:String, fig:String):List<String>
    fun nodeId(name:String):Int? = name.substringAfterLast('#').toIntOrNull()
    fun track(fig:String, animator:Animator):Int? = (0 until animator.animationCount)
        .firstOrNull { animator.animationCount==1 || animator.getAnimationName(it)==fig }
    fun buffer(context:Context,path:String):ByteBuffer = context.assets.openFd(path).use { fd ->
        fd.createInputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY,fd.startOffset,fd.length) }
    }
}
object CompleteAnatomy:AnatomyAssetProvider {
    override fun paths(sex:String,fig:String)=listOf("models/$sex/Muscles.glb","models/$sex/Skeleton.glb")
}

object ArticulatedAnatomy:AnatomyAssetProvider {
    override fun paths(sex:String,fig:String)=listOf("rig/$sex/Muscles.glb","rig/$sex/Skeleton.glb")
}
private data class Track(val animator:Animator,val clip:Int,val rest:Int,val skinned:Boolean)
private data class Part(val node:Node,val material:MaterialInstance,val bone:Boolean,var hidden:Boolean=false)
private data class Pose(val x:Double,val y:Double,val z:Double,val distance:Double,val yaw:Double,val pitch:Double=0.0) {
    fun approach(to:Pose):Pose {
        fun step(a:Double,b:Double)=if(abs(a-b)<.001) b else a+(b-a)*.18
        return Pose(step(x,to.x),step(y,to.y),step(z,to.z),step(distance,to.distance),step(yaw,to.yaw),step(pitch,to.pitch))
    }
}
private val surfaceMuscles=Regex("胸大肌|斜方肌|背阔肌|三角肌|臀大肌|腹直肌|腹外斜肌|腓肠肌|股直肌|肱二头肌|肱三头肌|股二头肌|颈阔肌|髂胫束|半腱肌|缝匠肌|胸锁乳突肌|股外侧肌|股内侧肌|肱桡肌")

internal class Specimen(
    texture:TextureView, private val provider:AnatomyAssetProvider, private val fig:String,
    private val nodes:Map<Int,Node>, private var binding:Binding, private val onPick:(Int)->Unit, private val onAnchor:(Offset?)->Unit,
    private val motion:Motion?, private val onPresented:()->Unit,
    private val onPullLine:(PullLine?)->Unit = {}
):UiHelper.RendererCallback {
    companion object { init { Filament.init(); Gltfio.init() } }
    private var started=android.os.SystemClock.elapsedRealtime()
    private var first=true
    private var presented=false
    private var frames=0
    private var sampleStart=0L
    private var previousFrame=0L
    private val engine=Engine.Builder().config(Engine.Config().apply { driverHandleArenaSizeMB=8 }).build()
    private val em=EntityManager.get()
    private val cameraId=em.create()
    private val camera=engine.createCamera(cameraId)
    private val scene=engine.createScene()
    private val bounce=IndirectLight.Builder().irradiance(3,floatArrayOf(
        0.96f,0.94f,0.90f,
        0.26f,0.24f,0.20f,
        0.14f,0.13f,0.11f,
        -0.08f,-0.08f,-0.07f,
        -0.02f,-0.02f,-0.02f,
        0.04f,0.04f,0.03f,
        -0.03f,-0.03f,-0.02f,
        0.02f,0.02f,0.02f,
        0.03f,0.025f,0.02f
    )).intensity(21500f).build(engine)
    private val renderer=engine.createRenderer()
    private val view=engine.createView()
    private val ui=UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val materials=UbershaderProvider(engine)
    private val loader=AssetLoader(engine,materials,em)
    private val resources=ResourceLoader(engine)
    private val models=mutableListOf<FilamentAsset>()
    private val dynamic=mutableSetOf<FilamentAsset>()
    fun count(motion:Boolean)=if(motion)dynamic.size else models.size-dynamic.size
    private val tracks=mutableListOf<Track>()
    private val props=mutableMapOf<Int,String>()
    private var moving=false
    private val copies=mutableListOf<MaterialInstance>()
    private val parts=mutableMapOf<Int,Part>()
    private val lights=mutableListOf<Int>()
    private var swap:SwapChain?=null
    private var dead=false
    private var width=0
    private var height=0
    private var dirty=6
    private var lastTime=-1f
    private var lastActivationKey=-1
    private var isErrorMode=false
    private var showForceLines=false
    private var marked:Int?=null
    private var pose=framing(binding.prime,binding.normal.yaw)
    private var target=pose
    val animated get()=tracks.isNotEmpty()

    init {
        scene.indirectLight=bounce
        view.scene=scene
        view.camera=camera
        view.blendMode=View.BlendMode.TRANSLUCENT
        view.setShadowingEnabled(false)
        renderer.clearOptions=Renderer.ClearOptions().apply { clear=true; clearColor=floatArrayOf(0f,0f,0f,0f) }
        camera.setExposure(16f,1f/125f,135f)
        // Filament evaluates one sun. Distant, broad fill and rim lights complete the three-point setup.
        fun light(type:LightManager.Type,x:Float,y:Float,z:Float,power:Float,r:Float,g:Float,bColor:Float) {
            val id=em.create()
            val b=LightManager.Builder(type).direction(-x,-y,-z).color(r,g,bColor).intensity(power)
            if(type==LightManager.Type.SPOT) b.position(x*70,y*70,z*70).falloff(240f).spotLightCone(.58f,1f)
            b.build(engine,id)
            lights.add(id)
            scene.addEntity(id)
        }
        light(LightManager.Type.DIRECTIONAL,-.5f,.65f,1f,98000f,1.0f,.94f,.85f)
        light(LightManager.Type.SPOT,.7f,.35f,-1f,2.15e9f,.90f,.94f,1.0f)
        light(LightManager.Type.SPOT,.8f,-.35f,.7f,5.4e8f,1.0f,.96f,.90f)
        ui.isOpaque=false
        ui.renderCallback=this
        ui.attachTo(texture)
        // Keep the preview until the first rendered frame reaches SurfaceTexture.
        val listener=checkNotNull(texture.surfaceTextureListener)
        texture.surfaceTextureListener=object:TextureView.SurfaceTextureListener by listener {
            override fun onSurfaceTextureUpdated(surface:android.graphics.SurfaceTexture){
                listener.onSurfaceTextureUpdated(surface)
                if(!first && !dead && !presented) {
                    presented=true
                    Log.i("Atlas","$fig texture updated in ${android.os.SystemClock.elapsedRealtime()-started} ms")
                    onPresented()
                }
            }
        }
    }

    // Poll once per vsync, never block the UI thread waiting for shader compilation.
    private var firstMotionFrame:Fence?=null
    private var motionPresented=false
    private fun clearMotionFence(){
        firstMotionFrame?.let(engine::destroyFence)
        firstMotionFrame=null
    }
    fun motionReady():Boolean {
        if(motionPresented)return true
        val fence=firstMotionFrame ?: return false
        if(fence.wait(Fence.Mode.DONT_FLUSH,0L)==Fence.FenceStatus.TIMEOUT_EXPIRED)return false
        clearMotionFence()
        motionPresented=true
        Log.d("Atlas","$fig first complete motion frame after ${android.os.SystemClock.elapsedRealtime()-started} ms")
        return true
    }
    private var generation=0
    private fun unload() {
        generation++
        clearMotionFence()
        tracks.clear()
        props.clear()
        moving=false
        parts.clear()
        models.forEach { scene.removeEntities(it.entities);loader.destroyAsset(it) }
        models.clear()
        dynamic.clear()
        copies.forEach(engine::destroyMaterialInstance)
        copies.clear()
        resources.evictResourceData()
    }
    fun append(data:ByteBuffer) {
        val asset=checkNotNull(loader.createAsset(data))
        models.add(asset)
        if(moving)dynamic.add(asset)
        resources.loadResources(asset)
        Log.d("Atlas","resources ready after ${android.os.SystemClock.elapsedRealtime()-started} ms")
        val animator=asset.instance.animator
        provider.track(fig,animator)?.let { clip->
            val rest=(0 until animator.animationCount).firstOrNull{animator.getAnimationName(it)=="REST"} ?: -1
            tracks.add(Track(animator,clip,rest,!moving || dynamic.size==1))
            lastTime=-1f
        }
        if(moving)check(tracks.size==dynamic.size){"Missing clip $fig"}
        val rm=engine.renderableManager
        for(entity in asset.renderableEntities) {
            val name=asset.getName(entity) ?: continue
            if(name.startsWith("prop:")){
                props[entity]=name.substringAfter(':')
                continue
            }
            if(name.startsWith("batch:")){
                val instance=rm.getInstance(entity)
                rm.setCulling(instance,name.contains("Skeleton"))
                val color=if(name.contains("Skeleton"))Paper.bone else Paper.body
                rm.getMaterialInstanceAt(instance,0).setDepthWrite(true)
                rm.getMaterialInstanceAt(instance,0).setParameter("baseColorFactor",Colors.RgbaType.SRGB,color.red,color.green,color.blue,1f)
                continue
            }
            val node=nodes[provider.nodeId(name)] ?: continue
            val instance=rm.getInstance(entity)
            // Skinned vertices leave their bind-pose bounds. Rigid nodes follow their parent.
            if(moving)rm.setCulling(instance,false)
            // Mirrored left/right nodes can share a primitive in the GLB.
            val shared=rm.getMaterialInstanceAt(instance,0)
            val mat=if(shared.name!=name) {
                MaterialInstance.duplicate(shared,name).also {
                    copies.add(it)
                    rm.setMaterialInstanceAt(instance,0,it)
                }
            } else shared
            parts[entity]=Part(node,mat,node.id<1500)
        }
        asset.releaseSourceData()
        scene.addEntities(asset.entities)
        setProps()
        Log.i("Atlas","Loaded ${asset.renderableEntities.size} renderables, ${parts.size} bound, ${copies.size} mirrored")
        dirty=6
    }

    private fun setProps(){
        val mask=motion?.prop.orEmpty().split('+')
        val rm=engine.renderableManager
        for((entity,kind) in props)rm.setLayerMask(rm.getInstance(entity),255,if(moving && kind in mask)1 else 0)
    }
    private fun moveCamera(m:Motion):Pose{
        val fit=max(1.0,height.toDouble()/max(1,width)*1.14)
        return Pose(m.x,m.y,m.z,m.size*fit/(2*tan(PI/10)),Math.toRadians(m.yaw),Math.toRadians(m.pitch))
    }
    fun bind(value:Binding){binding=value}
    fun setForceLines(enabled:Boolean){
        if(showForceLines!=enabled){
            showForceLines=enabled
            dirty=max(dirty,3)
        }
    }
    fun mode(enabled:Boolean){
        if(moving==enabled)return
        generation++
        for(asset in models){
            if((asset in dynamic)==enabled)scene.addEntities(asset.entities)
            else scene.removeEntities(asset.entities)
        }
        clearMotionFence()
        motionPresented=false
        moving=enabled
        lastActivationKey=-1
        if(enabled && motion!=null){
            // Never interpolate from the magnified anatomy view through the first rep.
            pose=moveCamera(motion)
            target=pose
        }
        frames=0
        previousFrame=0L
        lastTime=-1f
        setProps()
        dirty=6
    }
    private fun framing(ids:List<Int>,yaw:Int?=null):Pose {
        val points=ids.map(nodes::getValue)
        val x=points.map{it.x}.average()
        val y=points.map{it.y}.average()
        val z=points.map{it.z}.average()
        val back=points.any { it.zh.contains(Regex("背阔|大圆|小圆|斜方|菱形|臀|半腱|半膜|股二头|腓肠|冈下|三头肌|肩胛冈|比目鱼")) }
        return Pose(x,y,z,if(ids.size==1) 35.0 else 60.0,yaw?.let { Math.toRadians(it.toDouble()) } ?: if(back) Math.PI else .0)
    }
    fun choose(
        id:Int?,
        error:Boolean,
        peel:Boolean,
        focus:Boolean,
        autoReveal:Boolean=true,
        extraCompensating:Set<Int> = emptySet(),
        extraDiscomfort:Set<Int> = emptySet()
    ) {
        marked=id
        isErrorMode=error
        lastActivationKey=-1
        val preset=if(error) binding.compare else binding.normal
        val customMarked=extraCompensating+extraDiscomfort
        if(focus) {
            val desired=if(moving && motion!=null)moveCamera(motion) else framing(when {
                id!=null->listOf(id)
                error && customMarked.isNotEmpty()->(binding.prime+customMarked).distinct()
                error->binding.prime+binding.compensation
                else->binding.prime
            },if(id==null)preset.yaw else null)
            target=desired.copy(yaw=desired.yaw+2*PI*round((pose.yaw-desired.yaw)/(2*PI)))
        }
        val showDeep=peel || (id!=null && focusDeep(id))
        for((entity,part) in parts) {
            val node=part.node
            val color=when {
                binding.symptom && !error && node.id in extraCompensating -> Paper.warning
                binding.symptom && !error && node.id in extraDiscomfort -> Paper.assist
                binding.symptom && !error && customMarked.isEmpty() && node.id==id -> Paper.warning
                binding.symptom && !error && node.id in binding.prime -> Paper.positive
                binding.symptom && !error && !part.bone -> Paper.body
                binding.stretching && node.id in binding.prime -> Paper.positive
                error && node.id in extraCompensating -> Paper.warning
                error && node.id in extraDiscomfort -> Paper.assist
                error && customMarked.isEmpty() && node.id in binding.compensation -> Paper.warning
                error && node.id in binding.prime -> Paper.positive
                node.id in binding.prime -> Paper.prime
                !error && node.id in binding.synergist -> Paper.assist
                !error && node.id in binding.stabilizer -> Paper.steady
                part.bone -> Paper.bone
                else -> Paper.body
            }
            // Automatic reveal uses the same exclusion set as the offline depth test.
            // A translucent sheath would still intercept Filament's transparent picks.
            val sheath=moving && node.zh=="腹直肌鞘" && binding.prime.any { nodes[it]?.zh=="腹直肌" }
            val hidden=node.id!=id && node.id !in customMarked && (sheath || (!moving && autoReveal && node.id in preset.fade))
            if(hidden!=part.hidden){
                val rm=engine.renderableManager
                rm.setLayerMask(rm.getInstance(entity),0xff,if(hidden)0 else 1)
                part.hidden=hidden
            }
            val fade=node.id!=id && node.id !in customMarked && !part.bone && showDeep && color==Paper.body &&
                surfaceMuscles.containsMatchIn(node.zh)
            part.material.setDepthWrite(!fade)
            part.material.setParameter("baseColorFactor",Colors.RgbaType.SRGB,
                color.red,color.green,color.blue,if(fade) .12f else 1f)
        }
        dirty=6
    }
    private fun focusDeep(id:Int)=nodes[id]?.zh in setOf("腹直肌","腰大肌","冈下肌","腹横肌","臀中肌","臀小肌","大收肌","腰方肌","肱肌")
    private fun anchorPoint(p:Pose,x:Double,y:Double,z:Double):Offset? {
        val dx=x-p.x; val dy=y-p.y; val dz=z-p.z
        val radial=dx*sin(p.yaw)+dz*cos(p.yaw)
        val depth=p.distance-radial*cos(p.pitch)-dy*sin(p.pitch)
        if(depth<.3) return null
        val scale=height*.5/(depth*tan(PI/10))
        return Offset((width*.5+(dx*cos(p.yaw)-dz*sin(p.yaw))*scale).toFloat(),
            (height*.5-(dy*cos(p.pitch)-radial*sin(p.pitch))*scale).toFloat())
    }
    private fun anchor(p:Pose,n:Node):Offset? = anchorPoint(p,n.x,n.y,n.z)
    private fun primePullEndpoints():Triple<DoubleArray,DoubleArray,String>? {
        val id=binding.prime.firstOrNull() ?: return null
        val n=nodes[id] ?: return null
        val zh=n.zh
        val sx=if(n.x>=0) 1.0 else -1.0
        val pts=when {
            zh.contains("胸大肌") -> doubleArrayOf(n.x-sx*5.5, n.y+1.0, n.z+0.8, n.x+sx*5.8, n.y+0.8, n.z-0.5)
            zh.contains("背阔肌") || zh.contains("大圆肌") -> doubleArrayOf(n.x-sx*4.0, n.y-6.5, n.z-0.5, n.x+sx*4.8, n.y+6.0, n.z+0.5)
            zh.contains("三角肌") -> doubleArrayOf(n.x-sx*2.8, n.y+3.8, n.z, n.x+sx*2.0, n.y-4.8, n.z)
            zh.contains("斜方肌") || zh.contains("菱形肌") -> doubleArrayOf(n.x-sx*4.2, n.y+1.2, n.z-0.6, n.x+sx*4.5, n.y-0.8, n.z+0.4)
            zh.contains("肱二头") || zh.contains("肱肌") || zh.contains("肱三头") -> doubleArrayOf(n.x, n.y+6.2, n.z, n.x, n.y-6.2, n.z)
            zh.contains("腹直肌") || zh.contains("腹外斜") -> doubleArrayOf(n.x, n.y-7.0, n.z+0.6, n.x, n.y+7.0, n.z+0.6)
            zh.contains("臀大肌") || zh.contains("臀中肌") -> doubleArrayOf(n.x-sx*2.5, n.y+4.2, n.z-0.8, n.x+sx*3.2, n.y-4.2, n.z+0.4)
            zh.contains("股") || zh.contains("半腱") || zh.contains("半膜") -> doubleArrayOf(n.x, n.y+8.5, n.z, n.x, n.y-8.5, n.z)
            zh.contains("腓肠") || zh.contains("比目鱼") -> doubleArrayOf(n.x, n.y+6.5, n.z, n.x, n.y-6.5, n.z)
            else -> doubleArrayOf(n.x, n.y+5.0, n.z, n.x, n.y-5.0, n.z)
        }
        return Triple(doubleArrayOf(pts[0],pts[1],pts[2]), doubleArrayOf(pts[3],pts[4],pts[5]), zh)
    }
    private fun updateMuscleActivation(progress:Float) {
        if(binding.symptom || binding.stretching || isErrorMode) return
        val quantized=((progress.coerceIn(0f,1f)*200f).toInt())*2 + (if(moving) 1 else 0)
        if(quantized==lastActivationKey) return
        lastActivationKey=quantized
        val active=moving || progress>0.005f
        val base=Paper.prime
        val readout=MuscleActivation.evaluate(progress,floatArrayOf(base.red,base.green,base.blue),Paper.dark)
        val syn=Paper.assist
        val synBoost=0.88f+0.18f*readout.contraction
        for((_,part) in parts) {
            if(part.hidden) continue
            val nid=part.node.id
            if(nid in binding.prime) {
                val rgb=if(active) readout.primeRgb else floatArrayOf(base.red,base.green,base.blue)
                part.material.setParameter("baseColorFactor",Colors.RgbaType.SRGB,rgb[0],rgb[1],rgb[2],1f)
                val em=if(active) readout.emissive else 0f
                runCatching {
                    part.material.setParameter("emissiveFactor",rgb[0]*em,rgb[1]*em,rgb[2]*em)
                }
            } else if(nid in binding.synergist && active) {
                part.material.setParameter(
                    "baseColorFactor",Colors.RgbaType.SRGB,
                    (syn.red*synBoost).coerceIn(0f,1f),
                    (syn.green*synBoost).coerceIn(0f,1f),
                    (syn.blue*synBoost).coerceIn(0f,1f),
                    1f
                )
            }
        }
    }
    fun flip(){target=target.copy(yaw=target.yaw+PI,pitch=0.0)}
    fun orient(degrees:Int){
        val yaw=Math.toRadians(degrees.toDouble())
        target=target.copy(yaw=yaw+2*PI*round((pose.yaw-yaw)/(2*PI)),pitch=0.0)
    }
    fun rotate(dx:Float,dy:Float,zoom:Float) {
        target=target.copy(yaw=target.yaw-dx*.009,pitch=(target.pitch+dy*.007).coerceIn(-1.4,1.4),
            distance=(target.distance/zoom).coerceIn(9.0,220.0))
    }
    private var pendingPicks=0
    fun pick(x:Float,y:Float) {
        if(dead || width<1 || height<1) return
        val requested=generation
        pendingPicks++
        view.isTransparentPickingEnabled=true
        view.pick(x.toInt().coerceIn(0,width-1),(height-1-y.toInt()).coerceIn(0,height-1),Handler(Looper.getMainLooper())) {
            if(!dead && --pendingPicks==0)view.isTransparentPickingEnabled=false
            if(!dead && requested==generation) parts[it.renderable]?.node?.let { n -> onPick(n.id) }
        }
        dirty=10
    }
    fun render(time:Long,progress:Float) {
        val chain=swap ?: return
        if(dead || width<=0 || height<=0 || !ui.isReadyToRender) return
        val advance=animated && (moving || motion==null) && lastTime!=progress
        if(pose!=target){pose=pose.approach(target);dirty=3}
        if(advance)dirty=max(dirty,2)
        // When the driver is still processing the last frame, skip the bone palette upload too.
        if(dirty<=0 || !renderer.beginFrame(chain,time))return
        if(advance) {
            tracks.forEach { (a,clip,rest,skinned)->
                val i=if(!moving && rest>=0)rest else clip
                a.applyAnimation(i,progress*a.getAnimationDuration(i))
                if(skinned)a.updateBoneMatrices()
            }
            lastTime=progress
        }
        updateMuscleActivation(progress)
        with(pose) {
            val r=distance*cos(pitch)
            camera.lookAt(x+r*sin(yaw),y+distance*sin(pitch),z+r*cos(yaw),x,y,z,0.0,1.0,0.0)
        }
        onAnchor(if(moving)null else marked?.let { nodes[it] }?.let { anchor(pose,it) })
        if(showForceLines && !moving && !binding.symptom && !isErrorMode) {
            val ep=primePullEndpoints()
            val p0=ep?.let { anchorPoint(pose,it.first[0],it.first[1],it.first[2]) }
            val p1=ep?.let { anchorPoint(pose,it.second[0],it.second[1],it.second[2]) }
            if(ep!=null && p0!=null && p1!=null) {
                val readout=MuscleActivation.evaluate(progress,floatArrayOf(Paper.prime.red,Paper.prime.green,Paper.prime.blue),Paper.dark)
                onPullLine(PullLine(p0,p1,readout.phase,ep.third))
            } else onPullLine(null)
        } else {
            onPullLine(null)
        }
        renderer.render(view)
        renderer.endFrame()
        if(moving && dynamic.size==2 && !motionPresented && firstMotionFrame==null){
            firstMotionFrame=engine.createFence()
            engine.flush()
        }
        if(first) {
            Log.i("Atlas","$fig first frame submitted in ${android.os.SystemClock.elapsedRealtime()-started} ms")
            first=false
        }
        if(time-previousFrame>600_000_000L) { sampleStart=time; frames=0 }
        previousFrame=time
        if(++frames>=31) {
            Log.d("Atlas","$fig motion=$moving submitted fps=${30_000_000_000.0/(time-sampleStart)}")
            sampleStart=time
            frames=1
        }
        dirty--
    }
    override fun onNativeWindowChanged(surface:Surface) {
        swap?.let(engine::destroySwapChain)
        swap=engine.createSwapChain(surface,ui.swapChainFlags)
        dirty=6
    }
    override fun onResized(w:Int,h:Int) {
        width=w; height=h
        if(w<=0 || h<=0) return
        view.viewport=Viewport(0,0,w,h)
        camera.setProjection(36.0,w.toDouble()/h,.3,330.0,Camera.Fov.VERTICAL)
        if(moving && motion!=null)target=target.copy(distance=moveCamera(motion).distance)
        dirty=6
    }
    override fun onDetachedFromSurface() {
        swap?.let(engine::destroySwapChain)
        swap=null
        if(!dead) engine.flush()
    }
    fun destroy() {
        if(dead) return
        dead=true
        clearMotionFence()
        ui.renderCallback=null
        ui.detach()
        swap?.let(engine::destroySwapChain)
        swap=null
        unload()
        resources.destroy()
        loader.destroy()
        materials.destroyMaterials()
        materials.destroy()
        lights.forEach { scene.removeEntity(it);engine.destroyEntity(it);em.destroy(it) }
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyIndirectLight(bounce)
        engine.destroyCameraComponent(cameraId)
        em.destroy(cameraId)
        engine.destroyRenderer(renderer)
        engine.destroy()
    }
}
