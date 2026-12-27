package miumiu

import org.lwjgl.opengl.GL32C.*
import java.awt.*
import java.awt.font.*
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.text.AttributedString
import kotlin.math.ceil

enum class Symbol { PREV,NEXT,PLAY,PAUSE,FOLDER,LIST,ONE,VOLUME,CLOSE,BACK }
data class Stamp(val tex:Int,val w:Float,val h:Float)
private data class Key(val text:String,val size:Int,val width:Int,val bold:Boolean,val lines:Int,val symbol:Symbol?=null)

// Each entry is a measured line block, not a per-frame texture. Fixed GL name pool.
class Ink(private val gpu:Gpu) {
    private val cache=LinkedHashMap<Key,Stamp>(48,.75f,true)
    private var bytes=0
    private val free=ArrayDeque<Int>()
    private val pool=IntArray(40){gpu.texture().also(free::addLast)}
    private val context=FontRenderContext(null,true,true)
    private companion object {
        val latin=listOf("Regular","SemiBold").map { weight ->
            Ink::class.java.getResourceAsStream("/assets/dangomusic/fonts/Inter-$weight-cut.ttf")!!.use {
                Font.createFont(Font.TRUETYPE_FONT,it)
            }
        }
    }
    private fun layout(value:String,key:Key):TextLayout {
        val font=latin[if(key.bold) 1 else 0].deriveFont(key.size*2f)
        val cn=Font("Microsoft YaHei",if(key.bold) Font.BOLD else Font.PLAIN,key.size*2)
        val a=AttributedString(value)
        a.addAttribute(TextAttribute.FONT,font)
        var i=0
        while(i<value.length) {
            val cp=value.codePointAt(i)
            val end=i+Character.charCount(cp)
            if(!font.canDisplay(cp)) a.addAttribute(TextAttribute.FONT,cn,i,end)
            i=end
        }
        return TextLayout(a.iterator,context)
    }
    private fun raster(key:Key):BufferedImage {
        val rows=mutableListOf<TextLayout>()
        var rest=key.text.ifBlank { " " }
        repeat(key.lines) { line ->
            if(rest.isEmpty()) return@repeat
            val full=layout(rest,key)
            if(full.advance<=key.width*2) {
                rows+=full
                rest=""
            } else {
                val suffix=if(line==key.lines-1) "…" else ""
                var lo=0
                var hi=rest.codePointCount(0,rest.length)
                while(lo+1<hi) {
                    val n=(lo+hi)/2
                    if(layout(rest.take(rest.offsetByCodePoints(0,n))+suffix,key).advance<=key.width*2) lo=n else hi=n
                }
                var end=rest.offsetByCodePoints(0,maxOf(1,lo))
                if(suffix.isEmpty() && end<rest.length && rest[end].isLetterOrDigit() && rest[end].code<256) {
                    val space=rest.lastIndexOf(' ',end)
                    if(space>end/3) end=space
                }
                rows+=layout(rest.take(end).trimEnd()+suffix,key)
                rest=rest.drop(end).trimStart()
            }
        }
        val width=ceil(rows.maxOf{it.advance}).toInt()+12
        val step=(key.size*2.8f).toInt()
        val img=BufferedImage(width,step*rows.size+8,BufferedImage.TYPE_BYTE_GRAY)
        val g=img.createGraphics()
        g.color=Color.WHITE
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        rows.forEachIndexed { i,row -> row.draw(g,6f,4f+step*(i+.5f)+(row.ascent-row.descent)*.5f) }
        g.dispose()
        return img
    }
    fun text(value:String,size:Int,width:Int,bold:Boolean=false,lines:Int=1)=
        get(Key(value.take(512),size,width,bold,lines))
    fun icon(symbol:Symbol)=get(Key("",0,0,false,0,symbol))
    private fun get(key:Key):Stamp=cache.getOrPut(key) {
        val image=key.symbol?.let { iconImage(it) } ?: raster(key)
        val size=image.width*image.height // GL_R8, no mip levels
        val limit=4*1024*1024
        require(size<=limit)
        while(cache.size==pool.size || bytes+size>limit) {
            val old=cache.remove(cache.keys.first())!!
            bytes-=(old.w*old.h*4).toInt()
            gpu.bind(old.tex)
            glTexImage2D(GL_TEXTURE_2D,0,GL_R8,1,1,0,GL_RED,GL_UNSIGNED_BYTE,0L)
            free.addLast(old.tex)
        }
        val tex=free.removeFirst()
        bytes+=size
        gpu.bind(tex)
        glPixelStorei(GL_UNPACK_ALIGNMENT,1)
        val data=(image.raster.dataBuffer as DataBufferByte).data
        val buffer=org.lwjgl.system.MemoryUtil.memAlloc(data.size)
        try {
            buffer.put(data).flip()
            glTexImage2D(GL_TEXTURE_2D,0,GL_R8,image.width,image.height,0,GL_RED,GL_UNSIGNED_BYTE,buffer)
        } finally { org.lwjgl.system.MemoryUtil.memFree(buffer); glPixelStorei(GL_UNPACK_ALIGNMENT,4) }
        Stamp(tex,image.width*.5f,image.height*.5f)
    }
    private fun iconImage(symbol:Symbol):BufferedImage {
        val img=BufferedImage(80,80,BufferedImage.TYPE_BYTE_GRAY)
        val g=img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        g.color=Color.WHITE
        g.translate(40,40)
        g.scale(2.0,2.0)
        g.stroke=BasicStroke(2f,1,1)
        fun poly(vararg v:Int,fill:Boolean=false) {
            val p=Path2D.Float()
            p.moveTo(v[0].toFloat(),v[1].toFloat())
            for(i in 2 until v.size step 2) p.lineTo(v[i].toFloat(),v[i+1].toFloat())
            if(fill) g.fill(p) else g.draw(p)
        }
        when(symbol) {
            Symbol.PLAY -> poly(-7,-11,11,0,-7,11,fill=true)
            Symbol.PAUSE -> for(x in listOf(-8,3)) g.fillRoundRect(x,-10,6,20,3,3)
            Symbol.PREV,Symbol.NEXT -> {
                if(symbol==Symbol.PREV) g.scale(-1.0,1.0)
                poly(-9,-8,5,0,-9,8,fill=true)
                g.fillRoundRect(5,-8,4,16,2,2)
            }
            Symbol.FOLDER -> poly(-11,-8,-3,-8,0,-5,11,-5,11,8,-11,8,-11,-8)
            Symbol.VOLUME -> {
                poly(-12,-4,-7,-4,-1,-9,-1,9,-7,4,-12,4,fill=true)
                g.drawArc(-7,-8,14,16,-46,92)
                g.drawArc(-11,-12,23,24,-42,84)
            }
            Symbol.BACK -> poly(-9,-4,0,5,9,-4)
            Symbol.CLOSE -> { poly(-7,-7,7,7); poly(-7,7,7,-7) }
            Symbol.LIST -> for(y in listOf(-6,0,6)){ g.fillOval(-11,y-1,3,3); poly(-4,y,10,y) }
            Symbol.ONE -> {
                g.drawRoundRect(-11,-7,22,14,9,9)
                poly(-1,-2,1,-3,1,3)
                poly(4,-10,8,-7,4,-4)
            }
        }
        g.dispose()
        return img
    }
}
