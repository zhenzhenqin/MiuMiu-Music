package miumiu

import miumiu.audio.*
import me.sorihiko.dango.ui.LayoutBounds
import me.sorihiko.dango.musicui.Spring
import java.nio.file.Path

class Browser(val catalog:Catalog,val player:PlaybackController,val choose:(Boolean)->Unit,val shell:DesktopShell) {
    var tab=0
    private val transport=listOf(Capability.PREVIOUS,Capability.TOGGLE,Capability.NEXT)
    private var previous=0
    private val nav=Spring(250f,28f)
    private val hits=mutableListOf<Pair<LayoutBounds,()->Unit>>()
    var search=false
    var query=""
    var offset=0
    var mx=-1f
    var my=-1f
    var scrollMax=0
    var lastTime=0L
    fun go(n:Int) {
        if(n==3 && tab!=3) previous=tab
        tab=n; search=false; offset=0
    }
    fun back()=go(previous)
    fun click(x:Float,y:Float) {
        search=false
        hits.lastOrNull { it.first.contains(x.toInt(),y.toInt()) }?.second?.invoke()
    }
    fun results()=catalog.state.tracks.filter { t ->
        query.isBlank() || listOf(t.title,t.artist,t.album).any { it.contains(query.trim(),true) }
    }
    private fun play(list:List<Track>,at:Int) {
        val selected=list.drop(at)+list.take(at)
        catalog.playLocal(selected.map { it.file },player)
    }
    val animating get()=tab<3 && nav.x!=tab.toFloat()
    fun draw(canvas:Renderer,scene:Scene,page:Immersive)=with(canvas) {
        val now=System.nanoTime()
        val st=catalog.state
        if(tab<3) {
            if(st.reduced) { nav.x=tab.toFloat(); nav.v=0f }
            nav.step(tab.toFloat(),((now-lastTime)/1e9f).coerceAtMost(.05f))
        }
        lastTime=now
        val s=scene.state
        val accent=page.art?.accent ?: 0xe3d1bd
        hits.clear()
        fun label(t:String,x:Int,y:Int,size:Int=17,width:Int=360,a:Float=1f,b:Boolean=false,center:Boolean=false,color:Int=WHITE) {
            stamp(ink.text(t,size,width,b),x.toFloat(),y.toFloat(),a,color=color,center=center)
        }
        fun hit(x:Int,y:Int,w:Int,h:Int,block:()->Unit):Boolean {
            val rect=LayoutBounds(x.toFloat(),y.toFloat(),w.toFloat(),h.toFloat())
            hits+=rect to block
            return rect.contains(mx.toInt(),my.toInt())
        }
        fun button(t:String,x:Int,y:Int,w:Int,fn:()->Unit) {
            val over=hit(x,y-22,w,44,fn)
            round(x.toFloat(),y-20f,w.toFloat(),40f,WHITE,if(over) .23f else .105f)
            label(t,x+w/2,y,16,w-10,center=true)
        }
        fun importButtons() {
            if(catalog.busy) button("取消导入",1040,151,130,catalog::cancel)
            else {
                button("导入文件",918,151,116){choose(false)}
                button("导入文件夹",1046,151,124){choose(true)}
            }
        }
        label("miumiu",62,58,27,b=true)
        button("账户",196,58,84){go(4)}
        button("Mini  ·  M",1100,58,116){shell.request(Action.MINI)}
        pill(LayoutBounds(458f,32f,364f,52f))
        if(tab<3) round(464+120*nav.x,38f,112f,40f,WHITE,.17f)
        listOf("首页","音乐库","设置").forEachIndexed { i,t ->
            val over=hit(460+i*120,32,118,52){go(i)}
            label(t,520+i*120,58,17,110,if(over || tab==i) 1f else .65f,true,true)
        }
        if(catalog.message.isNotBlank()) label(catalog.message,858,58,14,225,.85f)
        fun rows(list:List<Track>,start:Int,y:Int,count:Int,remove:Boolean) {
            list.drop(start).take(count).forEachIndexed { i,t ->
                val cy=y+i*65
                val over=hit(108,cy-30,995,60){play(list,start+i)}
                if(over) round(101f,cy-28f,1010f,56f,WHITE,.07f)
                thumbnail(catalog.thumb(t),118f,cy-22f,44f)
                label(t.title,184,cy,18,400,b=true,color=if(t.file==s.track?.file) accent else WHITE)
                label(t.artist.ifBlank { "—" },608,cy,16,206,.73f)
                label(t.album.ifBlank { "—" },842,cy,16,239,.68f)
                if(remove) {
                    val h=hit(1110,cy-24,62,48){catalog.remove(t.file)}
                    label("移除",1140,cy,15,60,if(h) 1f else .58f,center=true)
                }
            }
        }
        when(tab) {
            4 -> drawAccount(canvas,player.account)
            0 -> {
                importButtons()
                if(st.tracks.isEmpty()) {
                    label("本地音乐",110,151,30,b=true)
                    label("从一首歌开始",640,340,32,500,b=true,center=true)
                    label("拖入歌曲或文件夹，建立你的音乐库",640,397,19,520,.67f,center=true)
                    button("选择本地音乐",550,473,180){choose(false)}
                } else {
                    val items=st.recent.mapNotNull { p->st.tracks.find { it.file==p } }
                    label(if(items.isEmpty()) "最近导入" else "最近播放",110,151,30,b=true)
                    val list=items.ifEmpty { st.tracks }
                    list.take(5).forEachIndexed { i,t ->
                        val x=112+i*217
                        val h=hit(x,193,186,255){play(list,i)}
                        thumbnail(catalog.thumb(t),x.toFloat(),if(h) 191f else 195f,184f)
                        label(t.title,x,405,18,184,b=true)
                        label(t.artist.ifBlank { "本地音乐" },x,432,15,184,.65f)
                    }
                    label(if(items.isEmpty()) "本地音乐" else "最近导入",110,490,22,b=true)
                    button("打开音乐库",1046,490,124){go(1)}
                    rows(st.tracks,0,550,2,false)
                }
            }
            1 -> {
                label("音乐库",110,151,30,b=true)
                importButtons()
                val over=hit(337,128,525,46){search=true}
                round(337f,128f,525f,46f,WHITE,if(search || over) .15f else .08f)
                label(if(search) query+"│" else query.ifBlank { "搜索歌曲、歌手或专辑" },361,151,16,467,if(search) 1f else .65f)
                val list=results()
                scrollMax=maxOf(0,list.size-6)
                offset=offset.coerceIn(0,scrollMax)
                label("歌曲  ·  ${list.size}",117,216,15,a=.62f)
                label("歌手",608,216,15,a=.62f)
                label("专辑",842,216,15,a=.62f)
                rows(list,offset,268,6,true)
                if(list.isEmpty()) label(if(query.isBlank()) "导入本地音乐后，歌曲会出现在这里" else "没有匹配的歌曲",640,384,19,560,.65f,center=true)
                if(scrollMax>0) round(1192f,242f+offset*330f/scrollMax,4f,54f,WHITE,.48f)
            }
            2 -> {
                label("设置",235,158,30,b=true)
                listOf("动态背景","减少动画","默认音量","本地音乐库").forEachIndexed { i,t->
                    label(t,238,248+i*92,21,b=true)
                }
                button(if(st.dynamic) "已开启" else "已关闭",920,248,120){catalog.change { it.copy(dynamic=!it.dynamic) }}
                button(if(st.reduced) "已开启" else "已关闭",920,340,120){catalog.change { it.copy(reduced=!it.reduced) }}
                label("${(st.volume*100).toInt()}%",738,432,17)
                round(810f,429f,230f,6f,WHITE,.2f)
                round(810f,429f,230*st.volume,6f,accent,1f)
                round(803f+230*st.volume,425f,14f,14f,WHITE,1f)
                hit(802,408,246,48){
                    val v=((mx-810)/230).coerceIn(0f,1f)
                    player.volume(v)
                    catalog.change { it.copy(volume=v) }
                }
                button("管理音乐库",900,524,140){go(1)}
                label("窗口行为",238,606,21,b=true)
                if(shell.trayAvailable) {
                    if(shell.media.available) button(if(shell.flag("island")) "切歌浮窗 · 开" else "切歌浮窗 · 关",330,606,140) {
                        shell.set("island",!shell.flag("island"))
                    }
                    button(if(shell.flag("minTray")) "最小化到托盘" else "最小化到任务栏",482,606,172){
                        shell.set("minTray",!shell.flag("minTray"))
                    }
                    button(if(shell.flag("closeTray")) "关闭到托盘" else "关闭即退出",670,606,148){
                        shell.set("closeTray",!shell.flag("closeTray"))
                    }
                    button("转入托盘",834,606,102){shell.request(Action.TRAY)}
                }
                button("退出",952,606,88){shell.request(Action.EXIT)}
            }
        }
        pill(LayoutBounds(174f,676f,932f,68f))
        cover(218f,710f,46f)
        label(if(s.status==Status.ERROR) s.error else s.online?.title ?: page.display?.title ?: "选择本地音乐",255,700,16,217,b=true)
        label(s.online?.artist ?: page.display?.artist?.ifBlank { "本地音乐" } ?: "打开文件",255,723,14,217,.64f)
        hit(186,676,296,68){if(!s.hasTrack) choose(false) else go(3)}
        listOf(Symbol.PREV,if(s.status==Status.PLAYING) Symbol.PAUSE else Symbol.PLAY,Symbol.NEXT).forEachIndexed { i,icon->
            val x=518+53*i
            val enabled=s.supports(transport[i])
            val over=enabled && hit(x-24,686,48,48){
                if(!s.hasTrack) choose(false) else if(i==1) catalog.transport { player.toggle() } else catalog.transport { player.move(i-1) }
            }
            if(over || i==1) round(x-20f,690f,40f,40f,WHITE,if(i==1) .95f else .13f)
            stamp(ink.icon(icon),x.toFloat(),710f,alpha=if(enabled) 1f else .32f,scale=.9f,color=if(i==1) 0x1b1b22 else WHITE)
        }
        label(scene.clock(s.position),688,710,14,64,.8f,center=true)
        round(727f,708f,214f,4f,WHITE,.25f)
        round(727f,708f,214*scene.progress,4f,accent,1f)
        if(s.supports(Capability.SEEK)) round(722f+214*scene.progress,705f,10f,10f,WHITE,1f)
        label(scene.clock(s.duration),981,710,14,64,.8f,center=true)
        stamp(ink.icon(Symbol.FOLDER),1054f,710f)
        hit(1029,686,50,48){choose(false)}
    }
}
