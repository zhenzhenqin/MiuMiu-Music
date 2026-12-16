package miumiu

import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.Callbacks.glfwFreeCallbacks
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL32C.*
import java.nio.file.Files
import java.nio.file.Path

class DesktopPlatform(val window:Long) {
    private val fw=IntArray(1)
    private val fh=IntArray(1)
    val w get()=fw[0]
    val h get()=fh[0]
    val scene=Scene()
    private var mx=-1f
    private var my=-1f
    private var dirty=true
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
        dirty=true
    }
    init {
        glfwSetWindowSizeLimits(window,640,400,GLFW_DONT_CARE,GLFW_DONT_CARE)
        glfwSetCursorPosCallback(window) { _,x,y -> pointer(x,y) }
        glfwSetCursorEnterCallback(window) { _,inside -> if(!inside) { mx=-1f; dirty=true } }
        glfwSetMouseButtonCallback(window) { _,button,action,_ ->
            if(button==GLFW_MOUSE_BUTTON_LEFT && action==GLFW_PRESS) scene.click(mx,my)
            dirty=true
        }
        glfwSetKeyCallback(window) { _,key,_,action,_ ->
            if(action==GLFW_PRESS) when(key) {
                GLFW_KEY_ESCAPE -> glfwSetWindowShouldClose(window,true)
                GLFW_KEY_SPACE -> scene.playing=!scene.playing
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
    fun loop(renderer:Renderer) {
        var time=0f
        var last=glfwGetTime()
        while(!glfwWindowShouldClose(window)) {
            glfwPollEvents()
            measure()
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
            glfwSwapBuffers(window)
            // Vsync may be 120/144 Hz. Bound animation work even there.
            val remaining=1.0/60.0-(glfwGetTime()-now)
            if(remaining>0) java.util.concurrent.locks.LockSupport.parkNanos((remaining*1e9).toLong())
            dirty=false
        }
    }
}

fun main(args:Array<String>) {
    System.setProperty("java.awt.headless","true")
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
        val host=DesktopPlatform(win)
        Gpu().use { gpu ->
            gpu.init()
            val renderer=Renderer(gpu)
            when(args.firstOrNull()) {
                "--verify" -> verifyWindow(host,renderer,gpu,root)
                "--capture" -> capture(host,renderer,gpu,root)
                else -> host.loop(renderer)
            }
        }
    } finally {
        if(win!=0L) {
            glfwFreeCallbacks(win)
            glfwDestroyWindow(win)
        }
        glfwTerminate()
    }
}
