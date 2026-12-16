package miumiu

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWDropCallback
import miumiu.audio.*
import java.awt.EventQueue
import java.awt.FileDialog
import org.lwjgl.glfw.Callbacks.glfwFreeCallbacks
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL32C.*
import java.nio.file.Files
import java.nio.file.Path

class DesktopPlatform(val window:Long,val player:PlaybackController) {
    private val fw=IntArray(1)
    private val fh=IntArray(1)
    val w get()=fw[0]
    val h get()=fh[0]
    val scene=Scene()
    private var mx=-1f
    private var my=-1f
    private var dirty=true
    @Volatile private var picker:FileDialog?=null
    @Volatile private var shuttingDown=false
    private var adjustVolume=false
    private fun choose() = EventQueue.invokeLater {
        if(picker!=null || shuttingDown) return@invokeLater
        val dialog=FileDialog(null as java.awt.Frame?, "打开本地音乐",FileDialog.LOAD)
        picker=dialog
        try {
            dialog.isMultipleMode=true
            dialog.isVisible=true
            player.open(dialog.files.map { it.toPath() })
        } finally { dialog.dispose(); picker=null }
    }
    fun shutdown() {
        shuttingDown=true
        EventQueue.invokeLater { picker?.dispose() }
    }
    fun measure()=glfwGetFramebufferSize(window,fw,fh)
    private fun pointer(x:Double,y:Double) {
        measure()
        val ww=IntArray(1)
        val wh=IntArray(1)
        glfwGetWindowSize(window,ww,wh)
        if(minOf(w,h,ww[0],wh[0])<=0) return
        val k=minOf(w/1280f,h/800f)
        mx=(x.toFloat()*w/ww[0]-w/2f)/k+640
        my=(y.toFloat()*h/wh[0]-h/2f)/k+400
        if(scene.dragging!=null) scene.dragging=((mx-510)/260).coerceIn(0f,1f)
        if(adjustVolume) player.volume((mx-745)/70)
        dirty=true
    }
    init {
        glfwSetWindowSizeLimits(window,640,400,GLFW_DONT_CARE,GLFW_DONT_CARE)
        glfwSetCursorPosCallback(window) { _,x,y -> pointer(x,y) }
        glfwSetCursorEnterCallback(window) { _,inside -> if(!inside) { mx=-1f; dirty=true } }
        glfwSetMouseButtonCallback(window) { _,button,action,_ ->
            if(button==GLFW_MOUSE_BUTTON_LEFT) {
                if(action==GLFW_PRESS) when {
                    my in 695f..747f && mx in 425f..555f -> choose()
                    my in 695f..747f && mx in 570f..710f -> player.repeatOne()
                    my in 695f..747f && mx in 730f..830f -> {
                        adjustVolume=true
                        player.volume((mx-745)/70)
                    }
                    my in 640f..667f && mx in 498f..782f -> scene.dragging=((mx-510)/260).coerceIn(0f,1f)
                    my in 598f..639f && mx in 505f..775f -> when {
                        mx<605 -> player.move(-1)
                        mx>675 -> player.move(1)
                        else -> player.toggle()
                    }
                } else {
                    scene.dragging?.let { player.seek(it) }
                    scene.dragging=null
                    adjustVolume=false
                }
            }
            dirty=true
        }
        glfwSetDropCallback(window) { _,count,names ->
            player.open(List(count) { Path.of(GLFWDropCallback.getName(names,it)) })
        }
        glfwSetKeyCallback(window) { _,key,_,action,_ ->
            if(action==GLFW_PRESS) when(key) {
                GLFW_KEY_ESCAPE -> glfwSetWindowShouldClose(window,true)
                GLFW_KEY_SPACE -> player.toggle()
                GLFW_KEY_O -> choose()
                GLFW_KEY_R -> player.repeatOne()
                GLFW_KEY_S -> player.stop()
                GLFW_KEY_LEFT -> player.move(-1)
                GLFW_KEY_RIGHT -> player.move(1)
                GLFW_KEY_UP -> player.volume(player.state.volume+.05f)
                GLFW_KEY_DOWN -> player.volume(player.state.volume-.05f)
                GLFW_KEY_B -> scene.moving=!scene.moving
            }
            dirty=true
        }
        glfwSetFramebufferSizeCallback(window) { _,_,_ ->
            val x=DoubleArray(1)
            val y=DoubleArray(1)
            glfwGetCursorPos(window,x,y)
            pointer(x[0],y[0])
            dirty=true
        }
        glfwSetWindowRefreshCallback(window) { dirty=true }
        glfwSetWindowIconifyCallback(window) { _,_ -> dirty=true }
    }
    fun minimized()=glfwGetWindowAttrib(window,GLFW_ICONIFIED)==GLFW_TRUE
    fun loop(renderer:Renderer,monitor:WindowCheck?=null) {
        var time=0f
        var last=glfwGetTime()
        while(!glfwWindowShouldClose(window)) {
            glfwPollEvents()
            measure()
            val snapshot=player.state
            if(snapshot!=scene.state) { scene.state=snapshot; dirty=true }
            monitor?.tick(this)
            if(minimized() || w==0 || h==0) {
                glfwWaitEventsTimeout(.25)
                continue
            }
            val now=glfwGetTime()
            val dt=(now-last).toFloat().coerceAtMost(.05f)
            last=now
            if(scene.moving) time+=dt
            val hover=scene.pill.contains(mx.toInt(),my.toInt())
            scene.update(dt,hover)
            if(!dirty && !scene.moving && scene.expansion==if(hover) 1f else 0f) {
                glfwWaitEventsTimeout(.25)
                continue
            }
            renderer.render(w,h,time,scene)
            monitor?.frame(this)
            glfwSwapBuffers(window)
            // Vsync may be 120/144 Hz. Bound animation work even there.
            val remaining=1.0/60.0-(glfwGetTime()-now)
            if(remaining>0) java.util.concurrent.locks.LockSupport.parkNanos((remaining*1e9).toLong())
            dirty=false
        }
    }
}

fun main(args:Array<String>) {
    val root=Path.of(System.getenv("MIUMIU_DATA") ?: "D:/MiuMiu/app-data/desktop")
    Files.createDirectories(root)
    System.setProperty("org.lwjgl.system.SharedLibraryExtractPath",root.resolve("natives").toAbsolutePath().toString())
    check(glfwInit())
    var win=0L
    try {
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2)
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE)
        win=glfwCreateWindow(1280,800,"miumiu",0,0)
        check(win!=0L)
        glfwMakeContextCurrent(win)
        GL.createCapabilities()
        glfwSwapInterval(1)
        println("GPU=${glGetString(GL_RENDERER)} GL=${glGetString(GL_VERSION)}")
        PlaybackController().use { player ->
            val host=DesktopPlatform(win,player)
            try {
                Gpu().use { gpu ->
                    gpu.init()
                    val renderer=Renderer(gpu)
                    when(args.firstOrNull()) {
                        "--verify" -> verifyWindow(host,renderer,gpu,root)
                        "--capture" -> capture(host,renderer,gpu,root)
                        "--soak","--snapshot" -> {
                            player.open(listOf(Path.of(args[1])))
                            host.loop(renderer,WindowCheck(gpu,root,args[0]=="--soak"))
                        }
                        else -> {
                            player.open(args.map { Path.of(it) })
                            host.loop(renderer)
                        }
                    }
                }
            } finally { host.shutdown() }
        }
    } finally {
        if(win!=0L) {
            glfwFreeCallbacks(win)
            glfwDestroyWindow(win)
        }
        glfwTerminate()
    }
}
