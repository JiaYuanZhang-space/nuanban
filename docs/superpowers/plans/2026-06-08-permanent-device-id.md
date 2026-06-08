# Permanent Device ID + Role Decoupling + Bind-by-Code Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** One phone keeps one permanent device id forever (survives reinstall and role switch); bindings persist; elder shows its permanent code as text + QR; helper binds by scanning the QR or typing the code.

**Architecture:** Identity = device fingerprint (`Settings.Secure.ANDROID_ID`), registered once at app bootstrap via idempotent upsert. Role becomes a local "current mode" that only picks which home screen shows — switching it no longer clears identity or signaling. Server drops `role` from device identity and derives peer role from binding direction. A new `POST /api/bindings {elderCode}` binds directly by permanent code (no pairing code, no confirmation). The ephemeral pairing-code mechanism is removed.

**Tech Stack:** Android (Kotlin, Jetpack Compose, DataStore, JUnit + kotlinx-coroutines-test, MockWebServer); Node/Express + better-sqlite3 + Jest/supertest.

**Migration note (do once before testing the running server):** the new schema is incompatible with old nanoid rows. On the server, stop the server container, delete the SQLite file (`data/nuanban.db`), restart. Covered in Task 14.

**Conventions in this repo:**
- Run server tests from `server/`: `npm test`.
- Run a single Jest file: `npx jest tests/binding/bindingService.test.ts`.
- Run Android unit tests: `./gradlew :app:testDebugUnitTest` (PowerShell: `./gradlew.bat :app:testDebugUnitTest`).
- Run a single Android test class: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.pairing.ElderCodeTest"`.

---

## File Structure

**Server (`server/`)**
- Modify `src/db/schema.sql` — drop `role` column from `devices`.
- Modify `src/binding/bindingService.ts` — `registerDevice`→`upsertDevice`; remove pairing code; add `bindByCode`; derive peer role in `listPeers`.
- Modify `src/binding/bindingRoutes.ts` — register takes `{deviceId,name}`; remove `/pairing/start`; `/bindings` takes `{elderCode}`.
- Modify `tests/binding/bindingService.test.ts` and `tests/binding/bindingRoutes.test.ts`.

**Android data layer (`app/src/main/java/com/nuanban/app/data/`)**
- Modify `Dtos.kt` — register/bind DTOs.
- Modify `ApiPorts.kt` — drop `ElderApi`/register-from-ports; slim `HelperApi`.
- Modify `ApiClient.kt` — `register(deviceId,name)`, `bindByCode`, drop `startPairing`/old `createBinding`.
- Modify `Credentials.kt` — drop `role`; add `loadMode`/`saveMode` to `CredentialStore`.
- Modify `DataStoreCredentialStore.kt` — match new `Credentials` + mode keys.
- Create `DeviceIdentity.kt` — SSAID fingerprint with UUID fallback.

**Android identity/bootstrap & UI**
- Modify `AppContainer.kt` — `ensureRegistered(deviceId,name)`; remove `resetForRoleSwitch`.
- Modify `ui/AppNav.kt` — bootstrap registration + mode persistence; switch no longer clears identity.
- Create `pairing/ElderCode.kt`; delete `pairing/PairingPayload.kt`.
- Modify `ui/elder/ElderViewModel.kt` — `load()` reads store, QR = permanent code.
- Modify `ui/helper/HelperViewModel.kt` — `load()` + `bind(raw)`.
- Modify `ui/elder/ElderHomeScreen.kt` — show big code text + QR always.
- Modify `ui/helper/HelperHomeScreen.kt` — scan + "input code" dialog.

**Android tests (`app/src/test/.../`)**
- Modify `data/ApiClientTest.kt`, `data/FakeCredentialStore.kt`, `ui/FakeApi.kt`, `ui/elder/ElderViewModelTest.kt`, `ui/helper/HelperViewModelTest.kt`.
- Replace `pairing/PairingPayloadTest.kt` with `pairing/ElderCodeTest.kt`.

---

## Task 1: Server schema — drop role from devices

**Files:**
- Modify: `server/src/db/schema.sql`

- [ ] **Step 1: Edit schema**

Replace the `devices` table definition. New full file content:

```sql
CREATE TABLE IF NOT EXISTS devices (
  device_id  TEXT PRIMARY KEY,
  token      TEXT NOT NULL,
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
```

- [ ] **Step 2: Commit**

```bash
git add server/src/db/schema.sql
git commit -m "feat(server): drop role column from devices schema"
```

---

## Task 2: Server BindingService — upsert, bind-by-code, derived role

**Files:**
- Modify: `server/src/binding/bindingService.ts`
- Test: `server/tests/binding/bindingService.test.ts`

- [ ] **Step 1: Rewrite the service test**

Replace full content of `server/tests/binding/bindingService.test.ts`:

```ts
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
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && npx jest tests/binding/bindingService.test.ts`
Expected: FAIL — `svc.upsertDevice is not a function` / `svc.bindByCode is not a function`.

- [ ] **Step 3: Rewrite the service**

Replace full content of `server/src/binding/bindingService.ts`:

```ts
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
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd server && npx jest tests/binding/bindingService.test.ts`
Expected: PASS (all tests green).

- [ ] **Step 5: Commit**

```bash
git add server/src/binding/bindingService.ts server/tests/binding/bindingService.test.ts
git commit -m "feat(server): upsert device + bind-by-code + direction-derived peer role"
```

---

## Task 3: Server routes — new register/bind payloads, drop pairing

**Files:**
- Modify: `server/src/binding/bindingRoutes.ts`
- Test: `server/tests/binding/bindingRoutes.test.ts`

- [ ] **Step 1: Rewrite the routes test**

Replace full content of `server/tests/binding/bindingRoutes.test.ts`:

```ts
import express from 'express';
import request from 'supertest';
import { openDb, Db } from '../../src/db/db';
import { BindingService } from '../../src/binding/bindingService';
import { createBindingRouter } from '../../src/binding/bindingRoutes';

function makeApp(svc: BindingService) {
  const app = express();
  app.use(express.json());
  app.use('/api', createBindingRouter(svc));
  return app;
}

async function register(app: express.Express, deviceId: string, name: string) {
  return (await request(app).post('/api/devices/register').send({ deviceId, name })).body;
}

describe('binding routes', () => {
  let db: Db;
  let svc: BindingService;
  let app: express.Express;

  beforeEach(() => {
    db = openDb(':memory:');
    svc = new BindingService(db);
    app = makeApp(svc);
  });
  afterEach(() => db.close());

  it('POST /api/devices/register returns id + token', async () => {
    const res = await request(app)
      .post('/api/devices/register')
      .send({ deviceId: 'fp-1', name: '奶奶' });
    expect(res.status).toBe(200);
    expect(res.body.deviceId).toBe('fp-1');
    expect(res.body.token).toBeTruthy();
  });

  it('register is idempotent over HTTP (same id, same token)', async () => {
    const a = await register(app, 'fp-1', '奶奶');
    const b = await register(app, 'fp-1', '外婆');
    expect(b.deviceId).toBe('fp-1');
    expect(b.token).toBe(a.token);
  });

  it('rejects register with missing deviceId', async () => {
    const res = await request(app).post('/api/devices/register').send({ name: 'x' });
    expect(res.status).toBe(400);
  });

  it('rejects register with missing name', async () => {
    const res = await request(app).post('/api/devices/register').send({ deviceId: 'fp-1' });
    expect(res.status).toBe(400);
  });

  it('full bind-by-code flow over HTTP', async () => {
    const elder = await register(app, 'fp-elder', '奶奶');
    const helper = await register(app, 'fp-helper', '儿子');

    const bind = await request(app)
      .post('/api/bindings')
      .set('Authorization', `Bearer ${helper.token}`)
      .send({ elderCode: elder.deviceId });
    expect(bind.status).toBe(200);
    expect(bind.body.elderId).toBe('fp-elder');

    const peers = await request(app)
      .get('/api/peers')
      .set('Authorization', `Bearer ${helper.token}`);
    expect(peers.status).toBe(200);
    expect(peers.body.peers).toEqual([
      { deviceId: 'fp-elder', name: '奶奶', role: 'elder' },
    ]);
  });

  it('rejects unauthenticated binding', async () => {
    const res = await request(app).post('/api/bindings').send({ elderCode: 'fp-elder' });
    expect(res.status).toBe(401);
  });

  it('rejects binding with unknown code', async () => {
    const helper = await register(app, 'fp-helper', '儿子');
    const res = await request(app)
      .post('/api/bindings')
      .set('Authorization', `Bearer ${helper.token}`)
      .send({ elderCode: 'fp-nobody' });
    expect(res.status).toBe(400);
  });

  it('DELETE /api/bindings/:peerId removes a binding', async () => {
    const elder = await register(app, 'fp-elder', '奶奶');
    const helper = await register(app, 'fp-helper', '儿子');
    await request(app).post('/api/bindings')
      .set('Authorization', `Bearer ${helper.token}`).send({ elderCode: elder.deviceId });

    const del = await request(app)
      .delete(`/api/bindings/${elder.deviceId}`)
      .set('Authorization', `Bearer ${helper.token}`);
    expect(del.status).toBe(200);
    expect(del.body.removed).toBe(true);

    const peers = await request(app).get('/api/peers')
      .set('Authorization', `Bearer ${helper.token}`);
    expect(peers.body.peers).toEqual([]);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && npx jest tests/binding/bindingRoutes.test.ts`
Expected: FAIL — register validation rejects `{deviceId,name}` (old code requires `role`), and `/bindings` reads `code` not `elderCode`.

- [ ] **Step 3: Rewrite the routes**

Replace full content of `server/src/binding/bindingRoutes.ts`:

```ts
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
    } catch {
      res.status(400).json({ error: 'invalid code' });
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
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd server && npx jest tests/binding/bindingRoutes.test.ts`
Expected: PASS.

- [ ] **Step 5: Run full server suite + typecheck**

Run: `cd server && npm test && npx tsc --noEmit`
Expected: all green, no type errors. (`startPairing`/`createBinding`/`registerDevice` are fully gone; no remaining references — `src/index.ts` does not call them.)

- [ ] **Step 6: Commit**

```bash
git add server/src/binding/bindingRoutes.ts server/tests/binding/bindingRoutes.test.ts
git commit -m "feat(server): register by deviceId fingerprint + POST /bindings {elderCode}, drop pairing"
```

---

## Task 4: Client DTOs

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/data/Dtos.kt`

- [ ] **Step 1: Rewrite DTOs**

Replace full content of `Dtos.kt`:

```kotlin
package com.nuanban.app.data

import kotlinx.serialization.Serializable

@Serializable data class RegisterRequest(val deviceId: String, val name: String)
@Serializable data class RegisterResponse(val deviceId: String, val token: String)
@Serializable data class BindRequest(val elderCode: String)
@Serializable data class BindResponse(val elderId: String)
@Serializable data class Peer(val deviceId: String, val name: String, val role: String)
@Serializable data class PeersResponse(val peers: List<Peer>)
```

(Removed `PairingStartResponse`; `BindRequest` now carries `elderCode`.)

- [ ] **Step 2: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/Dtos.kt
git commit -m "feat(app): register/bind DTOs for permanent id"
```

---

## Task 5: Client API ports (narrow interfaces)

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/data/ApiPorts.kt`

- [ ] **Step 1: Rewrite ports**

Replace full content of `ApiPorts.kt`:

```kotlin
package com.nuanban.app.data

// 帮手端 ViewModel 依赖的窄接口，便于测试替身
interface HelperApi {
    suspend fun bindByCode(token: String, elderCode: String): String
    suspend fun listPeers(token: String): List<Peer>
    suspend fun deletePeer(token: String, peerId: String)
}
```

(`ElderApi` is removed — elder VM no longer calls the network. Registration moves to bootstrap and uses `ApiClient.register` directly.)

- [ ] **Step 2: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/ApiPorts.kt
git commit -m "refactor(app): slim HelperApi, drop ElderApi"
```

---

## Task 6: Client ApiClient

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/data/ApiClient.kt`
- Test: `app/src/test/java/com/nuanban/app/data/ApiClientTest.kt`

- [ ] **Step 1: Rewrite ApiClientTest**

Replace full content of `ApiClientTest.kt`:

```kotlin
package com.nuanban.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var api: ApiClient

    @Before fun setup() {
        server = MockWebServer()
        server.start()
        api = ApiClient(server.url("/").toString().trimEnd('/'))
    }
    @After fun teardown() { server.shutdown() }

    @Test fun register_posts_deviceId_and_name() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"deviceId":"fp-1","token":"t1"}"""))
        val res = api.register("fp-1", "奶奶")
        assertEquals(RegisterResponse("fp-1", "t1"), res)

        val req: RecordedRequest = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/devices/register", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"deviceId\":\"fp-1\""))
        assertTrue(body.contains("\"name\":\"奶奶\""))
    }

    @Test fun bind_by_code_posts_elderCode_with_bearer() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"elderId":"fp-elder"}"""))
        val elderId = api.bindByCode("t-helper", "fp-elder")
        assertEquals("fp-elder", elderId)
        val req = server.takeRequest()
        assertEquals("/api/bindings", req.path)
        assertEquals("Bearer t-helper", req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"elderCode\":\"fp-elder\""))
    }

    @Test fun list_peers_parses_array() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"peers":[{"deviceId":"d1","name":"奶奶","role":"elder"}]}"""))
        val peers = api.listPeers("t-helper")
        assertEquals(listOf(Peer("d1", "奶奶", "elder")), peers)
    }

    @Test fun non_2xx_throws_ApiException() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"bad"}"""))
        var threw = false
        try { runBlocking { api.register("", "x") } } catch (e: ApiException) { threw = true; assertEquals(400, e.code) }
        assertTrue(threw)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.data.ApiClientTest"`
Expected: FAIL/compile error — `api.register("fp-1","奶奶")` signature mismatch, `api.bindByCode` missing.

- [ ] **Step 3: Rewrite ApiClient**

Replace full content of `ApiClient.kt`:

```kotlin
package com.nuanban.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ApiException(val code: Int, message: String) : Exception(message)

class ApiClient(
    private val baseUrl: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) : HelperApi {
    private val JSON = "application/json; charset=utf-8".toMediaType()

    // 设备指纹注册（幂等）。bootstrap 调用。
    suspend fun register(deviceId: String, name: String): RegisterResponse {
        val body = json.encodeToString(RegisterRequest.serializer(), RegisterRequest(deviceId, name))
        return post("/api/devices/register", body, null, RegisterResponse.serializer())
    }

    override suspend fun bindByCode(token: String, elderCode: String): String {
        val body = json.encodeToString(BindRequest.serializer(), BindRequest(elderCode))
        return post("/api/bindings", body, token, BindResponse.serializer()).elderId
    }

    override suspend fun listPeers(token: String): List<Peer> {
        return get("/api/peers", token, PeersResponse.serializer()).peers
    }

    override suspend fun deletePeer(token: String, peerId: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/api/bindings/$peerId")
            .delete()
            .header("Authorization", "Bearer $token")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw ApiException(resp.code, resp.body?.string() ?: "")
        }
    }

    private suspend fun <T> post(
        path: String, body: String, bearer: String?,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(baseUrl + path)
            .post(body.toRequestBody(JSON))
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        execute(req, deserializer)
    }

    private suspend fun <T> get(
        path: String, bearer: String?,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(baseUrl + path)
            .get()
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        execute(req, deserializer)
    }

    private fun <T> execute(
        req: Request, deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T {
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(resp.code, text)
            return json.decodeFromString(deserializer, text)
        }
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.data.ApiClientTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/ApiClient.kt app/src/test/java/com/nuanban/app/data/ApiClientTest.kt
git commit -m "feat(app): ApiClient.register(deviceId,name) + bindByCode"
```

---

## Task 7: Client Credentials + mode store

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/data/Credentials.kt`
- Modify: `app/src/main/java/com/nuanban/app/data/DataStoreCredentialStore.kt`
- Modify: `app/src/test/java/com/nuanban/app/data/FakeCredentialStore.kt`

- [ ] **Step 1: Rewrite Credentials + CredentialStore**

Replace full content of `Credentials.kt`:

```kotlin
package com.nuanban.app.data

data class Credentials(
    val deviceId: String,   // = 设备指纹，永久
    val token: String,
    val name: String,
)

interface CredentialStore {
    suspend fun load(): Credentials?
    suspend fun save(c: Credentials)
    suspend fun clear()
    // 本地"当前模式"：elder | helper | null（首次未选）。不属于身份。
    suspend fun loadMode(): String?
    suspend fun saveMode(mode: String?)
}
```

- [ ] **Step 2: Rewrite DataStoreCredentialStore**

Replace full content of `DataStoreCredentialStore.kt`:

```kotlin
package com.nuanban.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "nuanban_creds")

class DataStoreCredentialStore(private val context: Context) : CredentialStore {
    private val K_ID = stringPreferencesKey("deviceId")
    private val K_TOKEN = stringPreferencesKey("token")
    private val K_NAME = stringPreferencesKey("name")
    private val K_MODE = stringPreferencesKey("mode")

    override suspend fun load(): Credentials? {
        val p = context.dataStore.data.first()
        val id = p[K_ID] ?: return null
        return Credentials(id, p[K_TOKEN] ?: return null, p[K_NAME] ?: "")
    }

    override suspend fun save(c: Credentials) {
        context.dataStore.edit {
            it[K_ID] = c.deviceId; it[K_TOKEN] = c.token; it[K_NAME] = c.name
        }
    }

    override suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    override suspend fun loadMode(): String? = context.dataStore.data.first()[K_MODE]

    override suspend fun saveMode(mode: String?) {
        context.dataStore.edit {
            if (mode == null) it.remove(K_MODE) else it[K_MODE] = mode
        }
    }
}
```

- [ ] **Step 3: Update FakeCredentialStore**

Replace full content of `app/src/test/java/com/nuanban/app/data/FakeCredentialStore.kt`:

```kotlin
package com.nuanban.app.data

// 测试替身：内存实现，供本测试与 ViewModel 测试复用
class FakeCredentialStore(
    private var current: Credentials? = null,
    private var mode: String? = null,
) : CredentialStore {
    override suspend fun load(): Credentials? = current
    override suspend fun save(c: Credentials) { current = c }
    override suspend fun clear() { current = null }
    override suspend fun loadMode(): String? = mode
    override suspend fun saveMode(mode: String?) { this.mode = mode }
}
```

- [ ] **Step 4: Build the unit-test source set to check compilation**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.data.FakeCredentialStoreTest"`
Expected: PASS (FakeCredentialStoreTest only exercises load/save/clear, unaffected by new fields).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/Credentials.kt app/src/main/java/com/nuanban/app/data/DataStoreCredentialStore.kt app/src/test/java/com/nuanban/app/data/FakeCredentialStore.kt
git commit -m "feat(app): drop role from Credentials, add local mode store"
```

---

## Task 8: Device fingerprint

**Files:**
- Create: `app/src/main/java/com/nuanban/app/data/DeviceIdentity.kt`

- [ ] **Step 1: Create DeviceIdentity**

Create `DeviceIdentity.kt`:

```kotlin
package com.nuanban.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.util.UUID

// 永久设备编号来源：Settings.Secure.ANDROID_ID（SSAID）。
// 重装 / 清数据后不变（同签名同设备同用户），工厂重置才变。
// 取不到（极少数设备返回 null 或历史 bug 值）则回退一次性 UUID——
// 仅在首次注册时调用，结果随 Credentials 持久化，故回退值也稳定。
object DeviceIdentity {
    private const val KNOWN_BAD_SSAID = "9774d56d682e549c"

    @SuppressLint("HardwareIds")
    fun fingerprint(context: Context): String {
        val ssaid = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ANDROID_ID
        )
        return if (!ssaid.isNullOrBlank() && ssaid != KNOWN_BAD_SSAID) {
            "and-$ssaid"
        } else {
            "uuid-${UUID.randomUUID()}"
        }
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/DeviceIdentity.kt
git commit -m "feat(app): device fingerprint (SSAID) with UUID fallback"
```

---

## Task 9: ElderCode QR codec (replace PairingPayload)

**Files:**
- Create: `app/src/main/java/com/nuanban/app/pairing/ElderCode.kt`
- Delete: `app/src/main/java/com/nuanban/app/pairing/PairingPayload.kt`
- Create: `app/src/test/java/com/nuanban/app/pairing/ElderCodeTest.kt`
- Delete: `app/src/test/java/com/nuanban/app/pairing/PairingPayloadTest.kt`

- [ ] **Step 1: Create ElderCodeTest**

Create `app/src/test/java/com/nuanban/app/pairing/ElderCodeTest.kt`:

```kotlin
package com.nuanban.app.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ElderCodeTest {
    @Test fun encode_prefixes() {
        assertEquals("nuanban:and-abc123", ElderCode.encode("and-abc123"))
    }

    @Test fun decode_strips_prefix() {
        assertEquals("and-abc123", ElderCode.decode("nuanban:and-abc123"))
    }

    @Test fun decode_accepts_plain_typed_code() {
        assertEquals("and-abc123", ElderCode.decode("and-abc123"))
    }

    @Test fun decode_trims_whitespace() {
        assertEquals("and-abc123", ElderCode.decode("  nuanban:and-abc123  "))
    }

    @Test fun decode_rejects_blank() {
        assertNull(ElderCode.decode(""))
        assertNull(ElderCode.decode("   "))
        assertNull(ElderCode.decode("nuanban:"))
    }
}
```

- [ ] **Step 2: Delete old codec + test**

```bash
git rm app/src/main/java/com/nuanban/app/pairing/PairingPayload.kt app/src/test/java/com/nuanban/app/pairing/PairingPayloadTest.kt
```

- [ ] **Step 3: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.pairing.ElderCodeTest"`
Expected: FAIL/compile error — `ElderCode` not defined.

- [ ] **Step 4: Create ElderCode**

Create `app/src/main/java/com/nuanban/app/pairing/ElderCode.kt`:

```kotlin
package com.nuanban.app.pairing

// 二维码内容 = 老人永久编号，带前缀辨识：nuanban:<deviceId>
// decode 同时接受带前缀的扫码结果和帮手手动输入的纯编号。
object ElderCode {
    private const val PREFIX = "nuanban:"

    fun encode(code: String): String = "$PREFIX$code"

    fun decode(raw: String): String? {
        val c = raw.trim().removePrefix(PREFIX).trim()
        return c.ifBlank { null }
    }
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.pairing.ElderCodeTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nuanban/app/pairing/ElderCode.kt app/src/test/java/com/nuanban/app/pairing/ElderCodeTest.kt
git commit -m "feat(app): ElderCode QR codec (permanent code), remove PairingPayload"
```

---

## Task 10: ElderViewModel — read store, QR = permanent code

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/ui/elder/ElderViewModel.kt`
- Test: `app/src/test/java/com/nuanban/app/ui/elder/ElderViewModelTest.kt`

- [ ] **Step 1: Rewrite ElderViewModelTest**

Replace full content of `ElderViewModelTest.kt`:

```kotlin
package com.nuanban.app.ui.elder

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.pairing.ElderCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ElderViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun load_exposes_deviceId_and_permanent_qr() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-elder", "t-elder", "奶奶"))
        val vm = ElderViewModel(store)

        vm.load()
        advanceUntilIdle()

        assertEquals("and-elder", vm.state.value.deviceId)
        assertEquals(ElderCode.encode("and-elder"), vm.state.value.qrPayload)
    }

    @Test fun load_sets_error_when_unregistered() = runTest(dispatcher) {
        val vm = ElderViewModel(FakeCredentialStore())
        vm.load()
        advanceUntilIdle()
        assertEquals("未注册", vm.state.value.error)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.ui.elder.ElderViewModelTest"`
Expected: FAIL/compile error — `ElderViewModel(store)` single-arg ctor doesn't exist; `vm.load()` missing.

- [ ] **Step 3: Rewrite ElderViewModel**

Replace full content of `ElderViewModel.kt`:

```kotlin
package com.nuanban.app.ui.elder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.pairing.ElderCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ElderUiState(
    val deviceId: String? = null,
    val qrPayload: String? = null,
    val error: String? = null,
)

class ElderViewModel(
    private val store: CredentialStore,
) : ViewModel() {
    private val _state = MutableStateFlow(ElderUiState())
    val state: StateFlow<ElderUiState> = _state.asStateFlow()

    // 读取本机永久编号；QR 内容即编号（注册已在 bootstrap 完成）。
    fun load() {
        viewModelScope.launch {
            val c = store.load() ?: run {
                _state.value = _state.value.copy(error = "未注册"); return@launch
            }
            _state.value = _state.value.copy(
                deviceId = c.deviceId,
                qrPayload = ElderCode.encode(c.deviceId),
            )
        }
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.ui.elder.ElderViewModelTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/ui/elder/ElderViewModel.kt app/src/test/java/com/nuanban/app/ui/elder/ElderViewModelTest.kt
git commit -m "feat(app): ElderViewModel reads permanent code, QR = code"
```

---

## Task 11: HelperViewModel — load + bind(raw)

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/ui/helper/HelperViewModel.kt`
- Modify: `app/src/test/java/com/nuanban/app/ui/FakeApi.kt`
- Test: `app/src/test/java/com/nuanban/app/ui/helper/HelperViewModelTest.kt`

- [ ] **Step 1: Rewrite FakeApi**

Replace full content of `app/src/test/java/com/nuanban/app/ui/FakeApi.kt`:

```kotlin
package com.nuanban.app.ui

import com.nuanban.app.data.*

class FakeApi(
    private val bindElderId: String = "and-elder",
    private val peersResult: List<Peer> = emptyList(),
) : HelperApi {
    var lastBindCode: String? = null
    var lastDeletedPeer: String? = null

    override suspend fun bindByCode(token: String, elderCode: String): String {
        lastBindCode = elderCode; return bindElderId
    }
    override suspend fun listPeers(token: String): List<Peer> = peersResult
    override suspend fun deletePeer(token: String, peerId: String) { lastDeletedPeer = peerId }
}

class FakeAliasStore(private val map: MutableMap<String, String> = mutableMapOf()) : AliasStore {
    override suspend fun all(): Map<String, String> = map.toMap()
    override suspend fun set(peerId: String, alias: String) { map[peerId] = alias }
    override suspend fun remove(peerId: String) { map.remove(peerId) }
}
```

- [ ] **Step 2: Rewrite HelperViewModelTest**

Replace full content of `HelperViewModelTest.kt`:

```kotlin
package com.nuanban.app.ui.helper

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.ElderCode
import com.nuanban.app.ui.FakeAliasStore
import com.nuanban.app.ui.FakeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HelperViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun bind_from_scanned_qr_binds_and_refreshes() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val api = FakeApi(bindElderId = "and-elder", peersResult = listOf(Peer("and-elder", "奶奶", "elder")))
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.bind(ElderCode.encode("and-elder"))
        advanceUntilIdle()

        assertEquals("and-elder", api.lastBindCode)
        assertEquals("and-elder", vm.state.value.lastBoundElderId)
        assertEquals(listOf(Peer("and-elder", "奶奶", "elder")), vm.state.value.peers)
    }

    @Test fun bind_from_typed_plain_code_works() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val api = FakeApi(bindElderId = "and-elder")
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.bind("and-elder")
        advanceUntilIdle()

        assertEquals("and-elder", api.lastBindCode)
    }

    @Test fun bind_rejects_blank_code() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val vm = HelperViewModel(FakeApi(), store, FakeAliasStore())
        vm.bind("nuanban:")
        advanceUntilIdle()
        assertEquals("编号无效", vm.state.value.error)
    }

    @Test fun deletePeer_calls_api_and_refreshes() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val api = FakeApi(peersResult = emptyList())
        val vm = HelperViewModel(api, store, FakeAliasStore())

        vm.deletePeer("and-elder")
        advanceUntilIdle()

        assertEquals("and-elder", api.lastDeletedPeer)
        assertEquals(emptyList<Peer>(), vm.state.value.peers)
    }

    @Test fun setAlias_overrides_display_name() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("and-h", "t-h", "儿子"))
        val vm = HelperViewModel(FakeApi(), store, FakeAliasStore())

        vm.setAlias("and-elder", "妈妈")
        advanceUntilIdle()

        assertEquals("妈妈", vm.state.value.displayName(Peer("and-elder", "PEM-TL00", "elder")))
        assertEquals("PEM-TL00", vm.state.value.displayName(Peer("other", "PEM-TL00", "elder")))
    }
}
```

- [ ] **Step 3: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.ui.helper.HelperViewModelTest"`
Expected: FAIL/compile error — `vm.bind` missing; FakeApi no longer matches old usages.

- [ ] **Step 4: Rewrite HelperViewModel**

Replace full content of `HelperViewModel.kt`:

```kotlin
package com.nuanban.app.ui.helper

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.AliasStore
import com.nuanban.app.data.Credentials
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.HelperApi
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.ElderCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HelperUiState(
    val deviceId: String? = null,
    val peers: List<Peer> = emptyList(),
    val aliases: Map<String, String> = emptyMap(),  // peerId -> 本地别名
    val lastBoundElderId: String? = null,
    val error: String? = null,
) {
    // 列表显示名：有别名用别名，否则用对端注册名
    fun displayName(p: Peer): String = aliases[p.deviceId] ?: p.name
}

class HelperViewModel(
    private val api: HelperApi,
    private val store: CredentialStore,
    private val aliasStore: AliasStore,
) : ViewModel() {
    private val _state = MutableStateFlow(HelperUiState())
    val state: StateFlow<HelperUiState> = _state.asStateFlow()

    // 读本机编号 + 拉对端列表（注册已在 bootstrap 完成）。
    fun load() {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            _state.value = _state.value.copy(deviceId = c.deviceId)
            reload(c)
        }
    }

    // raw 可为扫码结果（带 nuanban: 前缀）或手动输入的纯编号。
    fun bind(raw: String) {
        val code = ElderCode.decode(raw) ?: run {
            _state.value = _state.value.copy(error = "编号无效"); return
        }
        viewModelScope.launch {
            val c = store.load() ?: run {
                _state.value = _state.value.copy(error = "未注册"); return@launch
            }
            try {
                val elderId = api.bindByCode(c.token, code)
                _state.value = _state.value.copy(lastBoundElderId = elderId, error = null)
                reload(c)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun refreshPeers() {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            reload(c)
        }
    }

    fun deletePeer(peerId: String) {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            try {
                api.deletePeer(c.token, peerId)
                aliasStore.remove(peerId)
                reload(c)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun setAlias(peerId: String, alias: String) {
        viewModelScope.launch {
            if (alias.isBlank()) aliasStore.remove(peerId) else aliasStore.set(peerId, alias.trim())
            _state.value = _state.value.copy(aliases = aliasStore.all())
        }
    }

    // 拉取对端列表 + 别名
    private suspend fun reload(c: Credentials) {
        try {
            _state.value = _state.value.copy(
                peers = api.listPeers(c.token),
                aliases = aliasStore.all(),
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(error = e.message)
        }
    }
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests "com.nuanban.app.ui.helper.HelperViewModelTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nuanban/app/ui/helper/HelperViewModel.kt app/src/test/java/com/nuanban/app/ui/FakeApi.kt app/src/test/java/com/nuanban/app/ui/helper/HelperViewModelTest.kt
git commit -m "feat(app): HelperViewModel load() + bind(raw) by permanent code"
```

---

## Task 12: AppContainer bootstrap + AppNav identity/mode

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/AppContainer.kt`
- Modify: `app/src/main/java/com/nuanban/app/ui/AppNav.kt`

- [ ] **Step 1: Add bootstrap to AppContainer, remove resetForRoleSwitch**

In `AppContainer.kt`, remove the `resetForRoleSwitch()` method (lines defining it) and add an `ensureRegistered` suspend function. Apply these two edits:

Remove:

```kotlin
    // 切换身份时：断开旧连接、重建，允许以新身份重连
    @Synchronized fun resetForRoleSwitch() {
        signaling.close()
        signaling = SignalingClient(backendWs) { signalingHub.emit(it) }
        signalingStarted = false
    }
```

Add (place right after the `ensureSignalingConnected` block, before the `iceServers` declaration):

```kotlin
    // 启动引导：确保本机已注册（按设备指纹幂等 upsert）。返回凭证。
    suspend fun ensureRegistered(deviceId: String, name: String): com.nuanban.app.data.Credentials {
        credentialStore.load()?.let { return it }
        val r = api.register(deviceId, name)
        val c = com.nuanban.app.data.Credentials(r.deviceId, r.token, name)
        credentialStore.save(c)
        return c
    }
```

(`api` is `ApiClient`, which has `register(deviceId, name)`. The signaling connection is keyed by the stable deviceId, so role switching no longer needs a reset.)

- [ ] **Step 2: Rewrite AppNav**

Replace full content of `app/src/main/java/com/nuanban/app/ui/AppNav.kt`:

```kotlin
package com.nuanban.app.ui

import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import com.nuanban.app.AppContainer
import com.nuanban.app.data.AliasStore
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.DeviceIdentity
import com.nuanban.app.data.HelperApi
import com.nuanban.app.ui.elder.ElderHomeScreen
import com.nuanban.app.ui.elder.ElderViewModel
import com.nuanban.app.ui.helper.HelperHomeScreen
import com.nuanban.app.ui.helper.HelperViewModel
import com.nuanban.app.ui.role.RoleScreen

@Suppress("UNCHECKED_CAST")
private class VMFactory(
    private val api: HelperApi,
    private val store: CredentialStore,
    private val aliasStore: AliasStore,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(ElderViewModel::class.java) -> ElderViewModel(store) as T
        modelClass.isAssignableFrom(HelperViewModel::class.java) -> HelperViewModel(api, store, aliasStore) as T
        else -> throw IllegalArgumentException("unknown vm $modelClass")
    }
}

@Composable
fun AppNav(container: AppContainer) {
    val factory = remember { VMFactory(container.api, container.credentialStore, container.aliasStore) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var mode by remember { mutableStateOf<String?>(null) }
    var booted by remember { mutableStateOf(false) }

    // 启动：按设备指纹确保已注册（幂等），再读上次模式。
    LaunchedEffect(Unit) {
        val fp = DeviceIdentity.fingerprint(context.applicationContext)
        container.ensureRegistered(fp, android.os.Build.MODEL)
        mode = container.credentialStore.loadMode()
        booted = true
    }
    if (!booted) return

    val scope = rememberCoroutineScope()
    // 切换身份：只清"当前模式"回到角色选择；身份/绑定/信令连接全不动。
    val onSwitch: () -> Unit = {
        scope.launch { container.credentialStore.saveMode(null); mode = null }
    }
    val onChoose: (String) -> Unit = { chosen ->
        scope.launch { container.credentialStore.saveMode(chosen); mode = chosen }
    }

    when (mode) {
        "elder" -> ElderHomeScreen(viewModel(factory = factory), onSwitch)
        "helper" -> HelperHomeScreen(viewModel(factory = factory), onSwitch)
        else -> RoleScreen(onChoose = onChoose)
    }
}
```

Note: `container.api` is `ApiClient` which implements `HelperApi` — passing it where `HelperApi` is expected is valid.

- [ ] **Step 3: Compile-check (will fail until Task 13 updates screens)**

Run: `./gradlew :app:compileDebugKotlin`
Expected: FAIL — `ElderHomeScreen` still calls `vm.ensureRegistered(...)`/`vm.startPairing()` and `HelperHomeScreen` calls `vm.ensureRegistered(...)`/`vm.onScanned(...)`. These are fixed in Task 13. (If you are running tasks strictly one-at-a-time, defer this compile until Task 13 Step 4.)

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/nuanban/app/AppContainer.kt app/src/main/java/com/nuanban/app/ui/AppNav.kt
git commit -m "feat(app): bootstrap registration by fingerprint; switch keeps identity"
```

---

## Task 13: Home screens — elder shows code+QR, helper scan+input

**Files:**
- Modify: `app/src/main/java/com/nuanban/app/ui/elder/ElderHomeScreen.kt`
- Modify: `app/src/main/java/com/nuanban/app/ui/helper/HelperHomeScreen.kt`

- [ ] **Step 1: Rewrite ElderHomeScreen**

Replace full content of `ElderHomeScreen.kt`:

```kotlin
package com.nuanban.app.ui.elder

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nuanban.app.elder.isInjectorEnabled
import com.nuanban.app.elder.openAccessibilitySettings
import com.nuanban.app.ui.generateQrBitmap
import com.nuanban.app.ui.theme.FeishuGreen
import com.nuanban.app.ui.theme.FeishuRed
import com.nuanban.app.ui.theme.FeishuSubText

@Composable
fun ElderHomeScreen(vm: ElderViewModel, onSwitch: () -> Unit = {}) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }

    val context = androidx.compose.ui.platform.LocalContext.current
    DisposableEffect(state.deviceId) {
        var remove: (() -> Unit)? = null
        val id = state.deviceId
        if (id != null) {
            val container = (context.applicationContext as com.nuanban.app.NuanbanApp).container
            val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
            if (creds != null) {
                container.ensureSignalingConnected(creds.deviceId, creds.token)
                remove = container.signalingHub.add { msg ->
                    if (msg is com.nuanban.app.signaling.Incoming.IncomingCall) {
                        com.nuanban.app.elder.IncomingCallActivity.start(context, msg.from)
                    }
                }
            }
        }
        onDispose { remove?.invoke() }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var a11yOn by remember { mutableStateOf(isInjectorEnabled(context)) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) a11yOn = isInjectorEnabled(context)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("暖伴", fontSize = 26.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onSwitch) { Text("切换身份", fontSize = 14.sp) }
        }
        Text("本机 ${android.os.Build.MODEL}", fontSize = 13.sp, color = FeishuSubText)

        // 无障碍状态卡
        if (!a11yOn) {
            Card(
                onClick = { openAccessibilitySettings(context) },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = FeishuRed),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("⚠️ 还差一步", color = MaterialTheme.colorScheme.onError,
                        fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("点这里开启「无障碍」，孩子才能帮你操作",
                        color = MaterialTheme.colorScheme.onError, fontSize = 15.sp)
                }
            }
        } else {
            Text("✅ 已开启无障碍，孩子可以远程帮你", color = FeishuGreen, fontSize = 14.sp)
        }

        // 永久编号 + 二维码卡
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("让孩子扫码，或输入下面的编号", fontSize = 20.sp, fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center)
                val qr = state.qrPayload
                val id = state.deviceId
                if (qr != null) {
                    Image(generateQrBitmap(qr).asImageBitmap(), contentDescription = "绑定二维码",
                        modifier = Modifier.size(260.dp))
                }
                if (id != null) {
                    Text("我的编号", fontSize = 14.sp, color = FeishuSubText)
                    Text(id, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
        }

        state.error?.let { Text("出错：$it", fontSize = 14.sp, color = FeishuRed) }
    }
}
```

- [ ] **Step 2: Rewrite HelperHomeScreen**

Replace full content of `HelperHomeScreen.kt`:

```kotlin
package com.nuanban.app.ui.helper

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nuanban.app.data.Peer
import com.nuanban.app.ui.theme.FeishuRed
import com.nuanban.app.ui.theme.FeishuSubText

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HelperHomeScreen(vm: HelperViewModel, onSwitch: () -> Unit = {}) {
    val state by vm.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { vm.load() }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.bind(it) }
    }

    var menuPeer by remember { mutableStateOf<Peer?>(null) }
    var renamePeer by remember { mutableStateOf<Peer?>(null) }
    var showInput by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("我家的人", fontSize = 26.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onSwitch) { Text("切换身份", fontSize = 14.sp) }
        }
        Text("本机 ${android.os.Build.MODEL}", fontSize = 13.sp, color = FeishuSubText)

        Button(
            onClick = {
                scanLauncher.launch(
                    ScanOptions()
                        .setOrientationLocked(true)
                        .setCaptureActivity(com.nuanban.app.helper.PortraitCaptureActivity::class.java)
                        .setBeepEnabled(false)
                        .setPrompt("对准老人手机上的码")
                )
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("＋ 扫码绑定老人", fontSize = 18.sp) }

        OutlinedButton(
            onClick = { showInput = true },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text("输入编号绑定", fontSize = 16.sp) }

        if (state.peers.isNotEmpty()) {
            Text("点击拨打 · 长按改名或删除", fontSize = 13.sp, color = FeishuSubText)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.peers) { p ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { com.nuanban.app.helper.CallActivity.start(context, p.deviceId) },
                            onLongClick = { menuPeer = p },
                        ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(state.displayName(p), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                            Text("编号 ${p.deviceId.takeLast(6)}", fontSize = 13.sp, color = FeishuSubText)
                        }
                        Text("拨打", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        state.error?.let { Text("出错：$it", fontSize = 14.sp, color = FeishuRed) }
    }

    if (showInput) {
        var input by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInput = false },
            title = { Text("输入老人编号") },
            text = {
                OutlinedTextField(value = input, onValueChange = { input = it }, singleLine = true,
                    label = { Text("粘贴或输入老人手机上的编号") })
            },
            confirmButton = {
                TextButton(onClick = { vm.bind(input); showInput = false }) { Text("绑定") }
            },
            dismissButton = { TextButton(onClick = { showInput = false }) { Text("取消") } },
        )
    }

    menuPeer?.let { p ->
        AlertDialog(
            onDismissRequest = { menuPeer = null },
            title = { Text(state.displayName(p)) },
            text = { Text("编号 ${p.deviceId.takeLast(6)}") },
            confirmButton = {
                TextButton(onClick = { renamePeer = p; menuPeer = null }) { Text("改名") }
            },
            dismissButton = {
                TextButton(onClick = { vm.deletePeer(p.deviceId); menuPeer = null }) {
                    Text("删除", color = FeishuRed)
                }
            },
        )
    }

    renamePeer?.let { p ->
        var input by remember(p.deviceId) { mutableStateOf(state.displayName(p)) }
        AlertDialog(
            onDismissRequest = { renamePeer = null },
            title = { Text("改名") },
            text = {
                OutlinedTextField(value = input, onValueChange = { input = it }, singleLine = true,
                    label = { Text("给老人起个名字，如 妈妈") })
            },
            confirmButton = {
                TextButton(onClick = { vm.setAlias(p.deviceId, input); renamePeer = null }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renamePeer = null }) { Text("取消") } },
        )
    }
}
```

- [ ] **Step 3: Compile the app**

Run: `./gradlew :app:compileDebugKotlin`
Expected: PASS — no more references to removed `vm.ensureRegistered`, `vm.startPairing`, `vm.onScanned`, `PairingPayload`, `ElderApi`, or `Credentials.role`.

- [ ] **Step 4: Run the full Android unit-test suite**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS (all classes). If any test still references `PairingPayload` or old signatures, it was missed — fix per the rewrites in Tasks 6/9/10/11.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/ui/elder/ElderHomeScreen.kt app/src/main/java/com/nuanban/app/ui/helper/HelperHomeScreen.kt
git commit -m "feat(app): elder shows permanent code+QR; helper scan or type code to bind"
```

---

## Task 14: Server redeploy with clean DB

**Files:** none (ops task on the server `49.235.137.148`).

- [ ] **Step 1: Rebuild and restart server with a fresh DB**

On the server host, in the directory that holds the running compose (the same `<DIR>` found earlier via `docker inspect nuanban-coturn-1 ... project.working_dir`):

```bash
docker compose stop server
# 备份再清空旧库（schema 不兼容）
mv data/nuanban.db data/nuanban.db.bak 2>/dev/null || true
docker compose up -d --build server
docker logs --tail=30 nuanban-server-1
```

Expected: log line `nuanban server on :8080`, no crash.

- [ ] **Step 2: Smoke-test the new endpoints**

```bash
# 注册两台（指纹由客户端传；这里手测用任意字符串）
curl -s -XPOST localhost:8080/api/devices/register -H 'Content-Type: application/json' -d '{"deviceId":"fp-elder","name":"奶奶"}'
curl -s -XPOST localhost:8080/api/devices/register -H 'Content-Type: application/json' -d '{"deviceId":"fp-helper","name":"儿子"}'
# 用 helper 的 token 绑定 elder（替换 <HTOKEN> 为上一步返回的 token）
curl -s -XPOST localhost:8080/api/bindings -H 'Content-Type: application/json' -H 'Authorization: Bearer <HTOKEN>' -d '{"elderCode":"fp-elder"}'
# 重复注册 fp-helper 应返回同一 token（幂等）
curl -s -XPOST localhost:8080/api/devices/register -H 'Content-Type: application/json' -d '{"deviceId":"fp-helper","name":"儿子改名"}'
```

Expected: register returns `{deviceId,token}`; second `fp-helper` register returns the **same token**; bind returns `{"elderId":"fp-elder"}`.

- [ ] **Step 3: Commit (docs only, if any deploy notes added)**

No code change in this task; nothing to commit unless deploy notes are recorded.

---

## Task 15: Final verification

- [ ] **Step 1: Server suite + typecheck**

Run: `cd server && npm test && npx tsc --noEmit`
Expected: all green.

- [ ] **Step 2: Android suite + assemble**

Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Manual cross-device check (real phones)**

1. Phone A → choose 我是老人 → note the permanent 编号 shown; switch identity → 我帮别人 → switch back → 编号 unchanged. ✅ (fixes symptom 1/2/3)
2. Phone B (helper) → scan A's QR (or type the 编号) → A appears in 我家的人 list. ✅ (point 6)
3. Phone B → switch to 老人 → switch back to 帮别人 → list still shows A. ✅ (symptom 2/3)
4. Reinstall app on B → reopen → 编号 unchanged, bound list still present after going to 帮别人. ✅ (point 1/4)
5. Cross-network call (A on Wi‑Fi, B on 5G) connects with video (depends on coturn fix already deployed). ✅

- [ ] **Step 4: Commit any final fixes, then offer to merge**

If all green, the feature branch is ready. (Merge/PR handled separately.)

---

## Notes / Out of Scope

- No elder-side approval on bind (user chose "知道编号即可绑"). Known tradeoff: anyone with a device's permanent code can bind to it and, via register-by-fingerprint, could request a token for that id. Acceptable for family + test phase; recorded as a future security upgrade.
- No data migration from old nanoid devices/bindings — clean DB on redeploy (Task 14).
- `Credentials.clear()` remains on the interface but is no longer called by role switch; left for completeness (e.g., future logout).
