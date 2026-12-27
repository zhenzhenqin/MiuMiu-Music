package miumiu

import java.nio.file.Path
import miumiu.audio.*
import org.lwjgl.glfw.GLFW.*

/** Isolated performance fixture. Never changes system display, power or volume settings. */
class PerformanceRun(root:Path,private val mode:String,player:PlaybackController):PageMonitor {
    private val launch=glfwGetTime()
    private var start=-1.0
    private var prepared=false
    private var firstFrame=false
    private var step=0
    private var lastBeat=launch
    private var lastOutput=0L
    private var lastReport=-1
    private val songs=listOf("amber.mp3","tide.flac").map { root.resolve("songs").resolve(it) }
    init {
        require(mode in listOf("idle","main","mini","tray","soak"))
        if(mode!="idle") {
            player.volume(.01f)
            player.repeatOne()
            player.open(if(mode=="soak") songs else songs.take(1))
        }
    }
    override fun tick(host:DesktopPlatform) = with(host) {
        val now=glfwGetTime()
        val s=player.state
        check(s.status!=Status.ERROR)
        if(s.outputMicros!=lastOutput) { lastOutput=s.outputMicros; lastBeat=now }
        if(start<0) {
            check(now-launch<30) { "fixture did not start" }
            if(!firstFrame || (mode!="idle" && (page.art==null || s.position<300))) return@with
            if(!prepared) {
                prepared=true
                when(mode) {
                    "mini" -> shell.request(Action.MINI)
                    "tray","soak" -> shell.request(Action.TRAY)
                }
                return@with
            }
            if(mode=="mini" && shell.mini==null) return@with
            if(mode in listOf("tray","soak") && !shell.hidden) return@with
            start=now
            println("READY $mode client=${w}x$h")
        }
        val seconds=(now-start).toInt()
        check(mode=="idle" || now-lastBeat<6) { "audio stalled" }
        check((mode=="mini")== (shell.mini!=null))
        check((mode=="tray" || mode=="soak")==shell.hidden)
        if(mode=="main" && seconds/10>step) {
            if(++step%2==1) browser.go(3) else browser.back()
            refresh()
        }
        if(mode=="soak" && seconds/30>step) {
            step++
            player.move(1)
        }
        if(seconds/60!=lastReport) {
            lastReport=seconds/60
            println("elapsed=$seconds generation=${s.generation} ms=${s.position} steps=$step")
        }
        if(seconds>=if(mode=="soak") 1805 else 365) {
            println("COMPLETE mode=$mode steps=$step")
            shell.request(Action.EXIT)
        }
        Unit
    }
    override fun frame(host:DesktopPlatform) { firstFrame=true }
}
