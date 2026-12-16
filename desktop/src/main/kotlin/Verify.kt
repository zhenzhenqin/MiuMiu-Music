package miumiu

import org.lwjgl.glfw.GLFW.*
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO

private fun BufferedImage.delta(other:BufferedImage):Int {
    var n=0
    for(y in 0 until height) for(x in 0 until width) if(getRGB(x,y)!=other.getRGB(x,y)) n++
    return n
}

fun verifyWindow(host:DesktopPlatform,renderer:Renderer,gpu:Gpu,root:Path) = with(host) {
    val scale=FloatArray(1)
    glfwGetWindowContentScale(window,scale,FloatArray(1))
    measure()
    println("scale=${scale[0]} framebuffer=${w}x$h")
    fun shot(name:String,on:Boolean=true,filtered:Boolean=true):BufferedImage {
        renderer.render(w,h,0f,scene,on,filtered)
        val image=gpu.read(w,h)
        check(ImageIO.write(image,"png",root.resolve("$name.png").toFile()))
        glfwSwapBuffers(window)
        glfwPollEvents()
        return image
    }
    val off=shot("off",false)
    val noBlur=shot("no-blur",true,false)
    val full=shot("full")
    val lens=full.delta(off)
    val blur=full.delta(noBlur)
    println("changed glass=$lens blur=$blur")
    check(lens>w*h/12 && blur>w*h/30)
    val expected=gpu.live()
    repeat(60) { scene.update(1/60f,true) }
    check(scene.expansion>.99f)
    shot("expanded")
    var previous=w to h
    repeat(20) { i ->
        val width=if(i%2==0) 820+i*10 else 1214-i*10
        val height=if(i%2==0) 510+i*6 else 754-i*6
        glfwSetWindowSize(window,width,height)
        glfwPollEvents()
        measure()
        check(w to h != previous)
        previous=w to h
        renderer.render(w,h,0f,scene)
        val img=gpu.read(w,h)
        val samples=(1..8).map { img.getRGB(w*it/10,h/2) and 0xffffff }
        check(samples.distinct().size>=4 && samples.any { it!=0 })
        check(gpu.live()==expected)
        println("resize=${i+1} ${w}x$h fbo=complete live=$expected")
        glfwSwapBuffers(window)
    }
    shot("resized")
    glfwSetWindowShouldClose(window,true)
}

// Raw bottom-up BGRA stream for optional local review, no desktop or other apps captured.
fun capture(host:DesktopPlatform,renderer:Renderer,gpu:Gpu,root:Path) = with(host) {
    measure()
    check(w==1280 && h==800)
    val buf=org.lwjgl.BufferUtils.createByteBuffer(w*h*4)
    java.nio.channels.FileChannel.open(root.resolve("capture.bgra"),java.nio.file.StandardOpenOption.CREATE,
        java.nio.file.StandardOpenOption.WRITE,java.nio.file.StandardOpenOption.TRUNCATE_EXISTING).use { file ->
        repeat(150) { i ->
            glfwPollEvents()
            if(glfwWindowShouldClose(window)) return@use
            scene.update(1/25f,i in 32..110)

            renderer.render(w,h,i/25f,scene)
            buf.clear()
            org.lwjgl.opengl.GL32C.glReadPixels(0,0,w,h,org.lwjgl.opengl.GL32C.GL_BGRA,org.lwjgl.opengl.GL32C.GL_UNSIGNED_BYTE,buf)
            while(buf.hasRemaining()) file.write(buf)
            gpu.verify()
            glfwSwapBuffers(window)
        }
    }
}


interface PageMonitor {
    fun tick(host:DesktopPlatform)
    fun frame(host:DesktopPlatform)
}

class WindowCheck(private val gpu:Gpu,private val root:Path,private val soak:Boolean):PageMonitor {
    private var last=-1L
    private var start=0.0
    private var saved=false
    private var iconified=false
    private var restored=false
    override fun tick(host:DesktopPlatform) = with(host) {
        val s=scene.state
        check(s.status!=miumiu.audio.Status.ERROR) { s.error }
        check(s.status!=miumiu.audio.Status.ENDED) { "Track ended too soon" }
        if(s.outputMicros<=0) return@with
        if(start==0.0) start=glfwGetTime()
        val elapsed=glfwGetTime()-start
        val sec=s.outputMicros/1000000
        check(elapsed-sec<5) { "Output stalled" }
        if(sec/10!=last) {
            last=sec/10
            println("audio sec=$sec elapsed=$elapsed pcm=${s.pcmBytes} minimized=${minimized()}")
        }
        if(soak && sec>=30 && !iconified) {
            glfwIconifyWindow(window)
            iconified=true
        }
        if(soak && sec>=590 && !restored) {
            glfwRestoreWindow(window)
            restored=true
        }
        if(soak && sec>=601 && elapsed>=600) {
            check(!minimized() && saved)
            glfwSetWindowShouldClose(window,true)
        }
    }
    override fun frame(host:DesktopPlatform) = with(host) {
        if(!saved && scene.state.outputMicros>=3000000 && !page.animating && page.art!=null) {
            check(ImageIO.write(gpu.read(w,h),"png",root.resolve("playing.png").toFile()))
            saved=true
            if(!soak) glfwSetWindowShouldClose(window,true)
        }
    }
}
