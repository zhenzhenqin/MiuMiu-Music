package miumiu

import miumiu.audio.*
import java.nio.file.*
import java.io.*
import java.util.concurrent.*
import java.util.zip.CRC32
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.JNI
import org.lwjgl.system.windows.WinBase

private val driveType by lazy { WinBase.GetProcAddress(WinBase.GetModuleHandle("kernel32.dll"),"GetDriveTypeW").also { check(it!=0L) } }

// Reject UNC, mapped network drives and any reparse point before descending.
internal fun localPath(path:Path):Boolean = runCatching {
    val p=path.toAbsolutePath().normalize()
    val root=p.root ?: return false
    if(root.toString().startsWith("\\\\")) return false
    val kind=MemoryStack.stackPush().use { JNI.callPI(org.lwjgl.system.MemoryUtil.memAddress(it.UTF16(root.toString())),driveType) }
    if(kind !in listOf(2,3,6)) return false
    var node=root
    for(part in p) {
        node=node.resolve(part)
        if((Files.getAttribute(node,"dos:attributes",LinkOption.NOFOLLOW_LINKS) as Int) and 0x400 != 0) return false
    }
    true
}.getOrDefault(false)

data class CollectionState(val tracks:List<Track> = emptyList(),val recent:List<Path> = emptyList(),
    val dynamic:Boolean=true,val reduced:Boolean=false,val volume:Float=.35f)

class Catalog internal constructor(private val root:Path, private val beforeCheck:(Path)->Unit = {}):Closeable {
    private val db=root.resolve("library.bin")
    private val backup=root.resolve("library.bak")
    private val io=Executors.newSingleThreadExecutor { Thread(it,"library-io").apply { isDaemon=true } }
    private val tags=LibraryArt()
    private val scans=Executors.newSingleThreadExecutor { Thread(it,"library-scan").apply { isDaemon=true } }
    private val epoch=java.util.concurrent.atomic.AtomicLong()
    private var job:Future<*>?=null
    @Volatile var busy=false
        private set
    @Volatile var message=""
    @Volatile var state=restore(db) ?: restore(backup) ?: CollectionState()
        private set
    private val thumbnails=object:LinkedHashMap<Path,Artwork>(16,.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Path,Artwork>?)=size>14
    }
    private val pending=mutableSetOf<Path>()
    @Volatile var revision=0
        private set

    private fun restore(file:Path):CollectionState?=runCatching {
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || Files.size(file) !in 16..16777216) return null
        val data=Files.readAllBytes(file)
        DataInputStream(data.inputStream()).use { input ->
            check(input.readLong()==CRC32().apply { update(data,8,data.size-8) }.value)
            check(input.readInt()==1)
            val dynamic=input.readBoolean()
            val reduced=input.readBoolean()
            val v=input.readFloat().also { require(it in 0f..1f) }
            val tracks=List(input.readInt().also { require(it in 0..1500) }) {
                Track(Path.of(input.readUTF()),input.readUTF(),input.readUTF(),input.readUTF())
            }
            val recent=List(input.readInt().also { require(it in 0..20) }) { Path.of(input.readUTF()) }
            CollectionState(tracks,recent,dynamic,reduced,v)
        }
    }.getOrNull()

    private fun save(s:CollectionState) {
        val body=ByteArrayOutputStream()
        DataOutputStream(body).use { out ->
            out.writeInt(1); out.writeBoolean(s.dynamic); out.writeBoolean(s.reduced); out.writeFloat(s.volume)
            out.writeInt(s.tracks.size)
            for(t in s.tracks) {
                out.writeUTF(t.file.toString()); out.writeUTF(t.title); out.writeUTF(t.artist); out.writeUTF(t.album)
            }
            out.writeInt(s.recent.size)
            s.recent.forEach { out.writeUTF(it.toString()) }
        }
        val bytes=body.toByteArray()
        for(target in listOf(db,backup)) {
            val tmp=Files.createTempFile(root,"library-",".tmp")
            try {
                DataOutputStream(Files.newOutputStream(tmp)).use { out ->
                    out.writeLong(CRC32().apply { update(bytes) }.value); out.write(bytes)
                }
                Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)
            } finally { Files.deleteIfExists(tmp) }
        }
    }
    @Synchronized fun change(fn:(CollectionState)->CollectionState) {
        state=fn(state)
        val snapshot=state
        io.execute { if(snapshot===state) try { save(snapshot) } catch(_:Exception) { message="保存失败" } }
    }
    fun remove(path:Path)=change { s->s.copy(tracks=s.tracks.filterNot { it.file==path },recent=s.recent.filterNot { it==path }) }
    fun played(track:Track) {
        if(state.tracks.any { it.file==track.file }) change { s ->
            s.copy(recent=(listOf(track.file)+s.recent.filterNot { it==track.file }).take(20))
        }
    }
    @Synchronized fun thumb(track:Track):Artwork? {
        val file=track.file
        thumbnails[file]?.let { return it }
        if(pending.size<12 && pending.add(file)) scans.execute {
            val art=runCatching { tags.read(track) }.getOrElse { Artwork(track) }
            val data=art.pixels
            val small=if(data==null) Artwork(track) else Artwork(track,192,IntArray(192*192) {
                data[(it/192*art.side/192)*art.side+it%192*art.side/192]
            },art.accent)
            synchronized(this) { thumbnails[file]=small; pending.remove(file); revision++ }
        }
        return null
    }
    // One active validation and one replaceable pending selection. Never wait for tags.
    private val selections=ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,ArrayBlockingQueue(1),
        ThreadFactory { Thread(it,"library-selection").apply { isDaemon=true } },
        ThreadPoolExecutor.DiscardOldestPolicy())
    @Volatile private var intent=0L

    // Serialize the last intent check and controller submission, never disk I/O.
    @Synchronized fun transport(action:()->Unit) {
        intent++
        action()
    }
    @Synchronized fun playLocal(paths:List<Path>,player:PlaybackController) {
        if(paths.isEmpty() || selections.isShutdown) return
        val request=++intent
        selections.execute {
            val valid=ArrayList<Path>()
            for(path in paths) {
                if(request!=intent) return@execute
                beforeCheck(path)
                if(localPath(path)) valid.add(path)
                else if(valid.isEmpty()) break
            }
            synchronized(this) {
                if(request==intent) {
                    if(valid.isNotEmpty()) player.open(valid) else message="文件不可用"
                }
            }
        }
    }
    @Synchronized fun cancel() { epoch.incrementAndGet(); job?.cancel(true); busy=false }
    @Synchronized fun import(paths:List<Path>,play:((List<Path>)->Unit)?=null) {
        if(paths.isEmpty() || selections.isShutdown) return
        val request=if(play!=null) ++intent else intent
        cancel()
        val id=epoch.get()
        busy=true
        message=""
        job=scans.submit {
            val found=linkedMapOf<Path,Track>()
            var visits=0
            fun visit(file:Path,depth:Int) {
                if(id!=epoch.get() || visits++>=4000 || found.size>=1500) return
                beforeCheck(file)
                if(!localPath(file)) return
                if(Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS)) {
                    if(depth>=5 || file.parent==null) return
                    Files.newDirectoryStream(file).use { stream ->
                        for(child in stream) {
                            if(id!=epoch.get() || visits>=4000 || found.size>=1500) break
                            runCatching { visit(child,depth+1) }
                        }
                    }
                } else if(file.fileName.toString().substringAfterLast('.').lowercase() in setOf("wav","mp3","flac","ogg")
                    && Files.isRegularFile(file) && file.toString().length<=1024) {
                    val base=Track(file)
                    val meta=runCatching { tags.read(base,metadataOnly=true).track }.getOrDefault(base)
                    found[file]=meta.copy(cover=null,lyrics=emptyList())
                }
            }
            try {
                for(p in paths.take(1500)) {
                    if(id!=epoch.get()) break
                    runCatching { visit(p.toAbsolutePath().normalize(),0) }
                }
                synchronized(this) {
                    if(id!=epoch.get()) return@submit
                    if(found.isEmpty()) message="没有可导入的本地音频"
                    else {
                        val known=state.tracks.mapTo(hashSetOf()) { it.file }
                        var remaining=1500-known.size
                        val accepted=found.values.filter { it.file in known || remaining-- > 0 }
                        if(accepted.size<found.size || visits>=4000 || found.size>=1500)
                            message="达到导入上限，已保留原有歌曲"
                        if(accepted.isNotEmpty()) {
                            change { s->s.copy(tracks=accepted+s.tracks.filterNot { it.file in found }) }
                            if(request==intent) play?.invoke(accepted.map { it.file })
                        }
                    }
                }
            } finally { if(id==epoch.get()) busy=false }
        }
    }
    override fun close() {
        cleanup({ synchronized(this) { intent++; cancel() } },
            { selections.shutdownNow() },{ scans.shutdownNow() },
            { check(selections.awaitTermination(3,TimeUnit.SECONDS)) },
            { check(scans.awaitTermination(3,TimeUnit.SECONDS)) },
            tags::close,{ io.shutdown() },{ check(io.awaitTermination(4,TimeUnit.SECONDS)) })
    }
}
