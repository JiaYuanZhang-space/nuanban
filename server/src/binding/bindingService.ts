import { customAlphabet, nanoid } from 'nanoid';
import { Db } from '../db/db';

const pairingCode = customAlphabet('ABCDEFGHJKLMNPQRSTUVWXYZ23456789', 6);
const PAIRING_TTL_MS = 5 * 60 * 1000;

export type Role = 'elder' | 'helper';
export interface RegisteredDevice { deviceId: string; token: string; }
export interface Peer { deviceId: string; name: string; role: Role; }

export class BindingService {
  // 配对码 → { elderId, expiresAt }，内存存储（重启即失效，可接受）
  private pairings = new Map<string, { elderId: string; expiresAt: number }>();

  constructor(private db: Db) {}

  registerDevice(role: Role, name: string): RegisteredDevice {
    const deviceId = nanoid();
    const token = nanoid(32);
    this.db
      .prepare('INSERT INTO devices (device_id, token, role, name, created_at) VALUES (?,?,?,?,?)')
      .run(deviceId, token, role, name, Date.now());
    return { deviceId, token };
  }

  // token → deviceId，失败返回 null
  authDevice(token: string): string | null {
    const row = this.db
      .prepare('SELECT device_id FROM devices WHERE token = ?')
      .get(token) as { device_id: string } | undefined;
    return row ? row.device_id : null;
  }

  // 老人端开始配对，返回配对码（写进二维码）。expiresAt 可注入用于测试。
  startPairing(elderId: string, expiresAt = Date.now() + PAIRING_TTL_MS): string {
    const code = pairingCode();
    this.pairings.set(code, { elderId, expiresAt });
    return code;
  }

  // 儿女端用配对码绑定，返回 elderId。无效/过期抛错。
  createBinding(helperId: string, code: string): string {
    const entry = this.pairings.get(code);
    if (!entry || entry.expiresAt < Date.now()) {
      this.pairings.delete(code);
      throw new Error('invalid pairing code');
    }
    this.pairings.delete(code);
    this.db
      .prepare(
        'INSERT OR IGNORE INTO bindings (elder_id, helper_id, created_at) VALUES (?,?,?)'
      )
      .run(entry.elderId, helperId, Date.now());
    return entry.elderId;
  }

  // 双向判断是否已绑定
  areBound(a: string, b: string): boolean {
    const row = this.db
      .prepare(
        `SELECT 1 FROM bindings
         WHERE (elder_id = ? AND helper_id = ?) OR (elder_id = ? AND helper_id = ?)
         LIMIT 1`
      )
      .get(a, b, b, a);
    return !!row;
  }

  // 解除 a 与 b 之间的绑定（双向）。返回是否删除了记录。
  deleteBinding(a: string, b: string): boolean {
    const info = this.db
      .prepare(
        `DELETE FROM bindings
         WHERE (elder_id = ? AND helper_id = ?) OR (elder_id = ? AND helper_id = ?)`
      )
      .run(a, b, b, a);
    return info.changes > 0;
  }

  // 列出某设备绑定的对端
  listPeers(deviceId: string): Peer[] {
    const rows = this.db
      .prepare(
        `SELECT d.device_id AS deviceId, d.name AS name, d.role AS role
         FROM bindings b
         JOIN devices d ON d.device_id = CASE
           WHEN b.elder_id = ? THEN b.helper_id ELSE b.elder_id END
         WHERE b.elder_id = ? OR b.helper_id = ?`
      )
      .all(deviceId, deviceId, deviceId) as Peer[];
    return rows;
  }
}
