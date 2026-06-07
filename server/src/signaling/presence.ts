import { WebSocket } from 'ws';

// 在线设备注册表：deviceId → 当前 ws
export class Presence {
  private byDevice = new Map<string, WebSocket>();

  add(deviceId: string, ws: WebSocket): void {
    this.byDevice.set(deviceId, ws);
  }

  get(deviceId: string): WebSocket | undefined {
    return this.byDevice.get(deviceId);
  }

  isOnline(deviceId: string): boolean {
    return this.byDevice.has(deviceId);
  }

  remove(deviceId: string): void {
    this.byDevice.delete(deviceId);
  }

  // 仅当当前记录的就是这个 socket 时才删，防止重连竞态误删新连接
  removeSocket(deviceId: string, ws: WebSocket): void {
    if (this.byDevice.get(deviceId) === ws) {
      this.byDevice.delete(deviceId);
    }
  }
}
