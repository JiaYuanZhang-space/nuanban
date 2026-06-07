// 客户端→服务器 消息类型
export type ClientMessage =
  | { type: 'auth'; deviceId: string; token: string }
  | { type: 'call'; to: string }
  | { type: 'accept'; to: string }
  | { type: 'reject'; to: string }
  | { type: 'hangup'; to: string }
  | { type: 'offer'; to: string; sdp: string }
  | { type: 'answer'; to: string; sdp: string }
  | { type: 'ice'; to: string; candidate: unknown };

// 服务器→客户端 消息类型
export type ServerMessage =
  | { type: 'auth-ok' }
  | { type: 'auth-fail'; reason: string }
  | { type: 'incoming-call'; from: string }
  | { type: 'accepted'; from: string }
  | { type: 'rejected'; from: string }
  | { type: 'hangup'; from: string }
  | { type: 'offer'; from: string; sdp: string }
  | { type: 'answer'; from: string; sdp: string }
  | { type: 'ice'; from: string; candidate: unknown }
  | { type: 'peer-offline'; to: string }
  | { type: 'error'; reason: string };

const isStr = (v: unknown): v is string => typeof v === 'string' && v.length > 0;

// 解析+校验客户端原始文本。非法返回 null。
export function parseClientMessage(raw: string): ClientMessage | null {
  let obj: any;
  try {
    obj = JSON.parse(raw);
  } catch {
    return null;
  }
  if (!obj || typeof obj !== 'object') return null;

  switch (obj.type) {
    case 'auth':
      return isStr(obj.deviceId) && isStr(obj.token)
        ? { type: 'auth', deviceId: obj.deviceId, token: obj.token }
        : null;
    case 'call':
    case 'accept':
    case 'reject':
    case 'hangup':
      return isStr(obj.to) ? { type: obj.type, to: obj.to } : null;
    case 'offer':
    case 'answer':
      return isStr(obj.to) && isStr(obj.sdp)
        ? { type: obj.type, to: obj.to, sdp: obj.sdp }
        : null;
    case 'ice':
      return isStr(obj.to) && obj.candidate != null
        ? { type: 'ice', to: obj.to, candidate: obj.candidate }
        : null;
    default:
      return null;
  }
}

// 序列化服务器消息
export function encodeServerMessage(msg: ServerMessage): string {
  return JSON.stringify(msg);
}
