import { PushService } from './pushService';

// 记录所有推送调用，供测试断言 / 开发期看日志
export class StubPushService implements PushService {
  public calls: { callee: string; caller: string }[] = [];

  async notifyIncomingCall(calleeDeviceId: string, callerDeviceId: string): Promise<void> {
    this.calls.push({ callee: calleeDeviceId, caller: callerDeviceId });
    // 开发期可见
    console.log(`[push:stub] wake ${calleeDeviceId} for call from ${callerDeviceId}`);
  }
}
