package miumiu

import miumiu.audio.Status
import org.lwjgl.glfw.GLFW.*
import java.nio.file.Path
import javax.imageio.ImageIO

/** Isolated MIUMIU_DATA with Phase 03A generated songs, never a personal catalog. */
class DesktopCheck(private val gpu:Gpu,private val root:Path):PageMonitor {
    private var phase=0
    private var cycles=0
    private var start=glfwGetTime()
    private var pos=0L
    private var generation=0L
    private var baseline=0
    private var seen=false
    private var scaleStep=0
    fun verify()=check(phase==17 && cycles==30) { "interrupted phase=$phase cycles=$cycles" }
    private val elapsed get()=glfwGetTime()-start
    private fun next(label:String) {
        start=glfwGetTime()
        phase++
        println("stage=$phase sample=$label")
    }
    override fun tick(host:DesktopPlatform) = with(host) {
        check(elapsed<15) { "desktop timeout phase=$phase cycles=$cycles" }
        if(phase==3 && shell.hidden && elapsed>6) {
            check(player.state.position>pos+2500)
            shell.menu(Action.TOGGLE)
            next("pause")
        } else if(phase==4 && player.state.status==Status.PAUSED) {
            shell.menu(Action.TOGGLE)
            next("resume")
        } else if(phase==5 && player.state.status==Status.PLAYING) {
            shell.menu(Action.NEXT)
            next("next")
        } else if(phase==6 && player.state.index==1 && player.state.position>1000) {
            shell.menu(Action.PREV)
            next("previous")
        } else if(phase==7 && player.state.index==0 && player.state.position>120) {
            shell.menu(Action.MAIN)
            next("restore")
        } else if(phase==9 && shell.hidden) {
            shell.menu(Action.MAIN)
            next("closeRestore")
        }
    }
    override fun frame(host:DesktopPlatform) = with(host) {
        val s=player.state
        val mini=shell.mini
        when(phase) {
            0 -> if(s.position>600 && page.art!=null) {
                check(shell.trayAvailable)
                val scale=FloatArray(1)
                glfwGetWindowContentScale(window,scale,null as FloatArray?)
                println("scale=${scale[0]} monitors=${glfwGetMonitors()!!.limit()} pid=${ProcessHandle.current().pid()}")
                browser.go(2)
                next("main")
            }
            1 -> if(elapsed>6) {
                check(ImageIO.write(gpu.read(w,h),"png",root.resolve("settings.png").toFile()))
                baseline=gpu.live()
                generation=s.generation
                pos=s.position
                shell.menu(Action.MINI)
                next("mini")
            }
            2 -> if(mini!=null) {
                if(!seen && cycles==0) check(ImageIO.write(mini.capture(),"png",root.resolve("mini.png").toFile()))
                seen=true
                if(cycles==0 && elapsed>1 && scaleStep<3) {
                    val scale=listOf(1.0,1.25,1.5)[scaleStep++]
                    glfwSetWindowSize(mini.window,(520*scale).toInt(),(166*scale).toInt())
                } else if(cycles==0 && scaleStep==3 && elapsed>2) {
                    scaleStep++
                    mini.click(419f,30f)
                    check(glfwGetWindowAttrib(mini.window,GLFW_FLOATING)==GLFW_TRUE)
                    mini.click(419f,30f)
                    check(glfwGetWindowAttrib(mini.window,GLFW_FLOATING)==GLFW_FALSE)
                    println("PASS pin and framebuffer resize")
                }
                if(cycles==0 && elapsed<6) return@with Unit
                if(cycles==0) {
                    println("mini ms=$pos..${s.position} gen=$generation..${s.generation} status=${s.status}")
                    check(s.position>pos+2000 && generation==s.generation)

                    println("continuity ms=$pos..${s.position} generation=$generation")
                }
                glfwSetWindowShouldClose(mini.window,true)
            } else {
                check(seen)
                seen=false
                check(s.generation==generation)
                check(gpu.live()==baseline)
                if(cycles==0) check(scaleStep==4)
                if(++cycles<30) shell.request(Action.MINI) else {
                    println("cycles=$cycles mainLive=$baseline pos=${s.position}")
                    shell.set("minTray",true)
                    shell.set("island",true)
                    glfwIconifyWindow(window)
                    pos=s.position
                    next("tray")
                }
            }
            8 -> if(!shell.hidden && !minimized()) {
                shell.set("island",false)
                shell.set("closeTray",true)
                glfwSetWindowShouldClose(window,true)
                next("closeTray")
            }
            10 -> if(!shell.hidden) {
                shell.request(Action.MINI)
                next("miniControls")
            }
            11 -> if(mini!=null) {
                mini.click(319f,129f)
                next("miniPause")
            }
            12 -> if(mini!=null && s.status==Status.PAUSED) {
                mini.click(319f,86f)
                next("miniSeek")
            }
            13 -> if(mini!=null && s.status==Status.PAUSED && s.position in 18000..22000) {
                mini.click(373f,129f)
                next("miniNext")
            }
            14 -> if(mini!=null && s.index==1 && s.position>100) {
                mini.click(265f,129f)
                next("miniPrev")
            }
            15 -> if(mini!=null && s.index==0 && s.position>100) {
                mini.click(479f,31f)
                next("miniBack")
            }
            16 -> if(mini==null) {
                println("PASS mini pause seek next prev back")
                println("PASS tray pause resume next previous restore close-to-tray")
                shell.menu(Action.EXIT)
                next("exit")
            }
        }
        Unit
    }
}
