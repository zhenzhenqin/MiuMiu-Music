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
class Renderer(private val gpu:Gpu,private val designW:Int=1280,private val designH:Int=800):DeskCanvas {
    private val background=gpu.Program("light","quad")
    private val copy=gpu.Program("quad")
    private val blur=gpu.Program("ui/glass_blur","quad")
    private val lens=gpu.Program("ui/glass")
    private val shape=gpu.Program("ui/shape")
    private val atlas by lazy { Atlas(gpu) }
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
        val k=minOf(w/designW.toFloat(),h/designH.toFloat())
        matrix[0]=k
        matrix[5]=k
        matrix[10]=1f
        matrix[12]=(w-designW*k)/2
        matrix[13]=(h-designH*k)/2
        matrix[15]=1f
        targets.forEach { it.resize(w,h) }
        gpu.bind(capture)
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,0L)
        gpu.verify()
    }
    fun suspendBackdrop() {
        if(w>1 && h>1) {
            gpu.verify()
            resize(1,1)
            screen()
        }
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
    override val ink by lazy { Ink(gpu) }
    private val letters by lazy { gpu.Program("ui/font") }
    private val ambient by lazy { gpu.Program("ambient","quad") }
    private val sleeve by lazy { gpu.Program("sleeve","ui/image") }
    private var old=0
    private var current=0
    private var oldTint=0xadaeb8
    private var tint=oldTint
    private var mix=1f
    private var last:Artwork?=null
    private fun upload(id:Int,art:Artwork?) {
        gpu.bind(id)
        val side=art?.side?.takeIf { it>0 } ?: 256
        val data=art?.pixels ?: IntArray(side*side) { i ->
            val d=kotlin.math.hypot(i%side-128.0,i/side-128.0)
            when {
                d<5 -> 0x1b1b22
                d<34 -> 0x54545e
                d<104 -> if(d.toInt()%4==0) 0x25252c else 0x202026
                else -> 0x303038
            }
        }
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,side,side,0,GL_BGRA,GL_UNSIGNED_BYTE,data)
        glGenerateMipmap(GL_TEXTURE_2D)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR)
    }
    private fun Gpu.Program.images() {
        sampler("Old",0)
        sampler("New",1)
        scalar("Mix",mix)
        gpu.bind(current,1)
        gpu.bind(old)
    }
    private fun channel(c:Int,shift:Int)=(c shr shift and 255)/255f
    fun page(width:Int,height:Int,time:Float,scene:Scene,page:Immersive,browser:Browser,mini:Mini?=null) {
        gpu.verify()
        if(w!=width || h!=height) resize(width,height)
        if(current==0) {
            current=gpu.texture()
            old=gpu.texture()
            upload(current,null)
            upload(old,null)
        }
        if(page.art!==last) {
            val reuse=old
            old=current
            current=reuse
            last=page.art
            oldTint=tint
            tint=last?.accent ?: 0xadaeb8
            upload(current,last)
        }
        mix=page.blend
        screen()
        glDisable(GL_BLEND)
        ambient.use()
        ambient.images()
        ambient.scalar("Seconds",time)
        fun rgb(shift:Int)=channel(oldTint,shift)*(1-mix)+channel(tint,shift)*mix
        ambient.color("Accent",rgb(16),rgb(8),rgb(0),1f)
        gpu.quad()
        backdrop(true)
        glEnable(GL_BLEND)
        if(mini!=null) mini.paint(this) else if(browser.tab==3) page.draw(this,scene) else browser.draw(this,scene,page)
        gpu.verify()
    }
    override fun stamp(item:Stamp,x:Float,y:Float,alpha:Float,scale:Float,color:Int,center:Boolean) {
        letters.setup()
        letters.sampler("Font",0)
        letters.color("Color",channel(color,16),channel(color,8),channel(color,0),alpha)
        gpu.bind(item.tex)
        val width=item.w*scale
        val height=item.h*scale
        gpu.quad(x-(if(center) width/2 else 3f),y-height/2,width,height)
    }
    private val slots by lazy { IntArray(14){gpu.texture()} }
    private val resident=LinkedHashMap<java.nio.file.Path,Int>(16,.75f,true)
    fun thumbnail(art:Artwork?,x:Float,y:Float,size:Float) {
        if(art==null || art.pixels==null) {
            round(x,y,size,size,0xffffff,.09f)
            stamp(ink.icon(Symbol.PLAY),x+size/2,y+size/2,.5f)
            return
        }
        val tex=resident.getOrPut(art.track.file) {
            val id=if(resident.size==slots.size) resident.remove(resident.keys.first())!! else slots[resident.size]
            upload(id,art)
            id
        }
        sleeve.setupImage()
        sleeve.sampler("Old",0); sleeve.sampler("New",1)
        sleeve.scalar("Mix",1f)
        sleeve.scalar("Side",maxOf(size,100f))
        gpu.bind(tex,1); gpu.bind(tex)
        gpu.quad(x-size*.12f,y-size*.12f,size*1.24f,size*1.24f)
    }
    override fun cover(x:Float,y:Float,side:Float) {
        sleeve.setupImage()
        sleeve.images()
        sleeve.scalar("Side",side)
        gpu.quad(x-side*.62f,y-side*.62f,side*1.24f,side*1.24f)
    }
    private fun Gpu.Program.setupImage() {
        use()
        pair("ScreenSize",w.toFloat(),h.toFloat())
        glUniformMatrix4fv(loc("Transform"),false,matrix)
    }
    override fun pill(bounds:LayoutBounds)=glass(bounds,bounds.height/2,.54f)
    override fun round(x:Float,y:Float,w:Float,h:Float,color:Int,opacity:Float) {
        if(w<1 || opacity<=0) return
        shape.setup()
        shape.color("Bounds",x,y,w,h)
        shape.scalar("Radius",minOf(w,h)/2)
        shape.color("FillColor",channel(color,16),channel(color,8),channel(color,0),opacity)
        gpu.quad(x,y,w,h)
    }
    override fun clip(bounds:LayoutBounds?) {
        if(bounds==null) { glDisable(GL_SCISSOR_TEST); return }
        glEnable(GL_SCISSOR_TEST)
        val k=matrix[0]
        glScissor((matrix[12]+bounds.x*k).toInt(),(h-matrix[13]-bounds.bottom*k).toInt(),
            (bounds.width*k).toInt(),(bounds.height*k).toInt())
    }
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
