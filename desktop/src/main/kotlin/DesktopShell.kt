package miumiu

import java.awt.*
import miumiu.audio.Capability
import java.awt.image.BufferedImage
import java.nio.file.*
import java.util.Properties
import java.util.concurrent.ConcurrentLinkedQueue
import org.lwjgl.glfw.GLFW.*

enum class Action { MAIN, MINI, TRAY, EXIT, PREV, NEXT, TOGGLE, PLAY, PAUSE, STOP }

class DesktopShell(val host:DesktopPlatform,root:Path):AutoCloseable {
    val media=Media(this)
    private val settings=root.resolve("desktop.properties")
    private val prefs=Properties()
    private val actions=ConcurrentLinkedQueue<Action>()
    private val window=host.window
    private var icon:TrayIcon?=null
    private var controls:Set<Capability>?=null
    private var changed=false
    @Volatile private var exiting=false
    var mini:Mini?=null
        private set
    var hidden=false
        private set
    val trayAvailable get()=icon!=null
    init { runCatching { Files.newInputStream(settings).use { prefs.load(it) } } }
    fun number(key:String)=prefs.getProperty(key)?.toIntOrNull() ?: 112
    fun flag(key:String)=prefs.getProperty(key)=="true"
    fun set(key:String,value:Boolean) { prefs.setProperty(key,value.toString());changed=true }
    fun position(x:Int,y:Int) {
        prefs.setProperty("x",x.toString());prefs.setProperty("y",y.toString());changed=true
    }
    private fun save() {
        if(!changed) return
        changed=false
        runCatching {
            val tmp=Files.createTempFile(settings.parent,"desktop-",".tmp")
            try {
                Files.newOutputStream(tmp).use { prefs.store(it,null) }
                Files.move(tmp,settings,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)
            } finally { Files.deleteIfExists(tmp) }
        }.onFailure { host.catalog.message="窗口设置未保存" }
    }
    @Synchronized fun request(action:Action) { if(!exiting) { actions.add(action);glfwPostEmptyEvent() } }
    fun install() {
        media.install()
        runCatching {
            EventQueue.invokeAndWait {
                if(!SystemTray.isSupported()) return@invokeAndWait
                val image=BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB)
                val g=image.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
                g.color=Color(0xf5f5f7);g.fillOval(0,0,32,32)
                g.color=Color(0x1b1b22);g.fillPolygon(intArrayOf(12,12,24),intArrayOf(8,24,16),3)
                g.dispose()
                val popup=PopupMenu()
                fun item(label:String,action:Action) {
                    popup.add(MenuItem(label).apply { addActionListener { request(action) } })
                }
                item("恢复主窗口",Action.MAIN);item("Mini Player",Action.MINI)
                popup.addSeparator()
                item("上一首",Action.PREV);item("播放 / 暂停",Action.TOGGLE);item("下一首",Action.NEXT)
                popup.addSeparator()
                item("退出 miumiu",Action.EXIT)
                val tray=TrayIcon(image,"miumiu",popup)
                tray.isImageAutoSize=true
                tray.addActionListener { request(Action.MAIN) }
                SystemTray.getSystemTray().add(tray)
                icon=tray
            }
        }.onFailure { host.catalog.message="系统托盘不可用" }
    }
    fun menu(action:Action) {
        val index=when(action) {
            Action.MAIN -> 0; Action.MINI -> 1; Action.PREV -> 3; Action.TOGGLE -> 4
            Action.NEXT -> 5; Action.EXIT -> 7; else -> error("not a tray action")
        }
        EventQueue.invokeAndWait {
            val item=checkNotNull(icon).popupMenu.getItem(index)
            item.dispatchEvent(java.awt.event.ActionEvent(item,java.awt.event.ActionEvent.ACTION_PERFORMED,item.label))
        }
    }
    fun dismiss() { val old=mini;mini=null;old?.close() }
    private fun handle(action:Action) {
        val player=host.player
        when(action) {
            Action.EXIT -> exiting=true
            Action.MAIN -> {
                dismiss();hidden=false
                glfwShowWindow(window);glfwRestoreWindow(window);glfwFocusWindow(window)
                host.refresh()
            }
            Action.MINI -> {
                if(mini==null) {
                    mini=runCatching { Mini(this) }.getOrElse {
                        host.catalog.message="Mini 窗口不可用"
                        handle(Action.MAIN)
                        return
                    }
                    glfwHideWindow(window)
                    hidden=false
                } else glfwRestoreWindow(mini!!.window)
            }
            Action.TRAY -> if(trayAvailable) {
                dismiss();glfwHideWindow(window);hidden=true

            } else handle(Action.MAIN)
            else -> host.catalog.transport {
                when(action) {
                    Action.PREV -> player.move(-1)
                    Action.NEXT -> player.move(1)
                    Action.STOP -> player.stop()
                    Action.PLAY -> player.setPaused(false)
                    Action.PAUSE -> player.setPaused(true)
                    else -> player.toggle()
                }
            }
        }
    }
    internal fun mediaAction(action:Action) { if(!exiting) handle(action) }
    fun pump(renderer:Renderer):Boolean {
        val caps=host.player.state.capabilities
        if(icon!=null && caps!=controls) {
            controls=caps
            EventQueue.invokeLater {
                val menu=icon?.popupMenu ?: return@invokeLater
                menu.getItem(3).isEnabled=Capability.PREVIOUS in caps
                menu.getItem(4).isEnabled=Capability.TOGGLE in caps
                menu.getItem(5).isEnabled=Capability.NEXT in caps
            }
        }
        while(!exiting) {
            val action=actions.poll() ?: break
            if(action==Action.MINI && mini==null) renderer.suspendBackdrop()
            handle(action)
        }
        if(exiting) return false
        val active=mini?.window ?: window
        if(glfwWindowShouldClose(active)) {
            glfwSetWindowShouldClose(active,false)
            handle(if(mini!=null) Action.MAIN else if(trayAvailable && flag("closeTray")) Action.TRAY else Action.EXIT)
        } else if(!hidden && trayAvailable && flag("minTray") && glfwGetWindowAttrib(active,GLFW_ICONIFIED)!=0)
            handle(Action.TRAY)
        save()
        return !exiting
    }
    override fun close() {
        synchronized(this) { exiting=true; actions.clear() }
        cleanup(media::close,::dismiss,::save,{
            icon?.let { tray -> EventQueue.invokeAndWait { SystemTray.getSystemTray().remove(tray) } }
            icon=null
        })
    }
}
