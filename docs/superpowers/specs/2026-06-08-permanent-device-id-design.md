# 永久设备编号 + 角色解耦 + 按编号绑定

日期：2026-06-08
状态：已批准（待实现计划）

## 背景与问题

当前身份模型把「设备身份」和「角色」绑死：

- 设备通过 `POST /api/devices/register {role, name}` 注册，服务器用 `nanoid()` 生成新 `device_id` + `token`，并把 `role` 写进 `devices` 记录。
- 客户端「切换身份」按钮调用 `credentialStore.clear()` + `resetForRoleSwitch()`，清掉本地凭证 → 下次进入重新注册 → **拿到新的 device_id**。
- 绑定（`bindings`）按 `device_id` 索引，存在服务器 SQLite。换了新 device_id 后 `listPeers` 查的是新身份 → 旧列表「消失」（记录仍在库里，只是查不到）。

由此产生用户反馈的 4 个症状：

1. 切换角色 / 重新进入后编号变化。
2. 帮手列表在切到老人再切回后全空。
3. 数据看似丢失（实为身份漂移）。
4. 期望数据持久在后端（绑定本就在 SQLite，问题是身份不稳）。

并新增 2 个需求：

5. 老人端除二维码外，展示每台手机的唯一永久编号。
6. 帮手端可通过二维码或老人端永久编号绑定。

## 设计决策（已与用户确认）

| 决策点 | 选择 |
|---|---|
| 永久编号来源 | **设备指纹**：`Settings.Secure.ANDROID_ID`（SSAID）。重装 / 清数据后不变；仅工厂重置才变。 |
| 角色模型 | **单一模式切换**：一个永久编号，角色是「当前模式」，老人 / 帮手间切换不影响身份。 |
| 绑定确认 | **知道编号即可绑**：无临时配对码、无老人端确认（家庭场景 + 测试期，低安全可接受）。 |

服务端确认：线上 `nuanban-server` 即本仓库 `server/` 的纯 SQLite 代码（`/data/nuanban.db`）。同机的 mysql/redis/rabbitmq 容器属其它项目，与本服务无关。

## 目标

- 一台手机一个永久编号，跨重装、跨角色切换都不变。
- 切换角色不丢身份、不丢绑定列表。
- 老人端展示永久编号（大字）+ 等价二维码。
- 帮手端按二维码或手动输入永久编号绑定。

## 非目标

- 不做老人端绑定确认 / 审批流（后续可作为安全提级）。
- 不做编号轮换 / 设备转移 / 多用户切换。
- 不迁移旧 nanoid 数据（测试期清库重来）。

## 架构变更

### ① 永久编号（身份）

- 客户端用 `Settings.Secure.ANDROID_ID`（SSAID）作为 `deviceId`。
- 首次启动：算指纹 → `POST /api/devices/register {deviceId, name}` **幂等 upsert** → 服务器写入设备、签发 `token`，本地存 `{deviceId, token, name}`。
- 重装后（同指纹）：再次 register → 返回**同一 deviceId**（重新签发 token）→ 旧绑定全部可见。

### ② 服务端数据模型

`devices` 表去掉 `role`（角色不再属于身份）：

```sql
CREATE TABLE IF NOT EXISTS devices (
  device_id  TEXT PRIMARY KEY,   -- = 设备指纹（客户端传入）
  token      TEXT NOT NULL,
  name       TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
-- bindings 表不变（elder_id, helper_id, UNIQUE(elder_id, helper_id)）
```

- `registerDevice` → 改为 `upsertDevice(deviceId, name)`：设备已存在则更新 `name`、复用/重签 `token`；不存在则插入。返回 `{deviceId, token}`。
- `listPeers`：peer 的角色由**绑定方向**推出，不再读 `devices.role`——
  - 我在 `helper_id` 侧 → peer 是 elder；
  - 我在 `elder_id` 侧 → peer 是 helper。
- 新增 `POST /api/bindings {elderCode}`：调用者（来自 token，视为 helper）直接绑到 `elderCode`。校验 `elderCode` 在 `devices` 中存在即可，无配对码、无确认。`INSERT OR IGNORE`。
- 删除 `POST /api/pairing/start` 及 `BindingService.startPairing` / 内存 `pairings`（临时配对码机制不再需要）。
- `createBinding(helperId, code)` 旧签名（按配对码）由新的按 `elderCode` 绑定取代。

### ③ 客户端

- `Credentials` 的 `role` 字段语义改为本地 `currentMode`（`elder` / `helper`），仅决定显示哪个主屏、记住上次选择；不参与身份。
- 启动引导：算指纹 → 确保已注册（upsert）→ 进上次模式，或首次进角色选择。
- **切换身份**：不再 `clear()`、不再 `resetForRoleSwitch()`（deviceId 不变，信令连接可保留）。只切 `currentMode` + 换主屏。修复症状 1/2/3/4。
- 老人端主屏：展示**大字永久编号** + 该编号的二维码；移除 `startPairing` 调用。
- 帮手端绑定：扫码（QR 内即老人永久编号）或**手动输入编号** → `POST /api/bindings {elderCode}`。

### ④ QR / payload

- QR 内容从 `PairingPayload(deviceId, 临时码)` 改为**纯永久编号字符串**，带前缀辨识：`nuanban:<deviceId>`。
- 手动输入：直接输入永久编号（不带前缀亦可接受）。
- `PairingPayload` 解析相应简化为「取出永久编号」。

### ⑤ 迁移

- 旧 nanoid 设备 / 绑定与新指纹体系不兼容 → 测试期**清空 `data/nuanban.db`** 重来。
- schema 变更（`devices` 去 `role`）：测试期清库即可，无需写迁移脚本。

## 数据流

绑定（帮手发起）：

```
老人端: 展示 deviceId(指纹) 文字 + QR(nuanban:<deviceId>)
帮手端: 扫码 / 输码 → 取出 elderCode
        → POST /api/bindings {elderCode}  (Authorization: Bearer <helper token>)
服务器: 校验 elderCode ∈ devices → INSERT OR IGNORE bindings(elder_id=elderCode, helper_id=caller)
帮手端: listPeers 刷新 → 老人出现在列表
```

角色切换：

```
点「切换身份」→ 仅改本地 currentMode + 换主屏；deviceId/token/绑定/信令连接全不动
```

## 错误处理

- `POST /devices/register`：缺 `deviceId` 或 `name` → 400。
- `POST /bindings`：`elderCode` 不存在 → 400 `invalid code`；自己绑自己 → 400。
- 客户端取不到 SSAID（极少数返回 null 或全 0）→ 回退到本地生成一次性 UUID 并持久化（保证仍有稳定编号，只是重装会变），记日志。

## 测试

- 服务端单测：`upsertDevice` 幂等（同 deviceId 二次注册返回同 id）、按 `elderCode` 绑定、`listPeers` 角色方向推断、绑定不存在编号报错、自绑报错。
- 现有 `bindingService.test` / `bindingRoutes.test` 按新接口更新。
- 客户端：指纹读取、切换身份不变更 deviceId、绑定后列表刷新（可在现有 VM 测试层补）。

## 风险 / 取舍

- **冒充风险**：知道编号即可绑 + register 按指纹重签 token → 知道某人编号者理论上可冒充其设备（拿到 token）。家庭场景 + 测试期可接受，记录在案；后续可加「老人端确认」提级。
- SSAID 在极少数设备 / 多用户 / 不同签名下可能重复或变化；以回退 UUID 兜底。
- 清库丢测试数据：测试期可接受。
