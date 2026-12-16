package miumiu

import miumiu.audio.*
import me.sorihiko.dango.ui.LayoutBounds
import me.sorihiko.dango.utils.Color
import me.sorihiko.dango.musicui.Spring
import org.lwjgl.opengl.GL32C.*

class Scene {
    private val spring=Spring(220f,24f)
    val expansion get()=spring.x
    var state=PlaybackState()
    var dragging:Float?=null
    val progress get()=dragging ?: (state.position.toFloat()/maxOf(1L,state.duration)).coerceIn(0f,1f)
    var moving=true
    val pill get()=LayoutBounds(430-44*expansion,590-8*expansion,420+88*expansion,84+16*expansion)
    fun update(dt:Float,hover:Boolean) = spring.step(if(hover) 1f else 0f,dt)
    fun clock(ms:Long)="${ms/60000}:"+((ms/1000)%60).toString().padStart(2,'0')
}

// Port of modern GlassBackdrop. The window owns GL state, no Minecraft state restoration.
class Renderer(private val gpu:Gpu) {
    private val background=gpu.Program("light","quad")
    private val copy=gpu.Program("quad")
    private val blur=gpu.Program("ui/glass_blur","quad")
    private val lens=gpu.Program("ui/glass")
    private val shape=gpu.Program("ui/shape")
    private val atlas=Atlas(gpu)
    private val capture=gpu.texture()
    private val half=gpu.Target(2)
    private val soft=gpu.Target(4)
    private val softTemp=gpu.Target(4)
    private val frost=gpu.Target(8)
    private val frostTemp=gpu.Target(8)
    private val targets=listOf(half,soft,softTemp,frost,frostTemp)
    private var w=0
    private var h=0
    private val matrix=FloatArray(16)
    private fun resize(width:Int,height:Int) {
        w=width
        h=height
        val k=minOf(w/1280f,h/800f)
        matrix[0]=k
        matrix[5]=k
        matrix[10]=1f
        matrix[12]=(w-1280*k)/2
        matrix[13]=(h-800*k)/2
        matrix[15]=1f
        targets.forEach { it.resize(w,h) }
        gpu.bind(capture)
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,0L)
        gpu.verify()
    }
    private fun screen() {
        glBindFramebuffer(GL_FRAMEBUFFER,0)
        glViewport(0,0,w,h)
    }
    private fun blit(source:Int,target:Gpu.Target) {
        target.activate()
        copy.use()
        copy.sampler("Texture",0)
        gpu.bind(source)
        gpu.quad()
    }
    private fun gaussian(a:Gpu.Target,b:Gpu.Target,spread:Float,count:Int) {
        blur.use()
        blur.sampler("Texture",0)
        repeat(count) {
            b.activate()
            blur.pair("Direction",spread/a.w,0f)
            gpu.bind(a.tex)
            gpu.quad()
            a.activate()
            blur.pair("Direction",0f,spread/b.h)
            gpu.bind(b.tex)
            gpu.quad()
        }
    }
    private fun backdrop(filtered:Boolean) {
        gpu.bind(capture)
        glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,w,h)
        blit(capture,half)
        blit(half.tex,soft)
        if(filtered) gaussian(soft,softTemp,1f,2)
        blit(soft.tex,frost)
        if(filtered) gaussian(frost,frostTemp,1.6f,3)
        screen()
    }
    private fun Gpu.Program.setup() {
        use()
        pair("ScreenSize",w.toFloat(),h.toFloat())
        glUniformMatrix4fv(loc("Transform"),false,matrix)
        scalar("Opacity",1f)
    }
    private fun glass(box:LayoutBounds,radius:Float,mix:Float) = with(lens) {
        setup()
        sampler("Soft",0)
        sampler("Frost",1)
        gpu.bind(frost.tex,1)
        gpu.bind(soft.tex)
        color("Bounds",box.x,box.y,box.width,box.height)
        scalar("Radius",radius)
        scalar("FrostMix",mix)
        color("Tint",.75f,.83f,1f,.055f+.18f*mix)
        scalar("MaxLuma",.54f)
        scalar("Saturation",1.22f)
        scalar("Refraction",24f)
        scalar("Bevel",26f)
        scalar("Dispersion",.18f)
        scalar("Highlight",1.15f)
        scalar("SampleInset",0f)
        gpu.quad(box.x,box.y,box.width,box.height)
    }
    private fun bar(x:Float,y:Float,width:Float,height:Float,alpha:Float) = with(shape) {
        if(width<1f) return@with
        setup()
        color("Bounds",x,y,width,height)
        scalar("Radius",minOf(width,height)/2)
        val c=Color.WHITE
        color("FillColor",c.r,c.g,c.b,alpha)
        gpu.quad(x,y,width,height)
    }
    private fun label(key:String,x:Float,y:Float,a:Float=1f)=atlas.draw(key,x,y,a) { setup() }
    fun render(width:Int,height:Int,time:Float,scene:Scene,glassOn:Boolean=true,filtered:Boolean=true) {
        gpu.verify()
        if(w!=width || h!=height) resize(width,height)
        screen()
        glDisable(GL_BLEND)
        background.use()
        background.scalar("Seconds",time)
        gpu.quad()
        if(glassOn) backdrop(filtered)
        glEnable(GL_BLEND)
        label("miumiu",640f,113f)
        for(i in 0..1) {
            val x=442f+i*396
            if(glassOn) glass(LayoutBounds(x-182,213f,364f,270f),48f,i.toFloat())
            label(if(i==0) "sun" else "snow",x,293f)
            label(if(i==0) "清透" else "磨砂",x,358f)
            label(if(i==0) "Clear" else "Frosted",x,402f,.86f)
        }
        if(glassOn) glass(scene.pill,scene.pill.height/2,.55f)
        val span=80+scene.expansion*18
        label("prev",640-span,620f)
        label(if(scene.state.status==Status.PLAYING) "pause" else "play",640f,620f)
        label("next",640+span,620f)
        bar(510f,649f,260f,4f,.28f)
        bar(510f,649f,260*scene.progress,4f,1f)
        bar(635f-130+260*scene.progress,646f,10f,10f,1f)
        val s=scene.state
        val title=when(s.status) {
            Status.ERROR -> s.error
            Status.LOADING -> "正在加载…"
            else -> s.track?.title ?: "本地音乐"
        }
        label(atlas.dynamic(0,title),640f,531f)
        val counter=if(s.count==0) "拖入文件开始播放" else
            "${s.index+1} / ${s.count}     ${scene.clock((scene.progress*s.duration).toLong())}  ·  ${scene.clock(s.duration)}"
        label(atlas.dynamic(1,counter),640f,561f,.86f)
        label("打开文件  O",492f,719f)
        label(atlas.dynamic(2,if(s.repeatOne) "单曲循环  R" else "顺序播放  R"),640f,719f)
        label("音量",780f,719f)
        bar(745f,734f,70f,3f,.3f)
        bar(745f,734f,70*s.volume,3f,1f)
        gpu.verify()
    }
}
