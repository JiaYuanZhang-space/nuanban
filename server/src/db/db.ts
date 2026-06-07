import Database from 'better-sqlite3';
import { readFileSync } from 'fs';
import { join } from 'path';

// 打开数据库并建表。path=':memory:' 用于测试。
export function openDb(path: string): Database.Database {
  const db = new Database(path);
  db.pragma('journal_mode = WAL');
  db.pragma('foreign_keys = ON');
  const schema = readFileSync(join(__dirname, 'schema.sql'), 'utf8');
  db.exec(schema);
  return db;
}

export type Db = Database.Database;
