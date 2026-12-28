package miumiu.audio

import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread

/** Sole owner of the active output. Never hold the dispatch lock while shutting down audio. */
class PlaybackController(initial:PlaybackBackend=LocalBackend()):PlaybackBackend {
    private val lock=Any()
    private var worker:Thread?=null
    private var current:PlaybackBackend?=initial
    private val switching get()=worker!=null
    private var closed=false
    private var failure=""
    private var offset=0L

    private fun active()=current?.takeUnless { switching || closed || failure.isNotEmpty() }
    override val account get()=synchronized(lock) { active()?.account ?: AccountStatus.DISCONNECTED }
    override val released get()=synchronized(lock) { closed && !switching && current?.released!=false }
    override val state get()=synchronized(lock) {
        val snapshot=active()?.state
        when {
            snapshot==null -> PlaybackState(status=when {
                failure.isNotEmpty() -> Status.ERROR
                switching -> Status.LOADING
                else -> Status.IDLE
            },error=failure,generation=offset,capabilities=emptySet())
            offset==0L -> snapshot
            else -> snapshot.copy(generation=offset+snapshot.generation)
        }
    }

    // Only explicit requests create sessions. Factories must construct a fresh, idle backend.
    fun switchBackend(create:()->PlaybackBackend):CompletableFuture<Boolean> = synchronized(lock) {
        if(closed || switching) return CompletableFuture.completedFuture(false)
        val old=current
        offset+=(old?.state?.generation ?: 0L)+1
        val result=CompletableFuture<Boolean>()
        failure=""
        val job=thread(start=false,isDaemon=true,name="miumiu-handoff") {
            var installed=false
            try {
                old?.close()
                check(old?.released!=false)
                val allowed=synchronized(lock) {
                    current=null
                    !closed
                }
                if(allowed) {
                    val next=create()
                    installed=synchronized(lock) {
                        current=next
                        !closed
                    }
                    if(!installed) next.close()
                }
            } catch(_:Exception) {
                synchronized(lock) {
                    failure=if(current!=null) "未确认原音源已停止，已取消切换" else "音源初始化失败"
                }
            } finally {
                synchronized(lock) { worker=null }
                result.complete(installed)
            }
        }
        worker=job
        job.start()
        result
    }

    private inline fun dispatch(call:PlaybackBackend.()->Unit) {
        synchronized(lock) { active()?.call() }
    }
    override fun open(paths:List<Path>)=dispatch { open(paths) }
    override fun move(delta:Int)=dispatch { move(delta) }
    override fun toggle()=dispatch { toggle() }
    override fun setPaused(value:Boolean)=dispatch { setPaused(value) }
    override fun seek(fraction:Float)=dispatch { seek(fraction) }
    override fun volume(v:Float)=dispatch { volume(v) }
    override fun repeatOne()=dispatch { repeatOne() }
    override fun stop()=dispatch { stop() }

    override fun close() {
        val job=synchronized(lock) {
            closed=true
            worker
        }
        job?.join(6000)
        check(!synchronized(lock) { switching }) { "Backend handoff timed out" }
        val last=synchronized(lock) { current }
        if(last!=null && !last.released) last.close()
        check(released) { "Backend release unconfirmed" }
    }
}
