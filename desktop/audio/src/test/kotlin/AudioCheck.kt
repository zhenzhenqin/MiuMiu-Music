package miumiu.audio

import java.nio.file.Files
import java.nio.file.Path

// Hardware integration suite, intentionally separate from hardware-free Gradle builds.
private fun PlaybackController.await(expectError:Boolean=false, test:(PlaybackState)->Boolean):PlaybackState {
    val deadline=System.nanoTime()+8_000_000_000L
    while(System.nanoTime()<deadline) {
        val s=state
        if(!expectError) check(s.status!=Status.ERROR) { s.error }
        if(test(s)) return s
        Thread.sleep(10)
    }
    error("Timeout: ${state.status} index=${state.index} ms=${state.position}")
}

fun main(args:Array<String>) {
    val root=Path.of(args.single())
    val wav=root.resolve("short.wav")
    val formats=listOf(wav,root.resolve("tone.mp3"),root.resolve("tone.flac"),root.resolve("tone.ogg"))
    var passed=0
    val failures=mutableListOf<String>()
    fun test(name:String,run:()->Unit) {
        try {
            run()
            println("PASS $name")
            passed++
        } catch(e:Exception) {
            failures+=name
            println("FAIL $name ${e.message}")
        }
    }
    test("queue") {
        val q=PlaybackQueue(formats.map(::Track))
        q.move(-1)
        check(q.index==3 && !q.advance(false))
        q.move(1)
        check(q.index==0 && q.advance(true) && q.index==0)
        check(q.advance(false) && q.index==1)
    }
    test("handoff between active local outputs") {
        val first=LocalBackend()
        PlaybackController(first).use { p ->
            p.open(listOf(wav))
            val before=p.await { it.outputMicros>100000 && it.status==Status.PLAYING }
            check(p.switchBackend {
                check(first.released)
                LocalBackend()
            }.get(6,java.util.concurrent.TimeUnit.SECONDS))
            p.open(listOf(wav))
            val after=p.await { it.outputMicros>100000 && it.status==Status.PLAYING }
            check(after.generation>before.generation && after.pcmBytes>0)
        }
    }
    for(file in formats) test(file.fileName.toString()) {
        PlaybackController().use { p ->
            check(p.state.status==Status.IDLE)
            p.open(listOf(file))
            p.await { it.status==Status.PLAYING && it.outputMicros>100000 }
            val end=p.await { it.status==Status.ENDED }
            println("pcm=${end.pcmBytes} deviceUs=${end.outputMicros} duration=${end.duration}")
            val seconds=if(file==wav) 1 else 3
            check(end.pcmBytes in (seconds*176400L-16384)..(seconds*176400L+16384))
            check(end.outputMicros in (seconds*1000000L-100000)..(seconds*1000000L+100000))
            check(kotlin.math.abs(end.duration-seconds*1000)<100)
        }
    }
    for(file in formats) test("seek ${file.fileName}") {
        PlaybackController().use { p ->
            p.open(listOf(file))
            val old=p.await { it.outputMicros>50000 }
            p.seek(.15f)
            p.seek(.55f)
            val now=p.await { it.generation==old.generation+2 && it.outputMicros>30000 }
            check(kotlin.math.abs(now.position-now.outputMicros/1000-old.duration*.55)<120)
            check(now.pcmBytes>0)
        }
    }
    test("compressed size cap") {
        val temp=Files.createTempFile(root,"oversize",".flac")
        try {
            java.io.RandomAccessFile(temp.toFile(),"rw").use {
                it.writeBytes("fLaC")
                it.setLength(64L*1024*1024+1)
            }
            PlaybackController().use { p ->
                p.open(listOf(temp))
                val err=p.await(true) { it.status==Status.ERROR }
                check("64 MiB" in err.error && err.pcmBytes==0L)
            }
        } finally { Files.deleteIfExists(temp) }
    }
    test("natural advance and end") {
        PlaybackController().use { p ->
            p.open(listOf(wav,formats[2]))
            p.await { it.index==0 && it.outputMicros>100000 }
            p.await { it.index==1 && it.outputMicros>100000 }
            check(p.await { it.status==Status.ENDED }.index==1)
        }
    }
    test("pause stable, seek paused, resume") {
        PlaybackController().use { p ->
            p.open(listOf(formats[2]))
            p.await { it.outputMicros>200000 }
            p.toggle()
            val hold=p.await { it.status==Status.PAUSED }
            Thread.sleep(350)
            check(p.state.position==hold.position && p.state.pcmBytes==hold.pcmBytes)
            p.seek(.5f)
            val seek=p.await { it.status==Status.PAUSED && it.position in 1500..1650 }
            p.toggle()
            p.await { it.status==Status.PLAYING && it.position>seek.position+150 && it.outputMicros>100000 }
        }
    }
    test("volume and stop") {
        PlaybackController().use { p ->
            p.open(listOf(wav))
            p.await { it.outputMicros>50000 }
            p.volume(-1f)
            check(p.state.volume==0f)
            p.volume(2f)
            check(p.state.volume==1f)
            p.stop()
            Thread.sleep(250)
            check(p.state.status==Status.IDLE && p.state.track==null)
        }
    }
    test("20 output transitions and rapid replacement") {
        PlaybackController().use { p ->
            p.open(formats)
            p.await { it.outputMicros>0 }
            repeat(20) { i ->
                p.move(1)
                p.await { it.index==(i+1)%4 && it.outputMicros>20000 && it.pcmBytes>0 }
            }
            repeat(25) { p.move(-1) }
            val final=p.state.generation
            p.await { it.index==3 && it.generation==final && it.outputMicros>80000 }
        }
    }
    test("single repeat") {
        PlaybackController().use { p ->
            p.repeatOne()
            p.open(formats)
            val first=p.await { it.outputMicros>50000 }
            p.await { it.generation>first.generation && it.index==0 && it.outputMicros>50000 }
        }
    }
    for((name,data) in listOf("truncated" to "fLaC", "unsupported" to "not music")) test(name) {
        val temp=Files.createTempFile(root,"invalid",".mp3")
        try {
            Files.writeString(temp,data)
            PlaybackController().use { p ->
                p.open(listOf(temp))
                val err=p.await(true) { it.status==Status.ERROR }
                check(err.error.isNotBlank() && err.pcmBytes==0L)
                p.open(listOf(wav))
                p.await { it.outputMicros>0 }
            }
        } finally { Files.deleteIfExists(temp) }
    }
    test("missing file") {
        PlaybackController().use { p ->
            p.open(listOf(root.resolve("absent.wav")))
            p.await(true) { it.status==Status.ERROR }
        }
    }
    test("shutdown while paused") {
        val p=PlaybackController()
        p.use {
            p.open(listOf(wav))
            p.await { it.outputMicros>0 }
            p.toggle()
            p.await { it.status==Status.PAUSED }
        }
        check(p.released && Thread.getAllStackTraces().keys.none { it.name=="miumiu-audio" })
    }
    for(action in listOf("pause","switch","close")) test("tail $action") {
        val p=PlaybackController()
        p.use {
            p.open(listOf(wav,formats[1]))
            p.await { it.pcmBytes==176400L && it.index==0 && it.status==Status.PLAYING }
            when(action) {
                "pause" -> {
                    p.toggle()
                    val held=p.await { it.status==Status.PAUSED }
                    Thread.sleep(180)
                    check(p.state.position==held.position && p.state.index==0)
                    p.toggle()
                    p.await { it.index==1 && it.outputMicros>0 }
                }
                "switch" -> {
                    p.move(1)
                    p.await { it.index==1 && it.outputMicros>0 }
                }
            }
        }
        check(p.released)
    }
    println("passed=$passed failed=${failures.size}")
    check(failures.isEmpty()) { failures.toString() }
}
