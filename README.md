# 暖伴

远程协助老人手机的安卓 App。儿女远程查看 / 控制 / 语音协助家里老人（如荣耀 30）的手机。

> 项目目录用 ASCII 名 `nuanban`（避免中文路径撑坏 Android 工具链）；App 显示名仍是「暖伴」（见 `app/src/main/res/values/strings.xml`）。

## 目录

```
nuanban/
├─ docs/      设计文档与 spec/plan
├─ app/       安卓客户端（原生 Kotlin + Jetpack Compose，一个 app 两角色：老人端 / 儿女端）
└─ server/    自建后端（绑定关系 + Signaling + 推送唤醒 + coturn）
```

## 三大功能

1. 远程查看：实时看老人手机屏幕
2. 远程控制：远程点击/滑动/输入
3. 语音对话：全程双向语音

## 技术栈

- 客户端：原生 Kotlin + Jetpack Compose（AGP 9.2.1 / Gradle 9.4.1 / minSdk 26 / compileSdk 36）
- 后端：Node + TypeScript（见 `server/README.md`）
- 连接：WebRTC P2P（DTLS-SRTP 加密），自建 Signaling + coturn
- 推送唤醒：华为 HMS Push（荣耀 30）
- 控制：AccessibilityService 注入；画面：MediaProjection 录屏

## 状态

P1 后端完成（31 测试）。P2 安卓端进行中：详见 `docs/superpowers/plans/`。
