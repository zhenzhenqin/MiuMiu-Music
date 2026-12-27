package miumiu

import org.lwjgl.opengl.GL32C.*
import java.io.Closeable
import java.awt.image.BufferedImage

private const val ROOT = "/assets/dangomusic/shaders/"

// All allocations belong to the window context. Resize only replaces storage.
class Gpu : Closeable {
    private var context=0L
    private val owner = Thread.currentThread()
    private val releases = mutableListOf<() -> Unit>()
    private val objects = mutableListOf<() -> Boolean>()
    private fun own(id: Int, live: (Int)->Boolean, delete: (Int)->Unit): Int {
        check(id != 0)
        releases += { delete(id) }
        objects += { live(id) }
        return id
    }
    fun live() = objects.count { it() }
    fun verify() {
        check(Thread.currentThread() === owner && org.lwjgl.glfw.GLFW.glfwGetCurrentContext()==context)
        val error = glGetError()
        check(error == GL_NO_ERROR) { "GL error $error" }
    }
    override fun close() {
        if(context==0L) return
        check(Thread.currentThread()===owner && org.lwjgl.glfw.GLFW.glfwGetCurrentContext()==context)
        cleanup({ glUseProgram(0) },{ glBindVertexArray(0) },{ glBindFramebuffer(GL_FRAMEBUFFER,0) },
            *releases.asReversed().toTypedArray(),::verify,{
                println("GL released=${objects.size} live=${live()}")
                check(live()==0)
            })
    }
    private var vao = 0
    private var vbo = 0
    fun init() {
        check(Thread.currentThread()===owner && context==0L)
        context=org.lwjgl.glfw.GLFW.glfwGetCurrentContext()
        check(context!=0L)
        vao = own(glGenVertexArrays(),::glIsVertexArray,::glDeleteVertexArrays)
        glBindVertexArray(vao)
        vbo = own(glGenBuffers(),::glIsBuffer,::glDeleteBuffers)
        glBindBuffer(GL_ARRAY_BUFFER,vbo)
        for (i in 0..1) {
            glEnableVertexAttribArray(i)
            glVertexAttribPointer(i,2,GL_FLOAT,false,16,i*8L)
        }
        glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
    }
    fun quad(x:Float=-1f,y:Float=-1f,w:Float=2f,h:Float=2f,
             u:Float=0f,v:Float=0f,r:Float=1f,b:Float=1f) {
        glBufferData(GL_ARRAY_BUFFER,floatArrayOf(x,y,u,v, x+w,y,r,v, x,y+h,u,b, x+w,y+h,r,b),GL_STREAM_DRAW)
        glDrawArrays(GL_TRIANGLE_STRIP,0,4)
    }
    fun texture(): Int {
        val id = own(glGenTextures(),::glIsTexture,::glDeleteTextures)
        bind(id)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        return id
    }
    fun bind(tex:Int, unit:Int=0) {
        glActiveTexture(GL_TEXTURE0+unit)
        glBindTexture(GL_TEXTURE_2D,tex)
    }
    inner class Target(val scale:Int) {
        val tex=texture()
        val fbo=own(glGenFramebuffers(),::glIsFramebuffer,::glDeleteFramebuffers)
        var w=0
        var h=0
        fun resize(width:Int,height:Int) {
            w=maxOf(1,width/scale)
            h=maxOf(1,height/scale)
            bind(tex)
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,0L)
            activate()
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex,0)
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE)
        }
        fun activate() {
            glBindFramebuffer(GL_FRAMEBUFFER,fbo)
            glViewport(0,0,w,h)
        }
    }
    inner class Program(name:String, vertex:String=name) {
        private val id=own(glCreateProgram(),::glIsProgram,::glDeleteProgram)
        private val uniforms=mutableMapOf<String,Int>()
        init {
            for ((kind,file) in listOf(GL_VERTEX_SHADER to "$vertex.vert",GL_FRAGMENT_SHADER to "$name.frag")) {
                val path=if(file in setOf("light.frag","ambient.frag","sleeve.frag")) "/$file" else ROOT+file
                val source=checkNotNull(javaClass.getResourceAsStream(path)) { path }.bufferedReader().use { it.readText() }
                val s=glCreateShader(kind)
                try {
                    glShaderSource(s,source)
                    glCompileShader(s)
                    check(glGetShaderi(s,GL_COMPILE_STATUS)!=0) { "$file ${glGetShaderInfoLog(s)}" }
                    glAttachShader(id,s)
                } finally { glDeleteShader(s) }
            }
            glBindAttribLocation(id,0,"a_Pos")
            glBindAttribLocation(id,1,"a_UV")
            glLinkProgram(id)
            check(glGetProgrami(id,GL_LINK_STATUS)!=0) { glGetProgramInfoLog(id) }
        }
        fun use() = glUseProgram(id)
        fun loc(key:String)=uniforms.getOrPut(key) { glGetUniformLocation(id,"u_$key").also { check(it>=0){key} } }
        fun scalar(key:String,value:Float)=glUniform1f(loc(key),value)
        fun sampler(key:String,unit:Int)=glUniform1i(loc(key),unit)
        fun pair(key:String,x:Float,y:Float)=glUniform2f(loc(key),x,y)
        fun color(key:String,r:Float,g:Float,b:Float,a:Float)=glUniform4f(loc(key),r,g,b,a)
    }
    fun read(w:Int,h:Int):BufferedImage {
        val data=IntArray(w*h)
        glReadPixels(0,0,w,h,GL_BGRA,GL_UNSIGNED_BYTE,data)
        verify()
        return BufferedImage(w,h,BufferedImage.TYPE_INT_RGB).apply { setRGB(0,0,w,h,data,w*(h-1),-w) }
    }
}
