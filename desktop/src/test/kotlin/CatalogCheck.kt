package miumiu

import miumiu.audio.PlaybackController
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private fun awaitCondition(done:()->Boolean) {
    val start=System.nanoTime()
    while(!done()) {
        check(System.nanoTime()-start<5_000_000_000L)
        Thread.sleep(10)
    }
}

// Use only the existing generated audio fixtures. Hold I/O at known boundaries.
fun main(args:Array<String>) {
    val fixtures=Path.of(args.single())
    val root=Files.createTempDirectory("miumiu-catalog-")
    val folder=Files.createDirectory(root.resolve("import"))
    val a=Files.copy(fixtures.resolve("short.wav"),folder.resolve("a.wav"))
    val b=fixtures.resolve("tone.flac")
    val scanning=CountDownLatch(1)
    val resumeScan=CountDownLatch(1)
    val selecting=CountDownLatch(1)
    val resumeSelect=CountDownLatch(1)
    val player=PlaybackController()
    player.use {
        player.volume(.03f)
        Catalog(root) { path ->
            if(path==folder) {
                scanning.countDown()
                check(resumeScan.await(10,TimeUnit.SECONDS))
            } else if(path==a && scanning.count==0L && resumeScan.count>0) {
                selecting.countDown()
                check(resumeSelect.await(5,TimeUnit.SECONDS))
            }
        }.use { catalog ->
            try {
                catalog.import(listOf(folder),player::open)
                check(scanning.await(3,TimeUnit.SECONDS))
                catalog.playLocal(listOf(a),player)
                check(selecting.await(3,TimeUnit.SECONDS))
                repeat(40) { catalog.playLocal(listOf(if(it%2==0) a else b),player) }
                resumeSelect.countDown()
                awaitCondition { player.state.outputMicros>0 && player.state.pcmBytes>0 }
                val first=player.state
                check(catalog.busy && first.track?.file==b && first.generation==1L)
                println("PASS scan busy, 41 selections, generation=1 pcm=${first.pcmBytes} us=${first.outputMicros}")
                resumeScan.countDown()
                awaitCondition { !catalog.busy }
                check(catalog.state.tracks.single().file==a)
                check(player.state.generation==1L && player.state.track?.file==b)
                println("PASS import completed without stale autoplay")
                catalog.import(listOf(a),player::open)
                awaitCondition { !catalog.busy }
                check(player.state.generation==2L && player.state.track?.file==a)
                println("PASS fresh import autoplay")
            } finally {
                resumeScan.countDown()
                resumeSelect.countDown()
            }
        }
    }
    check(player.released)
    Files.delete(a)
    Files.delete(folder)
    for(name in listOf("library.bin","library.bak")) Files.deleteIfExists(root.resolve(name))
    Files.delete(root)
    println("PASS shutdown")
}
