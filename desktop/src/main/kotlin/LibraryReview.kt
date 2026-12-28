package miumiu

import java.nio.file.*
import miumiu.audio.*
import org.lwjgl.glfw.GLFW.*
import javax.imageio.ImageIO

/** Only run with an isolated MIUMIU_DATA containing generated fixtures under songs/. */
class LibraryReview(private val gpu:Gpu,private val root:Path,private val restore:Boolean):PageMonitor {
    private val folder=root.resolve("songs")
    private var stage=0
    private var start=glfwGetTime()
    private var gen=0L
    private var pos=0L
    private fun next() { stage++; start=glfwGetTime() }
    private fun metadataCheck() {
        val a=Track(folder.resolve("amber.mp3"),"old","artist",lyrics=listOf(Lyric(0,"old line")))
        val b=Track(folder.resolve("tide.flac"))
        val old=Artwork(a)
        val view=Immersive()
        val state=PlaybackState(Status.PLAYING,a,position=3000)
        repeat(25) {
            view.update(state,old,.02f)
            check(view.activeLine==0)
            for(late in listOf(null,old,Artwork(b))) {
                view.update(state.copy(track=b),late,.02f)
                check(view.display?.file==b.file && view.display?.artist=="" && view.activeLine==-1)
            }
        }
        check(!localPath(Path.of("\\\\invalid\\share\\test.mp3")))
        println("metadata delay/stale/failure x25 + UNC PASS")
    }
    override fun tick(host:DesktopPlatform) {
        if(host.minimized() && (stage!=8 || glfwGetTime()-start>1.25)) glfwRestoreWindow(host.window)
        check(glfwGetTime()-start<18) { "timeout stage=$stage count=${host.catalog.state.tracks.size} minimized=${host.minimized()} status=${host.player.state.status} pos=${host.player.state.position}" }
    }
    override fun frame(host:DesktopPlatform) = with(host) {
        fun shot(name:String) {
            check(ImageIO.write(gpu.read(w,h),"png",root.resolve("$name.png").toFile()))
            println("$name position=${scene.state.position} generation=${scene.state.generation} live=${gpu.live()}")
        }
        val s=scene.state
        val st=catalog.state
        val dt=glfwGetTime()-start
        if(restore) {
            check(st.tracks.size==4 && st.recent.size==3 && st.reduced && !st.dynamic && st.volume==.25f)
            println("restart PASS tracks=4 recent=3 settings restored")
            glfwSetWindowShouldClose(window,true)
            return@with
        }
        when(stage) {
            0 -> {
                check(st.tracks.isEmpty())
                metadataCheck()
                catalog.import(listOf(folder))
                next()
            }
            1 -> if(!catalog.busy && st.tracks.size==5) {
                for(q in listOf("Aster","Tidal Atlas","Ocean")) {
                    browser.query=q
                    check(browser.results().single().file.fileName.toString()=="tide.flac")
                }
                browser.query=""
                val names=listOf("center.ogg","tide.flac","amber.mp3")
                player.open(names.map { folder.resolve(it) })
                next()
            }
            2,3 -> if(s.index==stage-2 && s.outputMicros>300000) {
                player.move(1)
                next()
            }
            4 -> if(s.index==2 && s.position>2800 && st.recent.size==3) {
                gen=s.generation; pos=s.position
                shot("home"); browser.click(234f,58f); check(browser.tab==4); next()
            }
            5 -> if(browser.tab==4) {
                check(player.account==AccountStatus.DISCONNECTED)
                shot("account"); browser.click(640f,58f)
            } else if(dt>1.3) {
                check(browser.tab==1)
                shot("library"); browser.click(760f,58f); check(browser.tab==2) { "settings hit=${browser.tab}" }; next()
            }
            6 -> if(dt>.9) {
                check(browser.tab==2) { "settings tab=${browser.tab}" }
                shot("settings"); browser.click(274f,706f); next()
            }
            7 -> if(dt>1.2) {
                check(browser.tab==3 && s.generation==gen && s.position>pos && s.count==3)
                shot("immersive")
                browser.back()
                check(browser.tab==2)
                glfwIconifyWindow(window)
                pos=s.position
                next()
            }
            8 -> if(dt>1.5 && !minimized()) {
                check(s.position>pos+500)
                val file=folder.resolve("missing.wav")
                catalog.remove(file)
                check(Files.exists(file) && catalog.state.tracks.none { it.file==file })
                catalog.change { it.copy(reduced=true,dynamic=false,volume=.25f) }
                println("navigation, search, minimize, remove PASS")
                glfwSetWindowShouldClose(window,true)
            }
        }
        Unit
    }
}
