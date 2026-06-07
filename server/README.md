# 暖伴后端

设备注册 + 配对绑定 + WebRTC 信令中转 + 离线推送（P1 桩）。

## 跑起来

```
npm install
npm test          # 全部测试
npm run dev       # 开发模式，默认 :8080
```

环境变量：`PORT`（默认 8080）、`DB_PATH`（默认 nuanban.db）。

## 生产

```
npm run build
PORT=8080 DB_PATH=/data/nuanban.db node dist/src/index.js
```

## HTTP API

- `POST /api/devices/register` `{role:'elder'|'helper', name}` → `{deviceId, token}`
- `POST /api/pairing/start`（Bearer 老人 token）→ `{code}`（6 位，5 分钟有效，写进二维码）
- `POST /api/bindings`（Bearer 儿女 token）`{code}` → `{elderId}`
- `GET  /api/peers`（Bearer token）→ `{peers:[{deviceId,name,role}]}`
- `GET  /health` → `{ok:true}`

## WebSocket 信令

连 `ws://<host>:<port>`，先发 `{type:'auth',deviceId,token}` 拿 `auth-ok`，之后 call/accept/offer/answer/ice 见设计文档协议。

## coturn（TURN 服务器）

部署在公网服务器（仅 Linux）：

1. 改 `coturn/turnserver.conf`：`external-ip` 填公网 IP，`user` 改强密码。
2. `docker compose up -d`
3. 安全组放行 3478（udp/tcp）、5349、49152-65535/udp。

### 连通性自检

浏览器开 https://webrtc.github.io/samples/src/content/peerconnection/trickle-ice/ ，填：

- STUN: `stun:<公网IP>:3478`
- TURN: `turn:<公网IP>:3478`，username `nuanban`，credential 你设的密码

点 Gather candidates，能看到 `relay` 类型候选 = TURN 通。
