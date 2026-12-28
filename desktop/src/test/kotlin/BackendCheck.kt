package miumiu

import miumiu.audio.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.nio.file.Path
import java.nio.file.Files
import javax.imageio.ImageIO
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.Callbacks.glfwFreeCallbacks
import org.lwjgl.opengl.GL

private class MockControl(val confirm:Boolean=true,val onClose:()->Unit={}):OfficialControl {
    val commands=mutableListOf<PlayerCommand>()
    var cancellations=0
    var closed=false
    override fun submit(command:PlayerCommand) { check(!closed);commands+=command }
    override fun cancelPending() { cancellations++ }
    override val released get()=closed && confirm
    override fun close() { onClose(); closed=true }
}

fun main() {
    val control=MockControl()
    val remote=NeteaseBackend(control)
    val track=OnlineTrack("sample-a","测试曲目","模拟歌手","测试专辑")
    val playing=SessionUpdate(3,AccountStatus.AUTHORIZED,track,Status.PLAYING,2400,9000,
        setOf(Capability.TOGGLE,Capability.NEXT,Capability.SEEK))
    PlaybackController(remote).use { p ->
        check(p.account==AccountStatus.DISCONNECTED)
        remote.accept(SessionUpdate(1,AccountStatus.SIGNED_OUT))
        check(p.account==AccountStatus.SIGNED_OUT)
        remote.accept(SessionUpdate(2,AccountStatus.WAITING))
        check(p.account==AccountStatus.WAITING)
        p.toggle()
        p.open(listOf(Path.of("never-read.wav")))
        check(control.commands.isEmpty())
        remote.accept(playing)
        check(p.state.online==track && p.state.track==null && p.state.position==2400L && p.state.hasTrack)
        check(Thread.getAllStackTraces().keys.none { it.name=="miumiu-audio" })
        p.move(-1); p.repeatOne(); p.stop(); p.volume(.5f)
        check(control.commands.isEmpty())
        p.move(1);p.toggle();p.seek(.75f)
        check(control.commands.map { it.capability }==listOf(Capability.NEXT,Capability.TOGGLE,Capability.SEEK))
        check(p.state.position==2400L) // Commands cannot invent progress.
        remote.accept(playing.copy(revision=4,status=Status.PAUSED,position=6750,duration=0))
        p.seek(.2f)
        check(!p.state.supports(Capability.SEEK) && control.commands.size==3)
        remote.accept(playing)
        check(p.state.status==Status.PAUSED && p.state.position==6750L)
        remote.accept(SessionUpdate(5,AccountStatus.EXPIRED))
        check(p.state.error.contains("重新授权") && p.state.online==null)
        remote.accept(playing.copy(revision=6))
        p.toggle()
        check(p.account==AccountStatus.EXPIRED && control.commands.size==3)
    }
    check(control.closed && remote.released)
    for(reason in listOf(AccountStatus.FAILED,AccountStatus.LOGGED_OUT,AccountStatus.LIMITED,
        AccountStatus.OFFLINE,AccountStatus.SIGNED_OUT,AccountStatus.DISCONNECTED)) {
        val sink=MockControl()
        NeteaseBackend(sink).use {
            it.accept(playing)
            it.accept(SessionUpdate(4,reason))
            it.accept(playing.copy(revision=5))
            it.move(1)
            check(it.account==reason && sink.cancellations==1 && sink.commands.isEmpty())
        }
    }
    checkHandoff(playing)
    checkAccountPage()
    println("PASS simulated account states, metadata, dynamic capabilities, stale updates, revocation, no local decoder")
}

private fun checkHandoff(first:SessionUpdate) {
    val entered=CountDownLatch(1)
    val resume=CountDownLatch(1)
    val sink=MockControl { entered.countDown(); check(resume.await(4,TimeUnit.SECONDS)) }
    val original=NeteaseBackend(sink)
    PlaybackController(original).use { p ->
        original.accept(first)
        val generation=p.state.generation
        original.accept(first.copy(revision=4,position=3050,status=Status.PAUSED))
        check(p.state.generation==generation && p.state.position==3050L)
        val second=first.copy(revision=5,playInstance=1,track=first.track!!.copy(id="sample-b"))
        original.accept(second)
        original.accept(first.copy(revision=10))
        original.accept(first.copy(revision=11,playInstance=1))
        check(p.state.generation==generation+1 && p.state.online==second.track)
        original.accept(second.copy(revision=6,playInstance=2,position=0))
        check(p.state.generation==generation+2 && p.state.position==0L)
        original.accept(SessionUpdate(7,AccountStatus.EXPIRED))
        lateinit var fresh:NeteaseBackend
        val switch=p.switchBackend {
            check(original.released)
            NeteaseBackend(MockControl()).also { fresh=it }
        }
        check(entered.await(2,TimeUnit.SECONDS))
        check(p.state.status==Status.LOADING && p.state.capabilities.isEmpty())
        p.toggle()
        check(!p.switchBackend { error("parallel handoff") }.get())
        resume.countDown()
        check(switch.get(3,TimeUnit.SECONDS) && sink.commands.isEmpty())
        fresh.accept(second.copy(revision=1))
        original.accept(first.copy(revision=99))
        check(p.state.online==second.track && p.state.generation>generation+2 && original.state.online==null)
        check(!p.switchBackend { throw IllegalStateException("fixture initialization failure") }.get(3,TimeUnit.SECONDS))
        check(p.state.status==Status.ERROR && fresh.released)
        check(p.switchBackend { LocalBackend() }.get(3,TimeUnit.SECONDS))
        check(p.state.status==Status.IDLE && p.account==AccountStatus.DISCONNECTED)
    }
    val failed=PlaybackController(NeteaseBackend(MockControl(confirm=false)))
    var started=false
    check(!failed.switchBackend { started=true; LocalBackend() }.get(3,TimeUnit.SECONDS))
    check(!started && failed.state.status==Status.ERROR && failed.state.capabilities.isEmpty())
    check(runCatching { failed.close() }.isFailure && !failed.released)
    check(!failed.switchBackend { error("closed") }.get())
    println("PASS play instance, stale revision, explicit reconnect, exclusive handoff, fail closed")
}

private fun checkAccountPage() {
    val root=Path.of("build","account-check")
    Files.createDirectories(root)
    check(glfwInit())
    try {
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2)
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE)
        val window=glfwCreateWindow(1280,800,"miumiu",0,0)
        check(window!=0L)
        try {
            glfwMakeContextCurrent(window)
            GL.createCapabilities()
            PlaybackController().use { player ->
                val host=DesktopPlatform(window,player,root)
                try {
                    Gpu().use { gpu ->
                        gpu.init()
                        val canvas=Renderer(gpu)
                        fun draw()=canvas.page(1280,800,0f,host.scene,host.page,host.browser)
                        draw()
                        host.browser.click(234f,58f)
                        check(host.browser.tab==4 && player.account==AccountStatus.DISCONNECTED)
                        draw()
                        check(ImageIO.write(gpu.read(1280,800),"png",root.resolve("account.png").toFile()))
                        host.browser.click(640f,58f)
                        check(host.browser.tab==1)
                        println("PASS account navigation, disconnected framebuffer")
                    }
                } finally { host.shutdown() }
            }
        } finally { glfwFreeCallbacks(window);glfwDestroyWindow(window) }
    } finally { glfwTerminate() }
}
