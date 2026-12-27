package miumiu

import miumiu.audio.*
import org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window
import java.nio.file.*

/** Only the host HWND owns SMTC. Native callbacks never enter the JVM. */
class Media(private val shell:DesktopShell):AutoCloseable {
    private external fun start(hwnd:Long):Int
    private external fun publish(title:String,artist:String,album:String,state:Int,generation:Long):Boolean
    private external fun poll(generation:Long):Int
    private external fun stop()
    private external fun notice(owner:Long,label:String?):Boolean
    private var shown:Path?=null
    private var visible=false
    var available=false
        private set
    private var enabled=false
    private var last:Track?=null
    private var status=0
    private var generation=-1L
    fun install() {
        try {
            val lib=Path.of(javaClass.protectionDomain.codeSource.location.toURI()).resolveSibling("media.dll")
            if(!Files.isRegularFile(lib)) return
            System.load(lib.toString())
            val result=start(glfwGetWin32Window(shell.host.window))
            available=result==0
            enabled=result==0
            println("SMTC init=$result")
        } catch(_:LinkageError) { println("SMTC unavailable") }
    }
    fun update(state:PlaybackState,art:Artwork?) {
        val track=art?.track ?: state.track
        if(available) {
            val notify=shell.hidden && shell.flag("island")
            if(visible && (!notify || state.status!=Status.PLAYING)) {
                notice(0,null)
                visible=false
            }
            if(!notify || track==null) shown=track?.file
            else if(art!=null && state.status==Status.PLAYING && shown!=track.file) {
                shown=track.file
                val label=listOf(track.title,track.artist).filter { it.isNotBlank() }.joinToString("   ·   ")
                visible=notice(glfwGetWin32Window(shell.host.window),label.take(240))
                if(shell.host.testing) println("island shownWithoutFocus=$visible")
            }
        }
        if(!enabled) return
        val mode=when(state.status) {
            Status.PLAYING -> 1
            Status.PAUSED -> 2
            else -> 0
        }
        if(track!==last || mode!=status || generation!=state.generation) {
            if(!publish(track?.title.orEmpty(),track?.artist.orEmpty(),track?.album.orEmpty(),mode,state.generation)) {
                println("SMTC publish failed")
                close()
                return
            }
            generation=state.generation
            status=mode
            last=track
        }
        repeat(64) {
            val action=when(poll(shell.host.player.state.generation)) {
                -1 -> return
                0 -> Action.PLAY
                1 -> Action.PAUSE
                2 -> Action.STOP
                6 -> Action.NEXT
                7 -> Action.PREV
                else -> return@repeat
            }
            if(status!=0) shell.mediaAction(action)
        }
    }
    override fun close() {
        val remove=available
        val release=enabled
        enabled=false
        available=false
        cleanup({ if(remove) notice(0,null) },{ if(release) stop() })
    }
}
