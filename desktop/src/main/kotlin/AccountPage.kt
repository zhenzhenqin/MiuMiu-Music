package miumiu

import me.sorihiko.dango.ui.LayoutBounds
import miumiu.audio.AccountStatus

/** No login code, QR images, secrets or account identifiers enter the renderer. */
internal fun drawAccount(canvas:DeskCanvas,status:AccountStatus)=with(canvas) {
    val hint=when(status) {
        AccountStatus.DISCONNECTED -> "尚未验证账户状态。官方工具中的登录不会自动同步到 miumiu。"
        AccountStatus.SIGNED_OUT -> "请在网易云音乐官方工具中登录。"
        AccountStatus.WAITING -> "请用手机网易云音乐 App 扫描官方工具中的二维码。"
        AccountStatus.AUTHORIZED -> "可用操作由官方工具和当前曲目的授权范围决定。"
        AccountStatus.EXPIRED -> "请在官方工具中重新授权，完成后再连接。"
        AccountStatus.FAILED -> "授权未完成。请查看官方提示，自动请求已停止。"
        AccountStatus.LIMITED -> "已暂停请求。请遵循官方提示，勿重复登录。"
        AccountStatus.OFFLINE -> "连接中断。请检查网络后重新连接。"
        AccountStatus.LOGGED_OUT -> "当前会话已结束。"
    }
    stamp(ink.text("音乐账户",18,240),640f,212f,.68f)
    stamp(ink.text("网易云音乐",36,500,true),640f,282f)
    pill(LayoutBounds(548f,342f,184f,52f))
    stamp(ink.text(status.label,18,164,true),640f,368f)
    stamp(ink.text(hint,19,790,false,2),640f,449f,.86f)
    stamp(ink.text("登录与退出请在官方工具中完成，切勿在此粘贴密钥。",15,740),640f,524f,.6f)
}
