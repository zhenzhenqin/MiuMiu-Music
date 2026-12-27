package miumiu

import miumiu.audio.*
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.awt.Color
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.nio.file.*
import java.util.concurrent.*
import java.util.logging.Level
import java.util.logging.Logger
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import kotlin.math.max

data class Artwork(val track:Track, val side:Int=0, val pixels:IntArray?=null, val accent:Int=0xadaeb8)

private val timeCode=Regex("""\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
internal fun parseLyrics(text:String):List<Lyric> {
    val offset=Regex("""(?i)\[offset:([+-]?\d+)]""").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val lines=ArrayList<Lyric>()
    for(line in text.lineSequence()) {
        val content=line.substringAfterLast(']',"").trim().take(512)
        if(content.isEmpty()) continue
        for(match in timeCode.findAll(line)) {
            val (m,s,f)=match.destructured
            lines+=Lyric((m.toLong()*60+s.toLong())*1000+f.padEnd(3,'0').toLong()-offset,content)
            if(lines.size>=3000) return lines.sortedBy { it.ms }
        }
    }
    return lines.sortedBy { it.ms }
}

// Single pending request, bounded decoded LRU. No GL or online service on this thread.
class LibraryArt:Closeable {
    private val worker=ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,ArrayBlockingQueue(1),
        ThreadFactory { Thread(it,"miumiu-art").apply { isDaemon=true } },
        ThreadPoolExecutor.DiscardOldestPolicy())
    private val cache=object:LinkedHashMap<Path,Artwork>(4,.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Path,Artwork>?)=size>3
    }
    private var job:Future<*>?=null
    private var requested:Path?=null
    @Volatile private var completed=-1L
    private val epoch=java.util.concurrent.atomic.AtomicLong()
    @Volatile private var ready:Artwork?=null
    companion object { private val tagLog=Logger.getLogger("org.jaudiotagger").apply { level=Level.OFF } }

    fun poll(track:Track?):Artwork? {
        if(track?.file!=requested) {
            val id=epoch.incrementAndGet()
            job?.cancel(true)
            requested=track?.file
            ready=null
            if(track!=null) job=worker.submit {
                val art=cache[track.file] ?: try { read(track) } catch(_:Exception) { Artwork(track) }
                if(id==epoch.get()) {
                    cache[track.file]=art
                    ready=art
                    completed=id
                }
            }
        }
        return ready?.takeIf { completed==epoch.get() }?.takeIf { it.track.file==track?.file }
    }
    override fun close() {
        epoch.incrementAndGet()
        cleanup({ job?.cancel(true) },{ worker.shutdownNow() },
            { check(worker.awaitTermination(2,TimeUnit.SECONDS)) { "Artwork worker timeout" } })
    }
    private fun regular(p:Path,limit:Long)=localPath(p) && Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS) && Files.size(p) in 1..limit
    internal fun read(base:Track,metadataOnly:Boolean=false):Artwork {
        val file=base.file.toAbsolutePath().normalize()
        if(!localPath(file) || !Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) return Artwork(base)
        fun sibling(ext:String)=file.resolveSibling(file.fileName.toString().substringBeforeLast('.')+"."+ext)
        val lrc=sibling("lrc")
        val lyrics=try {
            if(!metadataOnly && regular(lrc,524288)) parseLyrics(Files.readString(lrc)) else emptyList()
        } catch(_:Exception) { emptyList() }
        val tag=try {
            if(file.fileName.toString().substringAfterLast('.').lowercase() in setOf("flac","mp3","ogg")
                && Files.size(file)<=67108864) AudioFileIO.read(file.toFile()).tag else null
        } catch(_:Exception) { null }
        fun field(key:FieldKey)=try { tag?.getFirst(key)?.trim()?.take(512).orEmpty() } catch(_:Exception) { "" }
        val info=base.copy(title=field(FieldKey.TITLE).ifBlank { base.title },artist=field(FieldKey.ARTIST),
            album=field(FieldKey.ALBUM),lyrics=lyrics)
        if(metadataOnly) return Artwork(info)
        for(ext in listOf("jpg","png","jpeg","embedded")) {
            if(Thread.interrupted()) throw CancellationException()
            val path=if(ext=="embedded") file else sibling(ext)
            try {
                val bytes=if(ext=="embedded") {
                    val art=tag?.firstArtwork ?: continue
                    if(art.isLinked) continue
                    art.binaryData ?: continue
                } else if(regular(path,8388608)) Files.newInputStream(path).use { it.readNBytes(8388609) } else continue
                if(bytes.size<=8388608) decode(bytes,info.copy(cover=path))?.let { return it }
            } catch(_:Exception) { /* A bad image must not discard tags or lyrics. */ }
        }
        return Artwork(info)
    }
    private fun decode(data:ByteArray,track:Track):Artwork? {
        MemoryCacheImageInputStream(ByteArrayInputStream(data)).use { input ->
            val reader=ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
            try {
                reader.setInput(input,true,true)
                val w=reader.getWidth(0)
                val h=reader.getHeight(0)
                if(w !in 1..8192 || h !in 1..8192 || w.toLong()*h>24000000) return null
                val step=(max(w,h)+767)/768
                val img=reader.read(0,reader.defaultReadParam.apply { setSourceSubsampling(step,step,0,0) })
                val side=minOf(img.width,img.height)
                val pixels=img.getRGB((img.width-side)/2,(img.height-side)/2,side,side,null,0,side)
                return Artwork(track,side,pixels,accent(pixels))
            } finally { reader.dispose() }
        }
    }
    // Adapted from Accent.pick: 24 hue bins weighted by saturation² × brightness.
    private fun accent(pixels:IntArray):Int {
        val weights=FloatArray(24)
        val hsb=FloatArray(3)
        for(i in pixels.indices step max(1,pixels.size/2400)) {
            val p=pixels[i]
            Color.RGBtoHSB(p shr 16 and 255,p shr 8 and 255,p and 255,hsb)
            if(hsb[1]>.18f && hsb[2]>.18f) weights[(hsb[0]*24).toInt()%24]+=hsb[1]*hsb[1]*hsb[2]
        }
        val k=weights.indices.maxBy { weights[it] }
        return if(weights[k]<1f) 0xadaeb8 else Color.HSBtoRGB((k+.5f)/24,.48f,1f) and 0xffffff
    }
}
