// Smoke test without Plaid credentials: auth, validation and the encrypted store.
'use strict';
const assert = require('node:assert');
const os = require('node:os');
const path = require('node:path');
const fs = require('node:fs');
process.env.LEDGERLINE_APP_KEY = 'test-key-0123456789abcdefghij';
process.env.LEDGERLINE_STORE = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'll-')), 'items.json.enc');
const { app } = require('./server');

(async () => {
  const srv = app.listen(0);
  const base = `http://127.0.0.1:${srv.address().port}`;
  const call = (p, body, key) => fetch(base + p, { method: body ? 'POST' : 'GET', headers: { 'content-type': 'application/json', ...(key ? { authorization: `Bearer ${key}` } : {}) }, body: body ? JSON.stringify(body) : undefined });
  assert.equal((await call('/health')).status, 200);
  assert.equal((await call('/api/sync', { item_id: 'x' })).status, 401);
  assert.equal((await call('/api/sync', { item_id: 'x' }, 'wrong')).status, 401);
  assert.equal((await call('/api/sync', { item_id: 'x' }, process.env.LEDGERLINE_APP_KEY)).status, 404);
  assert.equal((await call('/api/exchange', {}, process.env.LEDGERLINE_APP_KEY)).status, 400);
  assert.equal((await call('/api/remove', { item_id: 'nope' }, process.env.LEDGERLINE_APP_KEY)).status, 200);
  srv.close();
  console.log('server smoke test passed');
})().catch((e) => { console.error(e); process.exit(1); });
