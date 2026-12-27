package miumiu.audio

import me.sorihiko.dango.music.JavaSoundOutput
import javax.sound.sampled.*

internal class AudioEngine {
    @Volatile var open=false
        private set
    fun play(request:PlaybackState,active:()->Boolean,
             publish:(JavaSoundOutput,Long,Long,Long)->Float) {
        val source=LocalMediaSource.open(checkNotNull(request.track),active)
        source.decoder.use { decoder ->
            val offset=decoder.skipTo(request.position.coerceAtMost((source.duration-100).coerceAtLeast(0)),active).toLong()
            if(!active()) return
            val first=decoder.read() ?: throw MediaError("无可播放音频")
            require(first.rate in 8000..192000 && first.channels in 1..2)
            val format=AudioFormat(first.rate.toFloat(),16,first.channels,true,false)
            val line=try { AudioSystem.getSourceDataLine(format) }
                catch(_:Exception) { throw MediaError("音频设备不可用") }
            val out=JavaSoundOutput(line)
            try {
                try { line.open(format, first.rate/10*format.frameSize) }
                catch(_:Exception) { throw MediaError("音频设备无法打开") }
                open=true
                val block=ByteArray(4096)
                var bytes=0L
                var volume=-1f
                var frame=first
                while(active()) {
                    require(frame.rate==first.rate && frame.channels==first.channels && frame.length>0)
                    var i=0
                    while(i<frame.length && active()) {
                        val v=publish(out,offset,source.duration,bytes)
                        if(!active()) return
                        if(v!=volume) { out.setVolume(v); volume=v }
                        val n=minOf(block.size/2,frame.length-i)
                        for(j in 0 until n) {
                            val sample=frame.samples[i+j].toInt()
                            block[j*2]=sample.toByte()
                            block[j*2+1]=(sample shr 8).toByte()
                        }
                        try { out.write(block,0,n*2) }
                        catch(_:Exception) { throw MediaError("音频设备停止响应") }
                        bytes+=n*2
                        i+=n
                    }
                    if(!active()) return
                    frame=decoder.read() ?: break
                }
                // Do not block in native drain: pause/cancel must work until the last frame.
                val submitted=bytes/format.frameSize
                var previous=-1L
                var moved=System.nanoTime()
                while(active()) {
                    val v=publish(out,offset,source.duration,bytes)
                    if(!active()) return
                    if(volume!=v) { out.setVolume(v); volume=v }
                    val played=line.longFramePosition
                    if(played>=submitted) {
                        publish(out,offset,source.duration,bytes)
                        break
                    }
                    if(previous!=played) {
                        previous=played
                        moved=System.nanoTime()
                    } else if(System.nanoTime()-moved>2_000_000_000L) {
                        throw MediaError("音频设备停止响应")
                    }
                    Thread.sleep(5)
                }
            } finally {
                try {
                    if(line.isOpen) try { out.stop() } finally { out.flush() }
                } finally {
                    try { out.close() } finally { open=line.isOpen }
                }
            }
        }
    }
}
