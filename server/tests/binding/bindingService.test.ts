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

  it('upserts a device and returns id + token', () => {
    const dev = svc.upsertDevice('fp-1', '奶奶');
    expect(dev.deviceId).toBe('fp-1');
    expect(dev.token).toBeTruthy();
    expect(svc.authDevice(dev.token)).toBe('fp-1');
  });

  it('upsert is idempotent: same id keeps token, updates name', () => {
    const first = svc.upsertDevice('fp-1', '奶奶');
    const second = svc.upsertDevice('fp-1', '外婆');
    expect(second.deviceId).toBe('fp-1');
    expect(second.token).toBe(first.token);
    const row = db.prepare('SELECT name FROM devices WHERE device_id = ?').get('fp-1') as { name: string };
    expect(row.name).toBe('外婆');
  });

  it('authDevice returns null for bad token', () => {
    expect(svc.authDevice('nope')).toBeNull();
  });

  it('binds a helper to an elder by permanent code', () => {
    const elder = svc.upsertDevice('fp-elder', '奶奶');
    const helper = svc.upsertDevice('fp-helper', '儿子');
    const elderId = svc.bindByCode(helper.deviceId, elder.deviceId);
    expect(elderId).toBe('fp-elder');
    expect(svc.areBound('fp-elder', 'fp-helper')).toBe(true);
    expect(svc.areBound('fp-helper', 'fp-elder')).toBe(true);
  });

  it('rejects binding to an unknown code', () => {
    const helper = svc.upsertDevice('fp-helper', '儿子');
    expect(() => svc.bindByCode(helper.deviceId, 'fp-nobody')).toThrow('invalid code');
  });

  it('rejects binding to self', () => {
    const me = svc.upsertDevice('fp-me', '我');
    expect(() => svc.bindByCode('fp-me', 'fp-me')).toThrow('cannot bind to self');
  });

  it('binding is idempotent (same pair twice ok)', () => {
    svc.upsertDevice('fp-elder', '奶奶');
    svc.upsertDevice('fp-helper', '儿子');
    svc.bindByCode('fp-helper', 'fp-elder');
    svc.bindByCode('fp-helper', 'fp-elder');
    expect(svc.listPeers('fp-helper').length).toBe(1);
  });

  it('listPeers derives role from binding direction', () => {
    svc.upsertDevice('fp-elder', '奶奶');
    svc.upsertDevice('fp-helper', '儿子');
    svc.bindByCode('fp-helper', 'fp-elder');

    // helper 视角：对端是 elder
    expect(svc.listPeers('fp-helper')).toEqual([
      { deviceId: 'fp-elder', name: '奶奶', role: 'elder' },
    ]);
    // elder 视角：对端是 helper
    expect(svc.listPeers('fp-elder')).toEqual([
      { deviceId: 'fp-helper', name: '儿子', role: 'helper' },
    ]);
  });

  it('deleteBinding removes the binding (both directions)', () => {
    svc.upsertDevice('fp-elder', '奶奶');
    svc.upsertDevice('fp-helper', '儿子');
    svc.bindByCode('fp-helper', 'fp-elder');

    expect(svc.deleteBinding('fp-helper', 'fp-elder')).toBe(true);
    expect(svc.areBound('fp-elder', 'fp-helper')).toBe(false);
    expect(svc.listPeers('fp-helper')).toEqual([]);
  });

  it('deleteBinding returns false when no binding exists', () => {
    svc.upsertDevice('fp-helper', '儿子');
    expect(svc.deleteBinding('fp-helper', 'nope')).toBe(false);
  });
});
