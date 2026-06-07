import express from 'express';
import { createServer } from 'http';
import { WebSocketServer } from 'ws';
import { loadConfig } from './config';
import { openDb } from './db/db';
import { BindingService } from './binding/bindingService';
import { createBindingRouter } from './binding/bindingRoutes';
import { StubPushService } from './push/stubPushService';
import { attachSignaling } from './signaling/signalingServer';

function main() {
  const cfg = loadConfig();
  const db = openDb(cfg.dbPath);
  const svc = new BindingService(db);
  const push = new StubPushService(); // P4 换成 HmsPushService

  const app = express();
  app.use(express.json());
  // 开发期请求日志：看每次 register/pairing/bind 命中
  app.use((req, _res, next) => {
    console.log(`${new Date().toISOString().slice(11, 19)} ${req.method} ${req.url}`);
    next();
  });
  app.get('/health', (_req, res) => res.json({ ok: true }));
  app.use('/api', createBindingRouter(svc));

  const http = createServer(app);
  const wss = new WebSocketServer({ server: http });
  attachSignaling(wss, svc, push);

  http.listen(cfg.port, () => {
    console.log(`nuanban server on :${cfg.port}`);
  });
}

main();
