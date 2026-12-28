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

class DesktopPlatform(val window:Long,val player:PlaybackController,root:Path) {
    private val fw=IntArray(1)
    private val fh=IntArray(1)
    val w get()=fw[0]
    val h get()=fh[0]
    val scene=Scene()
    val page=Immersive()
    private val library=LibraryArt()
    val catalog=Catalog(root)
    val shell=DesktopShell(this,root)
    val browser=Browser(catalog,player,::choose,shell)
    fun refresh() { dirty=true }
    private var lastPlayed:Path?=null
    var testing=false
    private var unmuted=.35f
    private var mx=-1f
    private var my=-1f
    private var dirty=true
    @Volatile private var picker:FileDialog?=null
    @Volatile private var directoryPicker:javax.swing.JFileChooser?=null
    @Volatile private var shuttingDown=false
    private var adjustVolume=false
    private fun choose(folder:Boolean=false):Unit {
        EventQueue.invokeLater {
        if(picker!=null || directoryPicker!=null || shuttingDown) return@invokeLater
        if(folder) {
            val chooser=javax.swing.JFileChooser()
            chooser.fileSelectionMode=javax.swing.JFileChooser.DIRECTORIES_ONLY
            directoryPicker=chooser
            try {
                if(chooser.showOpenDialog(null)==javax.swing.JFileChooser.APPROVE_OPTION && !shuttingDown)
                    catalog.import(listOf(chooser.selectedFile.toPath()))
            } finally { directoryPicker=null }
            return@invokeLater
        }
        val dialog=FileDialog(null as java.awt.Frame?, "打开本地音乐",FileDialog.LOAD)
        picker=dialog
        try {
            dialog.isMultipleMode=true
            dialog.isVisible=true
            if(!shuttingDown) catalog.import(dialog.files.map { it.toPath() },player::open)
        } finally { dialog.dispose(); picker=null }
    }
    }
    fun shutdown() {
        shuttingDown=true
        cleanup({
            EventQueue.invokeAndWait { cleanup({ picker?.dispose() },{ directoryPicker?.cancelSelection() }) }
        },shell::close,catalog::close,library::close)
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
        browser.mx=mx; browser.my=my
        page.pointer(mx,my)
        if(scene.dragging!=null) scene.dragging=fraction()
        if(adjustVolume) player.volume((mx-983)/34)
        dirty=true
    }
    private fun fraction()=(if(browser.tab==3) (mx-441)/382 else (mx-727)/214).coerceIn(0f,1f)
    init {
        player.volume(catalog.state.volume)
        glfwSetScrollCallback(window) { _,_,dy ->
            if(browser.tab==1) browser.offset=(browser.offset-dy.toInt()).coerceIn(0,browser.scrollMax)
            dirty=true
        }
        glfwSetCharCallback(window) { _,cp ->
            if(browser.search && browser.query.length<80) {
                browser.query+=String(Character.toChars(cp)); browser.offset=0; dirty=true
            }
        }
        glfwSetWindowSizeLimits(window,640,400,GLFW_DONT_CARE,GLFW_DONT_CARE)
        glfwSetCursorPosCallback(window) { _,x,y -> pointer(x,y) }
        glfwSetCursorEnterCallback(window) { _,inside -> if(!inside) { mx=-1f; page.pointer(mx,my); dirty=true } }
        glfwSetMouseButtonCallback(window) { _,button,action,_ ->
            if(!testing && button==GLFW_MOUSE_BUTTON_LEFT) {
                if(browser.tab!=3) {
                    if(action==GLFW_PRESS && player.state.supports(Capability.SEEK) && my in 686f..734f && mx in 718f..950f) scene.dragging=fraction()
                    if(action==GLFW_RELEASE) {
                        scene.dragging?.let { catalog.transport { player.seek(it) } } ?: browser.click(mx,my)
                        scene.dragging=null
                    }
                } else if(action==GLFW_PRESS) {
                    page.pressed=page.focus
                    when {
                        player.state.supports(Capability.SEEK) && my in 688f..732f && mx in 430f..832f -> scene.dragging=((mx-441)/382).coerceIn(0f,1f)
                        player.state.supports(Capability.VOLUME) && my in 688f..732f && mx in 981f..1022f -> {
                            adjustVolume=true
                            player.volume((mx-983)/34)
                        }
                    }
                } else {
                    if(page.focus==page.pressed && !adjustVolume && scene.dragging==null) when(page.focus) {
                        Control.OPEN -> choose()
                        Control.BACK -> browser.back()
                        Control.PREV -> catalog.transport { player.move(-1) }
                        Control.NEXT -> catalog.transport { player.move(1) }
                        Control.REPEAT -> player.repeatOne()
                        Control.PLAY -> if(!player.state.hasTrack) choose() else catalog.transport { player.toggle() }
                        Control.SOUND -> {
                            val v=player.state.volume
                            if(v>0) unmuted=v
                            player.volume(if(v>0) 0f else unmuted)
                        }
                        null -> if(!player.state.hasTrack && mx in 440f..840f && my in 110f..625f) choose()
                    }
                    page.pressed=null
                    scene.dragging?.let { catalog.transport { player.seek(it) } }
                    scene.dragging=null
                    adjustVolume=false
                }
            }
            dirty=true
        }
        glfwSetDropCallback(window) { _,count,names ->
            catalog.import(List(count) { Path.of(GLFWDropCallback.getName(names,it)) },player::open)
        }
        glfwSetKeyCallback(window) { _,key,_,action,_ ->
            if(browser.search) {
                if(action!=GLFW_RELEASE) when(key) {
                    GLFW_KEY_BACKSPACE -> if(browser.query.isNotEmpty()) browser.query=browser.query.dropLast(1)
                    GLFW_KEY_V -> if(glfwGetKey(window,GLFW_KEY_LEFT_CONTROL)==GLFW_PRESS ||
                        glfwGetKey(window,GLFW_KEY_RIGHT_CONTROL)==GLFW_PRESS) {
                        browser.query=(browser.query+glfwGetClipboardString(window).orEmpty().lineSequence().first()).take(80)
                        browser.offset=0
                    }
                    GLFW_KEY_ESCAPE,GLFW_KEY_ENTER -> browser.search=false
                }
            } else if(action==GLFW_PRESS) when(key) {
                GLFW_KEY_ESCAPE -> when(browser.tab) {
                    3 -> browser.back()
                    4 -> browser.go(0)
                    else -> glfwSetWindowShouldClose(window,true)
                }
                GLFW_KEY_SPACE -> catalog.transport { player.toggle() }
                GLFW_KEY_ENTER -> if(browser.tab==3) browser.back() else if(player.state.hasTrack) browser.go(3)
                GLFW_KEY_M -> shell.request(Action.MINI)
                GLFW_KEY_O -> choose()
                GLFW_KEY_R -> player.repeatOne()
                GLFW_KEY_S -> catalog.transport { player.stop() }
                GLFW_KEY_LEFT -> catalog.transport { player.move(-1) }
                GLFW_KEY_RIGHT -> catalog.transport { player.move(1) }
                GLFW_KEY_UP -> player.volume(player.state.volume+.05f)
                GLFW_KEY_DOWN -> player.volume(player.state.volume-.05f)
                GLFW_KEY_B -> catalog.change { it.copy(dynamic=!it.dynamic) }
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
    fun loop(renderer:Renderer,monitor:PageMonitor?=null) {
        testing=monitor is LibraryReview || monitor is DesktopCheck
        var lastAccount=player.account
        var lastState=catalog.state
        var revision=-1
        var busy=false
        var time=0f
        var last=glfwGetTime()
        while(true) {
            glfwPollEvents()
            if(!shell.pump(renderer)) break
            measure()
            val snapshot=player.state
            if(player.account!=lastAccount) { lastAccount=player.account; dirty=true }
            if(snapshot!=scene.state) { scene.state=snapshot; dirty=true }
            val st=catalog.state
            if(st!==lastState || revision!=catalog.revision || busy!=catalog.busy) {
                dirty=true; lastState=st; revision=catalog.revision; busy=catalog.busy
            }
            val song=snapshot.track
            if((monitor==null || monitor is LibraryReview) && song!=null && snapshot.outputMicros>0 && song.file!=lastPlayed) {
                lastPlayed=song.file
                catalog.played(song)
            }
            monitor?.tick(this)
            val mini=shell.mini
            val art=library.poll(snapshot.track)
            shell.media.update(snapshot,art)
            if(shell.hidden) renderer.suspendBackdrop()
            if(shell.hidden || (if(mini==null) minimized() || w==0 || h==0 else glfwGetWindowAttrib(mini.window,GLFW_ICONIFIED)!=0)) {
                glfwWaitEventsTimeout(.25)
                continue
            }
            val now=glfwGetTime()
            val dt=(now-last).toFloat().coerceAtMost(.05f)
            last=now
            val moving=st.dynamic && !st.reduced && snapshot.status==Status.PLAYING
            if(moving) time+=dt
            if(mini==null && (monitor==null || monitor is PerformanceRun) && !browser.animating && !dirty && !moving && !page.animating && page.art===art) {
                glfwWaitEventsTimeout(.20)
                continue
            }
            page.update(snapshot,art,dt,st.reduced)
            if(mini!=null) mini.draw(time,dt) else renderer.page(w,h,time,scene,page,browser)
            monitor?.frame(this)
            glfwSwapBuffers(mini?.window ?: window)
            // Vsync may be 120/144 Hz. Bound animation work even there.
            val remaining=1.0/(if(mini!=null) 30.0 else 60.0)-(glfwGetTime()-now)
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
            val host=DesktopPlatform(win,player,root)
            try {
                Gpu().use { gpu ->
                    gpu.init()
                    val renderer=Renderer(gpu)
                    if(args.firstOrNull() in listOf("--review","--record","--snapshot","--soak")) host.browser.go(3)
                    try {
                        when(args.firstOrNull()) {
                            "--library-check","--library-restore" -> host.loop(renderer,LibraryReview(gpu,root,args[0]=="--library-restore"))
                            "--review","--record" -> PageReview(gpu,root,args[0]=="--record").use {
                                player.open(it.paths)
                                host.loop(renderer,it)
                            }
                            "--performance" -> {
                                host.shell.install()
                                host.loop(renderer,PerformanceRun(root,args[1],player))
                            }
                            "--desktop-check" -> {
                                host.shell.install()
                                player.volume(.03f)
                                player.open(listOf("amber.mp3","tide.flac").map { root.resolve("songs").resolve(it) })
                                val review=DesktopCheck(gpu,root)
                                host.loop(renderer,review)
                                review.verify()
                            }
                            "--verify" -> verifyWindow(host,renderer,gpu,root)
                            "--capture" -> capture(host,renderer,gpu,root)
                            "--soak","--snapshot" -> {
                                player.open(listOf(Path.of(args[1])))
                                host.loop(renderer,WindowCheck(gpu,root,args[0]=="--soak"))
                            }
                            else -> {
                                host.shell.install()
                                if(args.isNotEmpty()) host.catalog.import(args.map { Path.of(it) },player::open)
                                host.loop(renderer)
                            }
                        }
                    } finally { host.shell.dismiss() }
                }
            } finally { host.shutdown() }
        }
    } finally {
        cleanup({ if(win!=0L) glfwFreeCallbacks(win) },
            { if(win!=0L) glfwDestroyWindow(win) },::glfwTerminate)
    }
}
