import assert from 'node:assert/strict';
import { test } from 'node:test';
import { listAll, request } from '../src/dashboard/api.js';
import { actionFor, modulePath } from '../src/operations/modules.js';

const owner = { id: 'farm-a', role: 'OWNER' };
const admin = { ...owner, role: 'ADMIN' };
const operator = { ...owner, role: 'OPERATOR' };

test('only authorized roles see critical actions on eligible records', () => {
  const sale = { id: 'sale', status: 'CONFIRMED', customerName: 'Cliente' };
  const lot = { id: 'lot', status: 'ACTIVE', code: 'L-1' };
  const user = { userId: 'user', username: 'admin', active: true, role: 'ADMIN' };
  assert.equal(actionFor(owner, 'Ventas', sale).idempotent, true);
  assert.equal(actionFor(admin, 'Ventas', sale), null);
  assert.equal(actionFor(operator, 'Lotes', lot), null);
  assert.equal(actionFor(admin, 'Lotes', lot).path, '/farms/farm-a/lots/lot/close');
  assert.equal(actionFor(owner, 'Lotes', { ...lot, status: 'CLOSED' }), null);
  assert.equal(actionFor(admin, 'Usuarios', user), null);
  assert.deepEqual(actionFor(owner, 'Usuarios', user).body, { role: 'ADMIN', active: false });
});

test('production and inventory queries retain their scope and filters', () => {
  const filters = { from: '2026-12-10', to: '2026-12-16', lotId: 'lot-a' };
  assert.equal(modulePath('farm-a', 'Producción', filters),
    '/farms/farm-a/lots/lot-a/daily-records?from=2026-12-10&to=2026-12-16');
  assert.equal(modulePath('farm-a', 'Inventario', filters),
    '/farms/farm-a/inventory?asOf=2026-12-16');
});

test('list pagination preserves existing filters and the access token', async (t) => {
  const urls = [];
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    urls.push(path);
    assert.equal(options.headers.Authorization, 'Bearer test-token');
    return Response.json({ items: [urls.length], nextCursor: urls.length === 1 ? 'page-2' : null });
  });
  assert.deepEqual(await listAll('/sales?from=2026-12-10&to=2026-12-16', { token: 'test-token' }), [1, 2]);
  assert.equal(urls[1], '/api/v1/sales?from=2026-12-10&to=2026-12-16&limit=100&cursor=page-2');
});

test('critical writes use the contracted method, payload, and idempotency key', async (t) => {
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    assert.equal(path, '/api/v1/farms/farm-a/sales/sale/void');
    assert.equal(options.method, 'POST');
    assert.equal(options.headers['Idempotency-Key'], 'stable-key');
    assert.deepEqual(JSON.parse(options.body), { reason: 'Corrección de prueba' });
    return Response.json({ status: 'VOIDED' });
  });
  await request('/farms/farm-a/sales/sale/void', {
    token: 'test-token', body: { reason: 'Corrección de prueba' }, idempotencyKey: 'stable-key',
  });
});
