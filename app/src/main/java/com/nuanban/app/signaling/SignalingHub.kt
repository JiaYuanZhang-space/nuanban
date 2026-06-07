package com.nuanban.app.signaling

import java.util.concurrent.CopyOnWriteArrayList

// 把单个共享 SignalingClient 收到的消息分发给多个监听者（主屏来电监听 + 通话页）。
// 各监听者只处理自己关心的消息类型，互不冲突。
class SignalingHub {
    private val listeners = CopyOnWriteArrayList<(Incoming) -> Unit>()

    // 注册监听，返回移除函数
    fun add(listener: (Incoming) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun emit(msg: Incoming) {
        listeners.forEach { it(msg) }
    }
}
