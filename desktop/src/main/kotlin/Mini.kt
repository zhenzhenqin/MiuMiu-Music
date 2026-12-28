package miumiu

import miumiu.audio.Status
import miumiu.audio.Capability
import me.sorihiko.dango.ui.LayoutBounds
import me.sorihiko.dango.musicui.Spring
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.Callbacks.glfwFreeCallbacks
import org.lwjgl.opengl.GL
import kotlin.math.roundToInt

// Independent GL namespace. Only immutable artwork pixels cross between renderers.
class Mini(private val shell:DesktopShell):AutoCloseable {
    private val host=shell.host
    private val mainCaps=GL.getCapabilities()
    private val gpu=Gpu()
    private val width=520
    private val height=166
    private val fw=IntArray(1)
    private val fh=IntArray(1)
    private val pulse=Spring(200f,21f)
    private var x=-1f
    private var y=-1f
    private var drag:Float?=null
    private val scale=FloatArray(1)
    private var pinned=shell.flag("pin")
    val window:Long
    val renderer:Renderer
    init {
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE)
        glfwWindowHint(GLFW_RESIZABLE,GLFW_FALSE)
        glfwWindowHint(GLFW_FLOATING,if(pinned) GLFW_TRUE else GLFW_FALSE)
        window=glfwCreateWindow(width,height,"miumiu · Mini",0,0)
        glfwWindowHint(GLFW_VISIBLE,GLFW_TRUE)
        glfwWindowHint(GLFW_RESIZABLE,GLFW_TRUE)
        glfwWindowHint(GLFW_FLOATING,GLFW_FALSE)
        check(window!=0L)
        try {
            val left=shell.number("x")
            val top=shell.number("y")
            val monitors=glfwGetMonitors()!!
            val areas=List(monitors.limit()) { i ->
                val a=IntArray(1);val b=IntArray(1);val w=IntArray(1);val h=IntArray(1)
                glfwGetMonitorWorkarea(monitors[i],a,b,w,h)
                intArrayOf(a[0],b[0],w[0],h[0])
            }
            val area=areas.find { left in it[0] until it[0]+it[2] && top in it[1] until it[1]+it[3] } ?: areas.first()
            val (a,b,w,h)=area
            glfwSetWindowPos(window,left.coerceIn(a,maxOf(a,a+w-width)),top.coerceIn(b+42,maxOf(b+42,b+h-height)))
            fun size(f:Float) {
                glfwSetWindowSize(window,(width*f).roundToInt(),(height*f).roundToInt())
            }
            glfwGetWindowContentScale(window,scale,null as FloatArray?)
            size(scale[0])
            glfwSetWindowPos(window,left.coerceIn(a+8,maxOf(a+8,a+w-(width*scale[0]).roundToInt()-8)),
                top.coerceIn(b+64,maxOf(b+64,b+h-(height*scale[0]).roundToInt()-8)))
            glfwSetWindowContentScaleCallback(window) { _,f,_ -> size(f) }
            glfwSetCursorPosCallback(window) { _,px,py ->
                glfwGetWindowSize(window,fw,fh)
                x=px.toFloat()*width/fw[0]; y=py.toFloat()*height/fh[0]
                if(drag!=null) drag=fraction()
            }
            glfwSetCursorEnterCallback(window) { _,inside -> if(!inside) y=-1f }
            glfwSetMouseButtonCallback(window) { _,key,action,_ ->
                if(key==GLFW_MOUSE_BUTTON_LEFT) {
                    if(action==GLFW_PRESS && host.player.state.supports(Capability.SEEK) && x in 138f..500f && y in 72f..100f) drag=fraction()
                    if(action==GLFW_RELEASE) release()
                }
            }
            glfwSetKeyCallback(window) { _,k,_,action,_ ->
                if(action==GLFW_PRESS) when(k) {
                    GLFW_KEY_ESCAPE,GLFW_KEY_M -> shell.request(Action.MAIN)
                    GLFW_KEY_SPACE -> shell.request(Action.TOGGLE)
                    GLFW_KEY_LEFT -> shell.request(Action.PREV)
                    GLFW_KEY_RIGHT -> shell.request(Action.NEXT)
                    GLFW_KEY_P -> pin()
                }
            }
            glfwMakeContextCurrent(window)
            GL.createCapabilities()
            glfwSwapInterval(1)
            gpu.init()
            renderer=Renderer(gpu,width,height)
            glfwShowWindow(window)
        } catch(e:Throwable) {
            try { close() } catch(t:Throwable) { e.addSuppressed(t) }
            throw e
        }
    }
    private fun fraction()=((x-148)/342).coerceIn(0f,1f)
    internal fun pin() {
        pinned=!pinned
        glfwSetWindowAttrib(window,GLFW_FLOATING,if(pinned) GLFW_TRUE else GLFW_FALSE)
        shell.set("pin",pinned)
    }
    internal fun click(px:Float,py:Float) {
        x=px; y=py
        if(host.player.state.supports(Capability.SEEK) && x in 138f..500f && y in 72f..100f) drag=fraction()
        release()
    }
    private fun release() {
        val seek=drag
        drag=null
        when {
            seek!=null -> host.catalog.transport { host.player.seek(seek) }
            y in 10f..55f && x in 390f..448f -> pin()
            y in 10f..55f && x in 449f..517f -> shell.request(Action.MAIN)
            y in 103f..158f && x in 238f..399f ->
                shell.request(when { x<292 -> Action.PREV; x<346 -> Action.TOGGLE; else -> Action.NEXT })
        }
    }
    fun draw(time:Float,dt:Float) {
        glfwGetFramebufferSize(window,fw,fh)
        if(minOf(fw[0],fh[0])<1) return
        val target=if(y in 105f..154f && x in 292f..346f) 1f else 0f
        if(host.catalog.state.reduced) pulse.x=0f else pulse.step(target,dt)
        renderer.page(fw[0],fh[0],time,host.scene,host.page,host.browser,this)
    }
    fun paint(canvas:Renderer)=with(canvas) {
        val page=host.page
        val scene=host.scene
        val s=scene.state
        val accent=page.art?.accent ?: WHITE
        cover(74f,83f,112f)
        fun text(t:String,x:Int,y:Int,n:Int,w:Int,a:Float=1f,b:Boolean=false,c:Boolean=false) =
            stamp(ink.text(t,n,w,b),x.toFloat(),y.toFloat(),a,center=c)
        text(if(s.status==Status.ERROR) s.error else s.online?.title ?: page.display?.title ?: "miumiu",148,31,18,234,b=true)
        text(s.online?.artist ?: page.display?.artist?.ifBlank { "本地音乐" } ?: "返回主窗口选择音乐",148,57,14,240,.72f)
        if(pinned) round(392f,16f,55f,30f,WHITE,.2f)
        text(if(pinned) "已置顶" else "置顶",419,31,13,55,if(pinned) 1f else .78f,c=true)
        text("主窗口",479,31,13,56,.9f,c=true)
        val p=drag ?: scene.progress
        round(148f,84f,342f,4f,WHITE,.23f)
        round(148f,84f,342*p,4f,accent,1f)
        if(s.supports(Capability.SEEK)) round(143f+342*p,81f,10f,10f,WHITE,1f)
        text(scene.clock((s.duration*p).toLong()),148,129,13,64,.8f)
        text(scene.clock(s.duration),470,129,13,64,.8f,c=true)
        pill(LayoutBounds(238f,104f,162f,50f))
        val r=19f+2*pulse.x
        round(319-r,129-r,2*r,2*r,WHITE,.97f)
        stamp(ink.icon(Symbol.PREV),265f,129f,alpha=if(s.supports(Capability.PREVIOUS)) 1f else .32f,scale=.84f)
        stamp(ink.icon(if(s.status==Status.PLAYING) Symbol.PAUSE else Symbol.PLAY),319f,129f,alpha=if(s.supports(Capability.TOGGLE)) 1f else .32f,scale=.84f,color=0x1b1b22)
        stamp(ink.icon(Symbol.NEXT),373f,129f,alpha=if(s.supports(Capability.NEXT)) 1f else .32f,scale=.84f)
    }
    fun capture()=gpu.read(fw[0],fh[0])
    override fun close() {
        cleanup({
            val a=IntArray(1); val b=IntArray(1)
            glfwGetWindowPos(window,a,b)
            if(glfwGetWindowAttrib(window,GLFW_ICONIFIED)==0) shell.position(a[0],b[0])
        },{ if(glfwGetCurrentContext()==window) gpu.close() },
            { glfwMakeContextCurrent(host.window) },{ GL.setCapabilities(mainCaps) },
            { glfwFreeCallbacks(window) },{ glfwDestroyWindow(window) })
    }
}
