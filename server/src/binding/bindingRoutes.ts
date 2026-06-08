import { Router, Request, Response, NextFunction } from 'express';
import { BindingService } from './bindingService';

// 从 Authorization: Bearer <token> 解析设备身份
function auth(svc: BindingService) {
  return (req: Request, res: Response, next: NextFunction) => {
    const header = req.header('authorization') ?? '';
    const token = header.startsWith('Bearer ') ? header.slice(7) : '';
    const deviceId = token ? svc.authDevice(token) : null;
    if (!deviceId) {
      res.status(401).json({ error: 'unauthorized' });
      return;
    }
    (req as any).deviceId = deviceId;
    next();
  };
}

export function createBindingRouter(svc: BindingService): Router {
  const r = Router();
  const requireAuth = auth(svc);

  // 设备指纹注册（幂等 upsert）。deviceId 由客户端传入。
  r.post('/devices/register', (req, res) => {
    const { deviceId, name } = req.body ?? {};
    if (typeof deviceId !== 'string' || !deviceId.trim()) {
      return res.status(400).json({ error: 'deviceId required' });
    }
    if (typeof name !== 'string' || !name.trim()) {
      return res.status(400).json({ error: 'name required' });
    }
    const dev = svc.upsertDevice(deviceId.trim(), name.trim());
    res.json(dev);
  });

  // 帮手按老人永久编号绑定
  r.post('/bindings', requireAuth, (req, res) => {
    const helperId = (req as any).deviceId as string;
    const { elderCode } = req.body ?? {};
    if (typeof elderCode !== 'string' || !elderCode.trim()) {
      return res.status(400).json({ error: 'elderCode required' });
    }
    try {
      const elderId = svc.bindByCode(helperId, elderCode.trim());
      res.json({ elderId });
    } catch (e) {
      res.status(400).json({ error: (e as Error).message });
    }
  });

  r.get('/peers', requireAuth, (req, res) => {
    const deviceId = (req as any).deviceId as string;
    res.json({ peers: svc.listPeers(deviceId) });
  });

  // 解除与某对端的绑定
  r.delete('/bindings/:peerId', requireAuth, (req, res) => {
    const deviceId = (req as any).deviceId as string;
    const removed = svc.deleteBinding(deviceId, req.params.peerId);
    res.json({ removed });
  });

  return r;
}
