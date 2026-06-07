import { openDb, Db } from '../../src/db/db';
import { BindingService } from '../../src/binding/bindingService';

describe('BindingService', () => {
  let db: Db;
  let svc: BindingService;

  beforeEach(() => {
    db = openDb(':memory:');
    svc = new BindingService(db);
  });
  afterEach(() => db.close());

  it('registers a device and returns id + token', () => {
    const dev = svc.registerDevice('elder', '奶奶');
    expect(dev.deviceId).toBeTruthy();
    expect(dev.token).toBeTruthy();
    expect(svc.authDevice(dev.token)).toBe(dev.deviceId);
  });

  it('authDevice returns null for bad token', () => {
    expect(svc.authDevice('nope')).toBeNull();
  });

  it('creates a binding via pairing code', () => {
    const elder = svc.registerDevice('elder', '奶奶');
    const helper = svc.registerDevice('helper', '儿子');
    const code = svc.startPairing(elder.deviceId);
    const elderId = svc.createBinding(helper.deviceId, code);
    expect(elderId).toBe(elder.deviceId);
    expect(svc.areBound(elder.deviceId, helper.deviceId)).toBe(true);
    expect(svc.areBound(helper.deviceId, elder.deviceId)).toBe(true);
  });

  it('rejects an unknown pairing code', () => {
    const helper = svc.registerDevice('helper', '儿子');
    expect(() => svc.createBinding(helper.deviceId, 'BADCODE')).toThrow('invalid pairing code');
  });

  it('rejects an expired pairing code', () => {
    const elder = svc.registerDevice('elder', '奶奶');
    const helper = svc.registerDevice('helper', '儿子');
    const code = svc.startPairing(elder.deviceId, Date.now() - 1); // 已过期
    expect(() => svc.createBinding(helper.deviceId, code)).toThrow('invalid pairing code');
  });

  it('lists bound peers for a device', () => {
    const elder = svc.registerDevice('elder', '奶奶');
    const helper = svc.registerDevice('helper', '儿子');
    const code = svc.startPairing(elder.deviceId);
    svc.createBinding(helper.deviceId, code);
    const peers = svc.listPeers(helper.deviceId);
    expect(peers).toEqual([{ deviceId: elder.deviceId, name: '奶奶', role: 'elder' }]);
  });

  it('binding is idempotent (same pair twice ok)', () => {
    const elder = svc.registerDevice('elder', '奶奶');
    const helper = svc.registerDevice('helper', '儿子');
    svc.createBinding(helper.deviceId, svc.startPairing(elder.deviceId));
    svc.createBinding(helper.deviceId, svc.startPairing(elder.deviceId));
    expect(svc.listPeers(helper.deviceId).length).toBe(1);
  });

  it('deleteBinding removes the binding (both directions)', () => {
    const elder = svc.registerDevice('elder', '奶奶');
    const helper = svc.registerDevice('helper', '儿子');
    svc.createBinding(helper.deviceId, svc.startPairing(elder.deviceId));

    expect(svc.deleteBinding(helper.deviceId, elder.deviceId)).toBe(true);
    expect(svc.areBound(elder.deviceId, helper.deviceId)).toBe(false);
    expect(svc.listPeers(helper.deviceId)).toEqual([]);
  });

  it('deleteBinding returns false when no binding exists', () => {
    const helper = svc.registerDevice('helper', '儿子');
    expect(svc.deleteBinding(helper.deviceId, 'nope')).toBe(false);
  });
});
