package miumiu.audio

import me.sorihiko.dango.music.AudioDecoder
import me.sorihiko.dango.music.Mp3Probe
import javazoom.jl.decoder.Bitstream
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.*
import javax.sound.sampled.*
import java.util.concurrent.CancellationException

data class Lyric(val ms:Long,val text:String)
data class Track(
    val file:Path,
    val title:String=file.fileName?.toString()?.substringBeforeLast('.').orEmpty(),
    val artist:String="", val album:String="", val durationMs:Long=0,
    val cover:Path?=null, // the audio file itself denotes embedded art
    val lyrics:List<Lyric> = emptyList()
)

internal class LocalMediaSource(val decoder: AudioDecoder, val duration: Long) {
    companion object {
        private const val LIMIT = 64 * 1024 * 1024
        fun open(track: Track, active: () -> Boolean): LocalMediaSource {
            val path = track.file.toAbsolutePath().normalize()
            require(!path.toString().startsWith("\\\\") && Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
            val header = Files.newInputStream(path).use { it.readNBytes(512) }
            val kind = Mp3Probe.kind(header)
            if (kind == "riff") return wave(path)
            require(kind in listOf("id3","mpeg-like","flac","ogg-vorbis"))
            val size = Files.size(path)
            if (size > LIMIT) throw MediaError("压缩文件超过 64 MiB")
            val bytes = ByteArray(size.toInt())
            DataInputStream(Files.newInputStream(path)).use { input ->
                var offset = 0
                while (offset < bytes.size) {
                    if (!active()) throw CancellationException()
                    val n = minOf(65536,bytes.size-offset)
                    input.readFully(bytes,offset,n)
                    offset += n
                }
            }
            val duration = when (kind) {
                "flac" -> {
                    val packed = ByteBuffer.wrap(bytes).getLong(18)
                    (packed and 0xfffffffffL) * 1000 / (packed ushr 44)
                }
                "ogg-vorbis" -> {
                    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    val rate = buf.getInt(27+(bytes[26].toInt() and 255)+12)
                    val page = (bytes.size-27 downTo maxOf(0,bytes.size-65536)).first {
                        buf.getInt(it)==0x5367674f && bytes[it+4].toInt()==0
                    }
                    buf.getLong(page+6)*1000/rate
                }
                else -> mp3Duration(bytes,active)
            }
            require(duration > 0)
            val decoder=AudioDecoder.open(bytes)
            // JLayer Layer III frames can refer to the preceding bit reservoir.
            // Decode discarded frames too; header-only seeking can yield an empty first frame.
            return LocalMediaSource(if(kind=="id3" || kind=="mpeg-like") WarmMp3(decoder) else decoder,duration)
        }

        private fun mp3Duration(bytes: ByteArray, active: () -> Boolean): Long {
            if (Mp3Probe.kind(bytes)=="id3") {
                var tagSize=0
                for (i in 6..9) {
                    require(bytes[i]>=0)
                    tagSize=tagSize*128+bytes[i]
                }
                require(tagSize<=bytes.size-10)
            }
            val stream=Bitstream(ByteArrayInputStream(bytes))
            var ms=0.0
            try {
                while (active()) {
                    val header=stream.readFrame() ?: return ms.toLong()
                    ms+=header.ms_per_frame()
                    stream.closeFrame()
                }
                throw CancellationException()
            } finally { stream.close() }
        }

        private fun wave(path: Path): LocalMediaSource {
            val input=AudioSystem.getAudioInputStream(path.toFile())
            try {
                val f=input.format
                require(f.channels in 1..2 && f.sampleRate in 8000f..192000f && input.frameLength>0)
                val fmt=AudioFormat(f.sampleRate,16,f.channels,true,false)
                val pcm=AudioSystem.getAudioInputStream(fmt,input)
                return LocalMediaSource(Wave(pcm), (input.frameLength*1000.0/f.sampleRate).toLong())
            } catch(e:Exception) { input.close(); throw e }
        }
    }
}

private class WarmMp3(private val raw:AudioDecoder):AudioDecoder by raw {
    override fun skipTo(ms:Long,active:()->Boolean):Float {
        var elapsed=0.0
        while(elapsed<ms && active()) {
            val frame=raw.read() ?: break
            elapsed+=frame.durationMs
        }
        return elapsed.toFloat()
    }
}

private class Wave(private val stream: AudioInputStream): AudioDecoder {
    private val bytes=ByteArray(4096)
    private val samples=ShortArray(2048)
    private val shorts=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    override fun read(): AudioDecoder.Frame? {
        val n=stream.read(bytes)
        if(n<0) return null
        require(n>0)
        shorts.position(0).get(samples,0,n/2)
        return AudioDecoder.Frame(samples,n/2,stream.format.sampleRate.toInt(),stream.format.channels)
    }
    // Keep seeks bounded even for long PCM recordings. AudioInputStream skips whole frames.
    override fun skipTo(ms:Long,active:()->Boolean):Float {
        val frameSize=stream.format.frameSize
        val rate=stream.format.sampleRate.toLong()
        val target=ms*rate/1000*frameSize
        var skipped=0L
        while(skipped<target && active()) {
            val n=stream.skip(minOf(target-skipped,1024L*1024))
            if(n<=0) break
            skipped+=n
        }
        return skipped*1000f/(rate*frameSize)
    }
    override fun close()=stream.close()
}
internal class MediaError(message:String):Exception(message)
