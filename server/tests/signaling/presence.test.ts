import { Presence } from '../../src/signaling/presence';

// 用假 socket（只要是个对象引用即可）
const fakeSock = () => ({} as any);

describe('Presence', () => {
  it('adds and finds a socket by deviceId', () => {
    const p = new Presence();
    const s = fakeSock();
    p.add('d1', s);
    expect(p.get('d1')).toBe(s);
    expect(p.isOnline('d1')).toBe(true);
  });

  it('reports offline for unknown device', () => {
    const p = new Presence();
    expect(p.get('d1')).toBeUndefined();
    expect(p.isOnline('d1')).toBe(false);
  });

  it('replaces socket when device reconnects', () => {
    const p = new Presence();
    const s1 = fakeSock(), s2 = fakeSock();
    p.add('d1', s1);
    p.add('d1', s2);
    expect(p.get('d1')).toBe(s2);
  });

  it('removes by deviceId', () => {
    const p = new Presence();
    const s = fakeSock();
    p.add('d1', s);
    p.remove('d1');
    expect(p.isOnline('d1')).toBe(false);
  });

  it('removeSocket only removes if socket matches (avoids races)', () => {
    const p = new Presence();
    const s1 = fakeSock(), s2 = fakeSock();
    p.add('d1', s1);
    p.add('d1', s2);          // s1 已被顶替
    p.removeSocket('d1', s1); // s1 的旧关闭事件不该误删 s2
    expect(p.get('d1')).toBe(s2);
  });
});
