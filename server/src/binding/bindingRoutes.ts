import { Router, Request, Response, NextFunction } from 'express';
import { BindingService, Role } from './bindingService';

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

  r.post('/devices/register', (req, res) => {
    const { role, name } = req.body ?? {};
    if (role !== 'elder' && role !== 'helper') {
      return res.status(400).json({ error: 'role must be elder or helper' });
    }
    if (typeof name !== 'string' || !name.trim()) {
      return res.status(400).json({ error: 'name required' });
    }
    const dev = svc.registerDevice(role as Role, name.trim());
    res.json(dev);
  });

  r.post('/pairing/start', requireAuth, (req, res) => {
    const elderId = (req as any).deviceId as string;
    const code = svc.startPairing(elderId);
    res.json({ code });
  });

  r.post('/bindings', requireAuth, (req, res) => {
    const helperId = (req as any).deviceId as string;
    const { code } = req.body ?? {};
    if (typeof code !== 'string') {
      return res.status(400).json({ error: 'code required' });
    }
    try {
      const elderId = svc.createBinding(helperId, code);
      res.json({ elderId });
    } catch {
      res.status(400).json({ error: 'invalid pairing code' });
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
