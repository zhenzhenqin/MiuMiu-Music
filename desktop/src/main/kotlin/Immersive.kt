package miumiu

import me.sorihiko.dango.musicui.Spring
import me.sorihiko.dango.ui.LayoutBounds
import miumiu.audio.*
import kotlin.math.*

const val WHITE=0xf5f5f7
interface DeskCanvas {
    val ink:Ink
    fun stamp(item:Stamp,x:Float,y:Float,alpha:Float=1f,scale:Float=1f,color:Int=WHITE,center:Boolean=true)
    fun cover(x:Float,y:Float,side:Float)
    fun pill(bounds:LayoutBounds)
    fun round(x:Float,y:Float,w:Float,h:Float,color:Int,opacity:Float)
    fun clip(bounds:LayoutBounds?)
}

enum class Control(val x:Float,val y:Float=710f) {
    BACK(55f,48f), PREV(238f), PLAY(293f), NEXT(348f), REPEAT(905f), SOUND(957f), OPEN(1049f)
}
class Immersive {
    private val split=Spring(140f,22f)
    private val coverScale=Spring(170f,15f,.88f)
    private val transition=Spring(170f,23f,1f)
    private val scroll=Spring(128f,21f)
    private val hover=Control.entries.associateWith { Spring(300f,26f) }
    private val press=Control.entries.associateWith { Spring(420f,13f) }
    private val stretch=Spring(220f,24f)
    var focus:Control?=null
    var pressed:Control?=null
    var onBar=false
    var animating=true
    var art:Artwork?=null
        private set
    val blend get()=transition.x.coerceIn(0f,1f)
    var activeLine=-1
        private set
    var display:Track?=null
        private set
    fun pointer(x:Float,y:Float) {
        onBar=y in 663f..757f && x in 120f..1160f
        focus=Control.entries.firstOrNull { abs(it.x-x)<24 && abs(it.y-y)<25 }
        animating=true
    }
    fun update(s:PlaybackState,next:Artwork?,dt:Float,reduced:Boolean=false) {
        val ready=next?.takeIf { it.track.file==s.track?.file }
        val changed=ready!==art
        if(changed) {
            art=ready
            transition.x=0f
            transition.v=0f
        }
        display=ready?.track?.copy(durationMs=s.duration) ?: s.track
        val lines=display?.lyrics.orEmpty()
        val idx=lines.binarySearchBy(s.position){it.ms}
        activeLine=if(idx>=0) idx else -idx-2
        val target=activeLine.coerceAtLeast(0).toFloat()
        if(changed || abs(target-scroll.x)>3) { scroll.x=target; scroll.v=0f }
        animating=false
        fun Spring.to(goal:Float) {
            if(reduced) { x=goal; v=0f } else step(goal,dt)
            if(x!=goal || v!=0f) animating=true
        }
        scroll.to(target)
        split.to(if(lines.isEmpty()) 0f else 1f)
        coverScale.to(if(s.status==Status.PLAYING) 1f else .88f)
        transition.to(1f)
        stretch.to(if(onBar) 1f else 0f)
        for(c in Control.entries) {
            hover.getValue(c).to(if(c==focus) 1f else 0f)
            press.getValue(c).to(if(c==pressed) 1f else 0f)
        }
    }
    fun draw(canvas:DeskCanvas,scene:Scene) = with(canvas) {
        val s=scene.state
        val track=display
        val tint=art?.accent ?: 0xadaeb8
        val splitX=split.x.coerceIn(0f,1f)
        val cx=640f-306f*splitX
        val side=400*coverScale.x
        val centered=splitX<.5f
        stamp(ink.text("miumiu",25,160,true),95f,48f,center=false)
        cover(cx,310f,side)
        val title=when(s.status) {
            Status.ERROR -> s.error
            Status.IDLE -> "打开本地音乐"
            else -> (s.online?.title ?: track?.title).orEmpty().ifEmpty { "正在加载" }
        }
        val subtitle=listOfNotNull(s.online?.artist ?: track?.artist,s.online?.album ?: track?.album).filter { it.isNotBlank() }.joinToString("  ·  ")
        val origin=if(centered) cx else cx-197
        val width=if(centered) 720 else 418
        val heading=ink.text(title,if(title.length>24) 24 else 28,width,true,2)
        val multiline=heading.h>52f
        stamp(heading,origin,if(multiline) 566f else 557f,center=centered)
        val detail=if(!s.hasTrack) "拖入音频文件，或按 O 选择" else subtitle.ifBlank { "本地音乐" }
        stamp(ink.text(detail,18,width),origin,if(multiline) 620f else 600f,.72f,center=centered)
        drawLyrics(track?.lyrics.orEmpty(),((splitX-.72f)/.28f).coerceIn(0f,1f))
        val extra=stretch.x*12f
        pill(LayoutBounds(186-extra,677-extra*.2f,908+2*extra,66+extra*.4f))
        val progress=scene.progress
        stamp(ink.text(scene.clock((progress*s.duration).toLong()),14,64,true),402f,710f,.85f)
        stamp(ink.text(scene.clock(s.duration),14,64,true),862f,710f,.78f)
        round(441f,708f,382f,4f,WHITE,.25f)
        round(441f,708f,382f*progress,4f,tint,1f)
        if(s.supports(Capability.SEEK)) round(436f+382*progress,705f,10f,10f,WHITE,1f)
        round(983f,708f,34f,4f,WHITE,.23f)
        round(983f,708f,34*s.volume,4f,WHITE,.95f)
        for(c in Control.entries) {
            val symbol=when(c) {
                Control.PREV -> Symbol.PREV
                Control.NEXT -> Symbol.NEXT
                Control.PLAY -> if(s.status==Status.PLAYING) Symbol.PAUSE else Symbol.PLAY
                Control.REPEAT -> if(s.repeatOne) Symbol.ONE else Symbol.LIST
                Control.OPEN -> Symbol.FOLDER
                Control.SOUND -> Symbol.VOLUME
                Control.BACK -> Symbol.BACK
            }
            val h=hover.getValue(c).x
            val k=1+.08f*h-.14f*press.getValue(c).x
            val play=c==Control.PLAY
            val r=(if(play) 21 else 19)*k
            round(c.x-r,c.y-r,2*r,2*r,WHITE,if(play) .96f else .12f*h)
            val color=when {
                play -> 0x1b1b22
                c==Control.REPEAT && s.repeatOne -> tint
                else -> WHITE
            }
            val enabled=when(c) {
                Control.PREV -> s.supports(Capability.PREVIOUS)
                Control.PLAY -> s.supports(Capability.TOGGLE)
                Control.NEXT -> s.supports(Capability.NEXT)
                Control.SOUND -> s.supports(Capability.VOLUME)
                Control.REPEAT -> s.supports(Capability.REPEAT)
                else -> true
            }
            stamp(ink.icon(symbol),c.x,c.y,if(!enabled) .32f else if(c==Control.SOUND && s.volume==0f) .4f else 1f,k,color)
        }
    }

    private fun DeskCanvas.drawLyrics(lines:List<Lyric>,opacity:Float) {
        if(lines.isEmpty() || opacity<.02f) return
        clip(LayoutBounds(614f,91f,620f,536f))
        val base=floor(scroll.x).toInt()
        val rows=(max(0,base-5)..min(lines.lastIndex,base+6)).associateWith {
            ink.text(lines[it].text,33,548,true,2)
        }
        fun gap(i:Int)=max(74f,((rows[i]?.h ?: 52f)+(rows[i+1]?.h ?: 52f))*.5f+21)
        val center=345f-(scroll.x-base)*gap(base)
        for((i,row) in rows) {
            var y=center
            if(i>=base) for(n in base until i) y+=gap(n)
            else for(n in i until base) y-=gap(n)
            val distance=abs(y-345f)
            val hot=if(activeLine<0) 0f else (1-abs(i-scroll.x)).coerceIn(0f,1f)
            val fade=((258-distance)/95f).coerceIn(0f,1f)
            val alpha=(.44f+.56f*hot)*fade*opacity
            if(alpha>.01f) stamp(row,644f,y,alpha,.82f+.18f*hot,center=false)
        }
        clip(null)
    }
}
