import { createServer, Server } from 'http';
import { AddressInfo } from 'net';
import { WebSocket, WebSocketServer } from 'ws';
import { openDb, Db } from '../../src/db/db';
import { BindingService } from '../../src/binding/bindingService';
import { StubPushService } from '../../src/push/stubPushService';
import { attachSignaling } from '../../src/signaling/signalingServer';
import { ServerMessage } from '../../src/signaling/messages';

// 测试辅助：连一个客户端并完成 auth
function connect(port: number): Promise<WebSocket> {
  return new Promise((resolve) => {
    const ws = new WebSocket(`ws://127.0.0.1:${port}`);
    ws.on('open', () => resolve(ws));
  });
}
function nextMsg(ws: WebSocket): Promise<ServerMessage> {
  return new Promise((resolve) =>
    ws.once('message', (d) => resolve(JSON.parse(d.toString()) as ServerMessage))
  );
}
function send(ws: WebSocket, obj: any) {
  ws.send(JSON.stringify(obj));
}

describe('signaling server', () => {
  let http: Server;
  let wss: WebSocketServer;
  let db: Db;
  let svc: BindingService;
  let push: StubPushService;
  let port: number;
  // 预置一对已绑定设备
  let elder: { deviceId: string; token: string };
  let helper: { deviceId: string; token: string };

  beforeEach(async () => {
    db = openDb(':memory:');
    svc = new BindingService(db);
    push = new StubPushService();
    elder = svc.registerDevice('elder', '奶奶');
    helper = svc.registerDevice('helper', '儿子');
    svc.createBinding(helper.deviceId, svc.startPairing(elder.deviceId));

    http = createServer();
    wss = new WebSocketServer({ server: http });
    attachSignaling(wss, svc, push);
    await new Promise<void>((r) => http.listen(0, r));
    port = (http.address() as AddressInfo).port;
  });

  afterEach(async () => {
    wss.close();
    await new Promise<void>((r) => http.close(() => r()));
    db.close();
  });

  it('authenticates with valid token', async () => {
    const ws = await connect(port);
    send(ws, { type: 'auth', deviceId: elder.deviceId, token: elder.token });
    expect(await nextMsg(ws)).toEqual({ type: 'auth-ok' });
    ws.close();
  });

  it('rejects bad token', async () => {
    const ws = await connect(port);
    send(ws, { type: 'auth', deviceId: elder.deviceId, token: 'wrong' });
    expect(await nextMsg(ws)).toEqual({ type: 'auth-fail', reason: 'bad token' });
    ws.close();
  });

  it('relays a call to an online bound peer', async () => {
    const e = await connect(port);
    send(e, { type: 'auth', deviceId: elder.deviceId, token: elder.token });
    await nextMsg(e); // auth-ok

    const h = await connect(port);
    send(h, { type: 'auth', deviceId: helper.deviceId, token: helper.token });
    await nextMsg(h); // auth-ok

    send(h, { type: 'call', to: elder.deviceId });
    expect(await nextMsg(e)).toEqual({ type: 'incoming-call', from: helper.deviceId });
    e.close(); h.close();
  });

  it('triggers push when callee offline', async () => {
    const h = await connect(port);
    send(h, { type: 'auth', deviceId: helper.deviceId, token: helper.token });
    await nextMsg(h);

    send(h, { type: 'call', to: elder.deviceId }); // elder 未连接
    expect(await nextMsg(h)).toEqual({ type: 'peer-offline', to: elder.deviceId });
    expect(push.calls).toEqual([{ callee: elder.deviceId, caller: helper.deviceId }]);
    h.close();
  });

  it('relays offer/answer/ice with from rewritten', async () => {
    const e = await connect(port);
    send(e, { type: 'auth', deviceId: elder.deviceId, token: elder.token });
    await nextMsg(e);
    const h = await connect(port);
    send(h, { type: 'auth', deviceId: helper.deviceId, token: helper.token });
    await nextMsg(h);

    send(h, { type: 'offer', to: elder.deviceId, sdp: 'SDP1' });
    expect(await nextMsg(e)).toEqual({ type: 'offer', from: helper.deviceId, sdp: 'SDP1' });

    send(e, { type: 'answer', to: helper.deviceId, sdp: 'SDP2' });
    expect(await nextMsg(h)).toEqual({ type: 'answer', from: elder.deviceId, sdp: 'SDP2' });

    const cand = { candidate: 'c', sdpMid: '0' };
    send(h, { type: 'ice', to: elder.deviceId, candidate: cand });
    expect(await nextMsg(e)).toEqual({ type: 'ice', from: helper.deviceId, candidate: cand });
    e.close(); h.close();
  });

  it('refuses to relay to a non-bound peer', async () => {
    const stranger = svc.registerDevice('helper', '陌生人');
    const s = await connect(port);
    send(s, { type: 'auth', deviceId: stranger.deviceId, token: stranger.token });
    await nextMsg(s);

    send(s, { type: 'call', to: elder.deviceId }); // 未绑定
    expect(await nextMsg(s)).toEqual({ type: 'error', reason: 'not bound' });
    s.close();
  });

  it('rejects signaling before auth', async () => {
    const ws = await connect(port);
    send(ws, { type: 'call', to: elder.deviceId });
    expect(await nextMsg(ws)).toEqual({ type: 'error', reason: 'not authenticated' });
    ws.close();
  });
});
