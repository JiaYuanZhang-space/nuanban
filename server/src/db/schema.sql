CREATE TABLE IF NOT EXISTS devices (
  device_id  TEXT PRIMARY KEY,
  token      TEXT NOT NULL,
  role       TEXT NOT NULL CHECK (role IN ('elder', 'helper')),
  name       TEXT NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS bindings (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  elder_id   TEXT NOT NULL REFERENCES devices(device_id),
  helper_id  TEXT NOT NULL REFERENCES devices(device_id),
  created_at INTEGER NOT NULL,
  UNIQUE (elder_id, helper_id)
);
