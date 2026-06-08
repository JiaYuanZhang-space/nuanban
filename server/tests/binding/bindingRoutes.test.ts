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
    expect(res.body.error).toBe('invalid code');
  });

  it('rejects binding to self with a distinct message', async () => {
    const me = await register(app, 'fp-me', '我');
    const res = await request(app)
      .post('/api/bindings')
      .set('Authorization', `Bearer ${me.token}`)
      .send({ elderCode: 'fp-me' });
    expect(res.status).toBe(400);
    expect(res.body.error).toBe('cannot bind to self');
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
