package miumiu.audio

import java.io.Closeable
import java.nio.file.Path

enum class Capability { TOGGLE, PREVIOUS, NEXT, SEEK, VOLUME, REPEAT, STOP }
enum class AccountStatus(val label:String) {
    DISCONNECTED("尚未连接"), SIGNED_OUT("未登录"), WAITING("等待扫码"), AUTHORIZED("已授权"),
    EXPIRED("登录已过期"), FAILED("登录失败"), LOGGED_OUT("已退出登录"), LIMITED("请求受限"),
    OFFLINE("连接中断")
}

// No path, URL, credentials or session identifiers in an online snapshot.
data class OnlineTrack(val id:String,val title:String,val artist:String,val album:String) {
    init { require(id.isNotBlank()) }
}
interface PlaybackBackend:Closeable {
    val state:PlaybackState
    val released:Boolean
    val account:AccountStatus get()=AccountStatus.DISCONNECTED
    fun open(paths:List<Path>)
    fun move(delta:Int)
    fun toggle()
    fun setPaused(value:Boolean)
    fun seek(fraction:Float)
    fun volume(v:Float)
    fun repeatOne()
    fun stop()
}

// This port accepts typed events from an authorized tool only. No polling or login here.
data class SessionUpdate(val revision:Long,val account:AccountStatus,val track:OnlineTrack?=null,
    val status:Status=Status.IDLE,val position:Long=0,val duration:Long=0,
    val controls:Set<Capability> = emptySet(),val volume:Float=.35f,val repeatOne:Boolean=false,
    // Internal play instance, assigned when a playback starts, including a replay of the same ID.
    val playInstance:Long=0)
data class PlayerCommand(val capability:Capability,val number:Float?=null,val paused:Boolean?=null)
interface OfficialControl:Closeable {
    // Nonblocking enqueue. The implementation owns and revokes its command queue.
    fun submit(command:PlayerCommand)
    fun cancelPending()
    // After bounded close, true only for confirmed silence and released resources.
    // Transport failure, an unconfirmed stop or a revoked session cannot imply silence.
    val released:Boolean
}

class NeteaseBackend(private val control:OfficialControl):PlaybackBackend {
    private var revision=-1L
    private var blocked=false
    private var instance=-1L
    private var instanceTrackId:String?=null
    private var closed=false
    @Volatile override var released=false
        private set
    @Volatile override var account=AccountStatus.DISCONNECTED
        private set
    @Volatile override var state=PlaybackState(capabilities=emptySet())
        private set

    @Synchronized fun accept(update:SessionUpdate) {
        if(closed || update.revision<=revision || blocked) return
        if(update.account==AccountStatus.AUTHORIZED) {
            if(update.playInstance<0 || update.playInstance<instance) return
            if(update.playInstance==instance && instanceTrackId!=null && update.track!=null &&
                instanceTrackId!=update.track.id) return
        }
        revision=update.revision
        val wasAuthorized=account==AccountStatus.AUTHORIZED
        account=update.account
        if(account!=AccountStatus.AUTHORIZED) {
            blocked=wasAuthorized || account in setOf(AccountStatus.EXPIRED,AccountStatus.FAILED,
                AccountStatus.LIMITED,AccountStatus.LOGGED_OUT,AccountStatus.OFFLINE)
            val detail=when(account) {
                AccountStatus.EXPIRED -> "请在官方工具中重新授权"
                AccountStatus.LIMITED -> "请求受限，已停止"
                AccountStatus.OFFLINE -> "连接中断，请检查网络后重新连接"
                AccountStatus.FAILED -> "授权失败，已停止"
                else -> ""
            }
            state=PlaybackState(status=if(detail.isEmpty()) Status.IDLE else Status.ERROR,
                error=detail,generation=state.generation+(if(state.online!=null) 1 else 0),capabilities=emptySet())
            control.cancelPending()
            return
        }
        val changed=update.playInstance!=instance || update.track?.id!=state.online?.id
        if(instance!=update.playInstance || update.track!=null) instanceTrackId=update.track?.id
        instance=update.playInstance
        val duration=update.duration.coerceAtLeast(0)
        val supported=update.controls.toMutableSet()
        if(duration==0L || update.track==null) supported.remove(Capability.SEEK)
        val position=update.position.coerceIn(0,duration.takeIf { it>0 } ?: Long.MAX_VALUE)
        state=PlaybackState(status=update.status,online=update.track,duration=duration,
            position=position,generation=state.generation+(if(changed) 1 else 0),capabilities=supported.toSet(),
            volume=update.volume.takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 0f,repeatOne=update.repeatOne)
    }

    @Synchronized private fun send(c:Capability,value:Float?=null,paused:Boolean?=null) {
        if(!closed && !blocked && account==AccountStatus.AUTHORIZED && state.supports(c))
            control.submit(PlayerCommand(c,value,paused))
    }
    override fun open(paths:List<Path>) { /* local paths never leave the device */ }
    override fun move(delta:Int) { if(delta!=0) send(if(delta>0) Capability.NEXT else Capability.PREVIOUS) }
    override fun toggle()=send(Capability.TOGGLE)
    override fun setPaused(value:Boolean)=send(Capability.TOGGLE,paused=value)
    override fun volume(v:Float) { if(v.isFinite()) send(Capability.VOLUME,v.coerceIn(0f,1f)) }
    override fun seek(fraction:Float) { if(fraction.isFinite()) send(Capability.SEEK,fraction.coerceIn(0f,1f)) }
    override fun repeatOne()=send(Capability.REPEAT)
    override fun stop()=send(Capability.STOP)
    override fun close() {
        synchronized(this) {
            if(closed) return
            closed=true
            state=PlaybackState(capabilities=emptySet())
            account=AccountStatus.DISCONNECTED
        }
        // Allow late callbacks to observe closed while the transport joins its workers.
        try { control.cancelPending() } finally {
            control.close()
            released=control.released
        }
    }
}
