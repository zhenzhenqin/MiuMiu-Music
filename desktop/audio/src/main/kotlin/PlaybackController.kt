package miumiu.audio

import java.nio.file.Path

private val LOCAL_CONTROLS=Capability.entries.toSet()

enum class Status { IDLE, LOADING, PLAYING, PAUSED, ENDED, ERROR }
data class PlaybackState(
    val status:Status=Status.IDLE, val track:Track?=null, val index:Int=0, val count:Int=0,
    val position:Long=0, val duration:Long=0, val volume:Float=.35f, val repeatOne:Boolean=false,
    val error:String="", val pcmBytes:Long=0, val outputMicros:Long=0, val generation:Long=0,
    val online:OnlineTrack?=null, val capabilities:Set<Capability> = LOCAL_CONTROLS
) {
    val hasTrack get()=track!=null || online!=null
    fun supports(c:Capability)=c in capabilities
}
internal class PlaybackQueue(val tracks:List<Track>) {
    var index=0
    fun move(delta:Int) { index=Math.floorMod(index+delta,tracks.size) }
    fun advance(repeatOne:Boolean):Boolean {
        if(repeatOne) return true
        if(index+1>=tracks.size) return false
        index++
        return true
    }
}

// One replaceable request, one worker. Only the worker touches decoder or line.
class LocalBackend:PlaybackBackend {
    private val lock=Object()
    private var queue=PlaybackQueue(emptyList())
    @Volatile private var paused=false
    @Volatile private var closed=false
    @Volatile override var state=PlaybackState()
        private set
    private val engine=AudioEngine()
    private val worker=Thread(::run,"miumiu-audio").apply { isDaemon=true; start() }
    override val released get() = !worker.isAlive && !engine.open

    override fun open(paths:List<Path>) = synchronized(lock) {
        if(paths.isNotEmpty() && !closed) {
            queue=PlaybackQueue(paths.map { Track(it) })
            load()
        }
    }
    private fun load(ms:Long=0,hold:Boolean=false,duration:Long=0) {
        paused=hold
        state=PlaybackState(Status.LOADING,queue.tracks[queue.index],queue.index,queue.tracks.size,
            position=ms,duration=duration,volume=state.volume,repeatOne=state.repeatOne,generation=state.generation+1)
        lock.notifyAll()
    }
    override fun move(delta:Int) = synchronized(lock) {
        if(queue.tracks.isNotEmpty()) { queue.move(delta); load() }
    }
    override fun toggle() = synchronized(lock) {
        when(state.status) {
            Status.ENDED,Status.ERROR -> load()
            Status.IDLE -> Unit
            else -> { paused=!paused; lock.notifyAll() }
        }
    }
    // SMTC can issue pause and play before the line has published its next snapshot.
    override fun setPaused(value:Boolean) = synchronized(lock) {
        if(!closed && state.status in listOf(Status.PLAYING,Status.LOADING,Status.PAUSED)) {
            paused=value
            lock.notifyAll()
        }
    }
    override fun seek(fraction:Float) = synchronized(lock) {
        if(state.duration>0 && fraction.isFinite())
            load((state.duration*fraction.coerceIn(0f,1f)).toLong(),paused,state.duration)
    }
    override fun volume(v:Float) = synchronized(lock) {
        if(v.isFinite()) state=state.copy(volume=v.coerceIn(0f,1f))
    }
    override fun repeatOne() = synchronized(lock) { state=state.copy(repeatOne=!state.repeatOne) }
    override fun stop() = synchronized(lock) {
        queue=PlaybackQueue(emptyList())
        state=PlaybackState(volume=state.volume,generation=state.generation+1)
        lock.notifyAll()
    }

    private fun run() {
        while(true) {
            val request=synchronized(lock) {
                while(!closed && state.status!=Status.LOADING) lock.wait()
                if(closed) return
                state
            }
            fun active()=!closed && request.generation==state.generation
            try {
                engine.play(request,::active) { out,offset,duration,bytes ->
                    // No Java Sound call may hold the UI command monitor.
                    fun report(status:Status) {
                        val us=out.positionMicros
                        synchronized(lock) {
                            if(active()) state=state.copy(status=status,position=offset+us/1000,
                                duration=duration,pcmBytes=bytes,outputMicros=us)
                        }
                    }
                    if(active() && paused) {
                        out.stop()
                        report(Status.PAUSED)
                        synchronized(lock) { while(active() && paused) lock.wait() }
                    }
                    if(active()) {
                        if(!out.isRunning) out.start()
                        report(Status.PLAYING)
                    }
                    state.volume
                }
                synchronized(lock) {
                    if(active()) {
                        if(queue.advance(state.repeatOne)) load()
                        else state=state.copy(status=Status.ENDED)
                    }
                }
            } catch(e:Exception) {
                synchronized(lock) {
                    if(active()) state=state.copy(status=Status.ERROR,
                        error=if(e is MediaError) e.message!! else "文件无法读取或格式不支持")
                }
            }
        }
    }

    override fun close() {
        synchronized(lock) { closed=true; lock.notifyAll() }
        worker.join(5000)
        check(released) { "Audio worker did not exit" }
    }
}
