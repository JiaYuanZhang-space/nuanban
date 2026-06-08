import { nanoid } from 'nanoid';
import { Db } from '../db/db';

export type Role = 'elder' | 'helper';
export interface RegisteredDevice { deviceId: string; token: string; }
export interface Peer { deviceId: string; name: string; role: Role; }

export class BindingService {
  constructor(private db: Db) {}

  // 幂等：deviceId(=设备指纹) 已存在则更新 name、复用 token；否则插入并签发 token。
  upsertDevice(deviceId: string, name: string): RegisteredDevice {
    const row = this.db
      .prepare('SELECT token FROM devices WHERE device_id = ?')
      .get(deviceId) as { token: string } | undefined;
    if (row) {
      this.db.prepare('UPDATE devices SET name = ? WHERE device_id = ?').run(name, deviceId);
      return { deviceId, token: row.token };
    }
    const token = nanoid(32);
    this.db
      .prepare('INSERT INTO devices (device_id, token, name, created_at) VALUES (?,?,?,?)')
      .run(deviceId, token, name, Date.now());
    return { deviceId, token };
  }

  // token → deviceId，失败返回 null
  authDevice(token: string): string | null {
    const row = this.db
      .prepare('SELECT device_id FROM devices WHERE token = ?')
      .get(token) as { device_id: string } | undefined;
    return row ? row.device_id : null;
  }

  // 帮手按老人永久编号绑定。无效编号 / 自绑抛错。返回 elderCode。
  bindByCode(helperId: string, elderCode: string): string {
    if (elderCode === helperId) throw new Error('cannot bind to self');
    const exists = this.db.prepare('SELECT 1 FROM devices WHERE device_id = ?').get(elderCode);
    if (!exists) throw new Error('invalid code');
    this.db
      .prepare('INSERT OR IGNORE INTO bindings (elder_id, helper_id, created_at) VALUES (?,?,?)')
      .run(elderCode, helperId, Date.now());
    return elderCode;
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

  // 列出绑定的对端；对端角色由绑定方向推断（我在 elder 侧→对端是 helper，反之亦然）
  listPeers(deviceId: string): Peer[] {
    const rows = this.db
      .prepare(
        `SELECT
           CASE WHEN b.elder_id = ? THEN b.helper_id ELSE b.elder_id END AS deviceId,
           d.name AS name,
           CASE WHEN b.elder_id = ? THEN 'helper' ELSE 'elder' END AS role
         FROM bindings b
         JOIN devices d ON d.device_id = CASE
           WHEN b.elder_id = ? THEN b.helper_id ELSE b.elder_id END
         WHERE b.elder_id = ? OR b.helper_id = ?`
      )
      .all(deviceId, deviceId, deviceId, deviceId, deviceId) as Peer[];
    return rows;
  }
}
