package miumiu

import miumiu.audio.*
import java.nio.file.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.lwjgl.glfw.Callbacks.glfwFreeCallbacks
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL

private fun until(ok:()->Boolean) {
    val deadline=System.nanoTime()+15_000_000_000L
    while(!ok()) {
        check(System.nanoTime()<deadline)
        Thread.sleep(10)
    }
}

private fun checkCleanup() {
    val ran=mutableListOf<Int>()
    val thrown=runCatching {
        cleanup({ ran+=1;error("first") },{ ran+=2;error("second") },{ ran+=3 })
    }.exceptionOrNull()!!
    check(ran==listOf(1,2,3) && thrown.message=="first" && thrown.suppressed.single().message=="second")
    println("PASS independent release, secondary errors retained")
}

private fun checkImport(root:Path,fixture:Path) {
    val entered=CountDownLatch(1)
    val cancelled=CountDownLatch(1)
    Catalog(root) {
        entered.countDown()
        try { CountDownLatch(1).await() } finally { cancelled.countDown() }
    }.use { catalog ->
        catalog.import(listOf(fixture))
        check(entered.await(3,TimeUnit.SECONDS) && catalog.busy)
    }
    check(cancelled.count==0L)
    check(Thread.getAllStackTraces().keys.none { it.isAlive && it.name.startsWith("library-") })
    println("PASS shutdown during import")
}

private fun checkCommands(fixture:Path) {
    val player=PlaybackController()
    player.use { p ->
        p.volume(.01f)
        p.open(List(3){fixture})
        until { p.state.position>50 }
        repeat(40) { p.move(1) }
        check(p.state.index==1 && p.state.generation==41L)
        repeat(50) { p.setPaused(true);p.setPaused(false) }
        until { p.state.status==Status.PLAYING && p.state.position>60 }
        p.setPaused(true)
        until { p.state.status==Status.PAUSED }
        p.setPaused(false)
        until { p.state.status==Status.PLAYING && p.state.position>100 }
    }
    check(player.released)
    println("PASS rapid pause resume, 40 skips and playback shutdown")
}

fun main(args:Array<String>) {
    val root=Files.createTempDirectory(Path.of(args.single()),"miumiu-stability-")
    val songs=Files.createDirectory(root.resolve("samples"))
    val sample=Path.of(args.single()).resolve("short.wav")
    try {
        checkCleanup()
        checkImport(root,sample)
        checkCommands(sample)
        // Generated fixtures only. Hard links avoid 1501 copies of the same PCM.
        val second=Files.copy(sample,root.resolve("second.wav"))
        repeat(1501) { i ->
            Files.createLink(songs.resolve("微光 Morning $i.wav"),if(i<750) sample else second)
        }
        Catalog(root).use { c ->
            c.import(listOf(songs))
            until { !c.busy }
            check(c.state.tracks.size==1500)
        }
        check(glfwInit())
        try {
            glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2)
            glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE)
            val w=glfwCreateWindow(640,400,"miumiu test",0,0)
            check(w!=0L)
            try {
                glfwMakeContextCurrent(w)
                GL.createCapabilities()
                PlaybackController().use { player ->
                    val host=DesktopPlatform(w,player,root)
                    try {
                        host.browser.go(1)
                        host.browser.search=true
                        val callback=checkNotNull(glfwSetCharCallback(w,null))
                        glfwSetCharCallback(w,callback)
                        "微光 mo".codePoints().forEach { callback.invoke(w,it) }
                        check(host.browser.query=="微光 mo" && host.browser.results().size==1500)
                        println("PASS 1501 imported, capped and restored 1500, Chinese GLFW input + search")
                        host.shell.media.install()
                        check(!host.shell.media.available)
                        println("PASS missing bridge on test classpath")
                        val dll=Path.of("build/media/media.dll").toAbsolutePath()
                        if(Files.isRegularFile(dll)) {
                            System.load(dll.toString())
                            val start=Media::class.java.getDeclaredMethod("start",Long::class.javaPrimitiveType)
                            start.isAccessible=true
                            val code=start.invoke(host.shell.media,0L) as Int
                            try {
                                check(code!=0)
                                println("PASS native rejects null HWND, HRESULT=$code")
                            } finally {
                                Media::class.java.getDeclaredMethod("stop").apply { isAccessible=true }.invoke(host.shell.media)
                            }
                        }
                        Gpu().use { gpu ->
                            gpu.init()
                            val renderer=Renderer(gpu)
                            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,99)
                            host.shell.request(Action.MINI)
                            check(host.shell.pump(renderer) && host.shell.mini==null)
                            check(host.catalog.message=="Mini 窗口不可用" && glfwGetCurrentContext()==w)
                            gpu.verify()
                            println("PASS unavailable Mini context falls back to main")
                        }
                    } finally { host.shutdown() }
                    host.shell.request(Action.PLAY)
                    check(player.state.status==Status.IDLE)
                }
            } finally { cleanup({ glfwFreeCallbacks(w) },{ glfwDestroyWindow(w) }) }
        } finally { glfwTerminate() }
    } finally {
        Files.newDirectoryStream(songs).use { files -> files.forEach { Files.delete(it) } }
        Files.delete(songs)
        for(file in listOf("library.bin","library.bak","second.wav")) Files.deleteIfExists(root.resolve(file))
        Files.delete(root)
    }
}
