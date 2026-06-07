package com.nuanban.app.elder

import com.nuanban.app.rtc.ControlCommand

// 会话收到的控制命令 → 无障碍服务。两者不同生命周期，用单例桥接。
object ControlBus {
    @Volatile var injector: ((ControlCommand) -> Unit)? = null
    fun dispatch(cmd: ControlCommand) { injector?.invoke(cmd) }
}
