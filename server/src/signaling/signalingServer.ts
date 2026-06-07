import { WebSocket, WebSocketServer } from 'ws';
import { BindingService } from '../binding/bindingService';
import { PushService } from '../push/pushService';
import { Presence } from './presence';
import { ClientMessage, ServerMessage, parseClientMessage, encodeServerMessage } from './messages';

// 每个连接挂的状态
interface ConnState { deviceId: string | null; }

export function attachSignaling(
  wss: WebSocketServer,
  svc: BindingService,
  push: PushService,
  presence: Presence = new Presence()
): Presence {
  wss.on('connection', (ws: WebSocket) => {
    const state: ConnState = { deviceId: null };
    console.log('[ws] connection opened');

    const reply = (msg: ServerMessage) =>
      ws.send(encodeServerMessage(msg), (err) => {
        if (err) console.error('[signaling] reply send error:', err);
      });

    ws.on('message', (data) => {
      const msg = parseClientMessage(data.toString());
      if (!msg) {
        reply({ type: 'error', reason: 'bad message' });
        return;
      }

      if (msg.type === 'auth') {
        const deviceId = svc.authDevice(msg.token);
        if (!deviceId || deviceId !== msg.deviceId) {
          reply({ type: 'auth-fail', reason: 'bad token' });
          return;
        }
        state.deviceId = deviceId;
        presence.add(deviceId, ws);
        console.log(`[ws] auth OK ${deviceId}`);
        reply({ type: 'auth-ok' });
        return;
      }

      if (!state.deviceId) {
        reply({ type: 'error', reason: 'not authenticated' });
        return;
      }

      handleSignal(msg, state.deviceId, presence, svc, push, reply);
    });

    ws.on('close', () => {
      if (state.deviceId) presence.removeSocket(state.deviceId, ws);
    });
  });

  return presence;
}

// 处理需要鉴权后的转发类消息
function handleSignal(
  msg: Exclude<ClientMessage, { type: 'auth' }>,
  fromId: string,
  presence: Presence,
  svc: BindingService,
  push: PushService,
  reply: (m: ServerMessage) => void
): void {
  const toId = msg.to;

  if (!svc.areBound(fromId, toId)) {
    console.log(`[ws] ${msg.type} ${fromId} -> ${toId} REJECTED not-bound`);
    reply({ type: 'error', reason: 'not bound' });
    return;
  }

  const target = presence.get(toId);
  console.log(`[ws] ${msg.type} ${fromId} -> ${toId} (peer ${target ? 'online' : 'OFFLINE'})`);

  // 被叫离线：call 触发推送，其余丢弃
  if (!target) {
    if (msg.type === 'call') {
      void push.notifyIncomingCall(toId, fromId);
      reply({ type: 'peer-offline', to: toId });
    } else {
      reply({ type: 'error', reason: 'peer offline' });
    }
    return;
  }

  // 在线：按类型转发，把 to 改写成 from=发送方
  const out = toServerMessage(msg, fromId);
  target.send(encodeServerMessage(out), (err) => {
    if (err) console.error('[signaling] relay send error:', err);
  });
}

// 客户端消息 → 转发给对端的服务器消息
function toServerMessage(
  msg: Exclude<ClientMessage, { type: 'auth' }>,
  fromId: string
): ServerMessage {
  switch (msg.type) {
    case 'call':   return { type: 'incoming-call', from: fromId };
    case 'accept': return { type: 'accepted', from: fromId };
    case 'reject': return { type: 'rejected', from: fromId };
    case 'hangup': return { type: 'hangup', from: fromId };
    case 'offer':  return { type: 'offer', from: fromId, sdp: msg.sdp };
    case 'answer': return { type: 'answer', from: fromId, sdp: msg.sdp };
    case 'ice':    return { type: 'ice', from: fromId, candidate: msg.candidate };
    default: {
      const _exhaustive: never = msg;
      throw new Error(`unhandled message type: ${(_exhaustive as any).type}`);
    }
  }
}
