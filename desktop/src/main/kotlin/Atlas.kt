package miumiu

import java.awt.*
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import org.lwjgl.opengl.GL32C.*

// Java2D rasterization as in UiFont/CjkFont. Static icons and three replaceable text rows, 2x atlas.
class Atlas(private val gpu:Gpu) {
    private val mask=gpu.texture()
    private val font=gpu.Program("ui/font")
    private val slots=mutableMapOf<String,Int>()
    private val width=768
    private val height=2048
    init {
        val img=BufferedImage(width,height,BufferedImage.TYPE_INT_RGB)
        val g=img.createGraphics()
        val inter=checkNotNull(javaClass.getResourceAsStream("/assets/dangomusic/fonts/Inter-SemiBold-cut.ttf")).use {
            Font.createFont(Font.TRUETYPE_FONT,it)
        }
        g.color=Color.WHITE
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.scale(2.0,2.0)
        fun slot(key:String,draw:Graphics2D.()->Unit) {
            val i=slots.size
            slots[key]=i
            val part=g.create(0,i*64,384,64) as Graphics2D
            part.translate(192,32)
            part.draw()
            part.dispose()
        }
        fun label(key:String,size:Int,cn:Boolean=false) = slot(key) {
            this.font=if(cn) Font("Microsoft YaHei",Font.PLAIN,size) else inter.deriveFont(size.toFloat())
            check(this.font.canDisplayUpTo(key)==-1) { "Font missing glyph: $key" }
            drawString(key,-fontMetrics.stringWidth(key)/2,(fontMetrics.ascent-fontMetrics.descent)/2)
        }
        label("miumiu",36)
        label("清透",32,true)
        label("磨砂",32,true)
        label("Clear",17)
        label("Frosted",17)
        label("打开文件  O",15,true)
        label("音量",15,true)
        fun Graphics2D.triangle() {
            fill(Path2D.Float().apply { moveTo(-8.0,-12.0); lineTo(12.0,0.0); lineTo(-8.0,12.0); closePath() })
        }
        slot("play") { triangle() }
        slot("pause") { for(x in listOf(-9,3)) fillRoundRect(x,-11,6,22,3,3) }
        for(key in listOf("prev","next")) slot(key) {
            scale(if(key=="prev") -.75 else .75,.75)
            triangle()
            fillRoundRect(9,-12,5,24,3,3)
        }
        slot("sun") {
            stroke=BasicStroke(2.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
            drawOval(-11,-11,22,22)
            repeat(8) { rotate(Math.PI/4); drawLine(17,0,21,0) }
        }
        slot("snow") {
            stroke=BasicStroke(2.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND)
            repeat(6) { rotate(Math.PI/3); drawLine(0,0,21,0); drawLine(12,0,17,5); drawLine(12,0,17,-5) }
        }
        g.dispose()
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,width,height,0,GL_BGRA,GL_UNSIGNED_BYTE,
            img.getRGB(0,0,width,height,null,0,width))
    }
    private val last=Array(3){""}
    fun dynamic(row:Int,text:String):String {
        val key="#$row"
        if(last[row]==text) return key
        val slot=13+row
        slots[key]=slot
        val img=BufferedImage(width,128,BufferedImage.TYPE_INT_RGB)
        val g=img.createGraphics()
        try {
            g.color=Color.WHITE
            g.font=Font("Microsoft YaHei",Font.PLAIN,if(row==0) 40 else 30)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            val fm=g.fontMetrics
            var shown=text.take(90)
            while(fm.stringWidth(shown)>710) shown=shown.dropLast(1)
            if(shown!=text) shown+="…"
            g.drawString(shown,(width-fm.stringWidth(shown))/2,64+(fm.ascent-fm.descent)/2)
        } finally { g.dispose() }
        gpu.bind(mask)
        glTexSubImage2D(GL_TEXTURE_2D,0,0,slot*128,width,128,GL_BGRA,GL_UNSIGNED_BYTE,
            img.getRGB(0,0,width,128,null,0,width))
        last[row]=text
        return key
    }
    fun draw(key:String,x:Float,y:Float,opacity:Float,setup:Gpu.Program.()->Unit) {
        val i=slots.getValue(key)
        font.setup()
        font.sampler("Font",0)
        font.color("Color",1f,1f,1f,opacity)
        gpu.bind(mask)
        gpu.quad(x-192,y-32,384f,64f,0f,i/16f,1f,(i+1)/16f)
    }
}
