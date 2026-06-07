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
      .send({ role: 'elder', name: '奶奶' });
    expect(res.status).toBe(200);
    expect(res.body.deviceId).toBeTruthy();
    expect(res.body.token).toBeTruthy();
  });

  it('rejects register with bad role', async () => {
    const res = await request(app)
      .post('/api/devices/register')
      .send({ role: 'robot', name: 'x' });
    expect(res.status).toBe(400);
  });

  it('full pairing flow over HTTP', async () => {
    const elder = (await request(app).post('/api/devices/register')
      .send({ role: 'elder', name: '奶奶' })).body;
    const helper = (await request(app).post('/api/devices/register')
      .send({ role: 'helper', name: '儿子' })).body;

    const pair = await request(app)
      .post('/api/pairing/start')
      .set('Authorization', `Bearer ${elder.token}`)
      .send();
    expect(pair.status).toBe(200);
    expect(pair.body.code).toMatch(/^[A-Z0-9]{6}$/);

    const bind = await request(app)
      .post('/api/bindings')
      .set('Authorization', `Bearer ${helper.token}`)
      .send({ code: pair.body.code });
    expect(bind.status).toBe(200);
    expect(bind.body.elderId).toBe(elder.deviceId);

    const peers = await request(app)
      .get('/api/peers')
      .set('Authorization', `Bearer ${helper.token}`);
    expect(peers.status).toBe(200);
    expect(peers.body.peers).toEqual([
      { deviceId: elder.deviceId, name: '奶奶', role: 'elder' },
    ]);
  });

  it('rejects unauthenticated pairing start', async () => {
    const res = await request(app).post('/api/pairing/start').send();
    expect(res.status).toBe(401);
  });

  it('rejects binding with bad code', async () => {
    const helper = (await request(app).post('/api/devices/register')
      .send({ role: 'helper', name: '儿子' })).body;
    const res = await request(app)
      .post('/api/bindings')
      .set('Authorization', `Bearer ${helper.token}`)
      .send({ code: 'BADXYZ' });
    expect(res.status).toBe(400);
  });

  it('DELETE /api/bindings/:peerId removes a binding', async () => {
    const elder = (await request(app).post('/api/devices/register')
      .send({ role: 'elder', name: '奶奶' })).body;
    const helper = (await request(app).post('/api/devices/register')
      .send({ role: 'helper', name: '儿子' })).body;
    const pair = await request(app).post('/api/pairing/start')
      .set('Authorization', `Bearer ${elder.token}`).send();
    await request(app).post('/api/bindings')
      .set('Authorization', `Bearer ${helper.token}`).send({ code: pair.body.code });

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
