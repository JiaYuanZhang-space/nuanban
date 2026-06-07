// 唤醒离线被叫的推送抽象。P1 用桩，P4 接华为 HMS Push。
export interface PushService {
  // 通知 calleeDeviceId：caller 正在呼叫
  notifyIncomingCall(calleeDeviceId: string, callerDeviceId: string): Promise<void>;
}
