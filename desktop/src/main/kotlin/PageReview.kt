package miumiu

import miumiu.audio.Status
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.opengl.GL32C.*
import java.io.Closeable
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption.*
import javax.imageio.ImageIO

/** Explicit local fixture mode only. Sound, timeline and frames use the real player. */
class PageReview(private val gpu:Gpu,private val root:Path,record:Boolean):PageMonitor,Closeable {
    val paths=listOf("amber.mp3","tide.flac","center.ogg","missing.wav","broken.wav","local.wav","short.wav")
        .map { root.resolve("songs").resolve(it) }
    private val stream=if(record) FileChannel.open(root.resolve("review.bgra"),WRITE,CREATE,TRUNCATE_EXISTING) else null
    private val buffer=if(record) org.lwjgl.BufferUtils.createByteBuffer(1280*800*4) else null
    private var stage=0
    private var since=glfwGetTime()
    private var firstAccent=0
    private var firstPosition=0L
    private var baseline=0
    private var switches=0
    private var frames=0
    private fun advance() { stage++; since=glfwGetTime() }
    override fun tick(host:DesktopPlatform) {
        val s=host.scene.state
        check(s.status!=Status.ERROR) { "stage=$stage ${s.error}" }
        val delay=glfwGetTime()-since
        check(delay<18) { "Timeout stage=$stage index=${s.index} line=${host.page.activeLine}" }
        if(stream!=null) return
        if(stage==4 && delay>.8 && host.minimized()) {
            check(s.position>firstPosition+400)
            println("minimize playback delta=${s.position-firstPosition}")
            glfwRestoreWindow(host.window)
            advance()
        }
    }
    override fun frame(host:DesktopPlatform) = with(host) {
        val s=scene.state
        val delay=glfwGetTime()-since
        if(stream!=null) {
            if(stage==0 && page.art?.pixels!=null && s.position>=4800 && page.blend>.99f) advance()
            if(stage==0) return@with
            val t=glfwGetTime()-since
            when {
                stage==1 && t>=1 -> { player.toggle(); stage++ }
                stage==2 && t>=2 -> { player.toggle(); stage++ }
                stage==3 && t>=3.6 -> { player.move(1); stage++ }
                stage==4 && t>=5.6 && s.index==1 && s.duration>0 -> { player.seek(.24f); stage++ }
            }
            if(t>=7.5) {
                println("capture frames=$frames elapsed=$t stage=$stage")
                check(stage==5 && s.index==1 && page.art?.track?.file==s.track?.file)
                glfwSetWindowShouldClose(window,true)
                return@with
            }
            if(t*24>=frames) {
                check(w==1280 && h==800)
                val buf=checkNotNull(buffer)
                buf.clear()
                glReadPixels(0,0,w,h,GL_BGRA,GL_UNSIGNED_BYTE,buf)
                while(buf.hasRemaining()) stream.write(buf)
                gpu.verify()
                frames++
            }
            return@with
        }
        fun shot(name:String) {
            check(ImageIO.write(gpu.read(w,h),"png",root.resolve("$name.png").toFile()))
            println("$name ${w}x$h index=${s.index} ms=${s.position} line=${page.activeLine} accent=${page.art?.accent?.toString(16)}")
        }
        val art=page.art ?: return@with
        if(art.track.file!=s.track?.file || s.status==Status.LOADING) return@with
        val settled=page.blend>.995f && delay>.85
        when(stage) {
            0 -> if(s.position>=6600 && settled) {
                check(art.track.title=="落日来信" && art.pixels!=null && page.activeLine==s.position.toInt()/2000)
                firstAccent=art.accent
                baseline=gpu.live()
                shot("lyrics")
                player.toggle()
                advance()
            }
            1 -> if(s.status==Status.PAUSED) { firstPosition=s.position; advance() }
            2 -> if(delay>.4) {
                check(s.position==firstPosition && page.activeLine==firstPosition.toInt()/2000)
                player.seek(.31f)
                advance()
            }
            3 -> if(s.status==Status.PAUSED && delay>.45) {
                check(page.activeLine==6)
                println("pause seek ms=${s.position} line=${page.activeLine}")
                firstPosition=s.position
                player.toggle()
                glfwIconifyWindow(window)
                advance()
            }
            5 -> if(!minimized() && delay>.4) { player.move(1); advance() }
            6 -> if(s.index==1 && s.position>=6500 && settled) {
                check(art.pixels!=null && art.accent!=firstAccent && art.track.artist=="Aster Vale")
                shot("ocean")
                glfwSetWindowSize(window,864,540)
                advance()
            }
            7 -> if(w==864 && settled) {
                shot("small")
                glfwSetWindowSize(window,1280,800)
                player.move(1)
                advance()
            }
            8 -> if(s.index==2 && settled) {
                check(art.track.lyrics.isEmpty() && art.pixels!=null && art.track.album=="山间余晖")
                shot("center")
                player.move(1)
                advance()
            }
            9,10,11 -> if(s.index==stage-6 && settled) {
                check((art.pixels!=null)==(stage==11))
                println("fallback index=${s.index} image=${art.pixels!=null}")
                if(stage==9) shot("placeholder")
                if(stage==11) player.open(paths.take(3)) else player.move(1)
                advance()
            }
            12 -> if(s.outputMicros>80000 && s.index==switches%3 && delay>.15) {
                check(gpu.live()==baseline && art.pixels!=null)
                if(switches==20) {
                    println("switches=20 live=$baseline")
                    player.open(listOf(paths.last()))
                    advance()
                } else { switches++; player.move(1); since=glfwGetTime() }
            }
            13 -> if(s.pcmBytes==176400L && s.status==Status.PLAYING) {
                println("tail close ms=${s.position}")
                glfwSetWindowShouldClose(window,true)
            }
        }
        Unit
    }
    override fun close() { stream?.close() }
}
