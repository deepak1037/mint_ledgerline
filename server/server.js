// Ledgerline server: the only place your Plaid keys and bank access tokens live.
// The phone app calls these endpoints with a shared app key. Transactions pass through; nothing is stored but tokens and sync cursors.
'use strict';
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const express = require('express');
const { Configuration, PlaidApi, PlaidEnvironments, Products, CountryCode } = require('plaid/legacy'); // the stable request/response client; plaid v51+ ships it under this path

const env = process.env;
const PORT = Number(env.PORT || 8787);
const APP_KEY = env.LEDGERLINE_APP_KEY || '';
const STORE = env.LEDGERLINE_STORE || path.join(__dirname, 'data', 'items.json.enc');
const PLAID_ENV = env.PLAID_ENV || 'sandbox';

if (APP_KEY.length < 24) {
  console.error('Set LEDGERLINE_APP_KEY to a long random string (at least 24 characters). The app sends it with every request.');
  process.exit(1);
}

const plaid = new PlaidApi(new Configuration({
  basePath: PlaidEnvironments[PLAID_ENV],
  baseOptions: { headers: { 'PLAID-CLIENT-ID': env.PLAID_CLIENT_ID || '', 'PLAID-SECRET': env.PLAID_SECRET || '' } },
}));

// ---- Token store, encrypted at rest with a key derived from the app key ----
const storeKey = crypto.scryptSync(APP_KEY, 'ledgerline-store-v1', 32);

function loadStore() {
  try {
    const buf = fs.readFileSync(STORE);
    const iv = buf.subarray(0, 12), tag = buf.subarray(12, 28), body = buf.subarray(28);
    const d = crypto.createDecipheriv('aes-256-gcm', storeKey, iv);
    d.setAuthTag(tag);
    return JSON.parse(Buffer.concat([d.update(body), d.final()]).toString('utf8'));
  } catch (e) {
    if (e.code === 'ENOENT') return { items: {} };
    throw new Error('Could not open the token store. Was LEDGERLINE_APP_KEY changed?');
  }
}

function saveStore(s) {
  fs.mkdirSync(path.dirname(STORE), { recursive: true, mode: 0o700 });
  const iv = crypto.randomBytes(12);
  const c = crypto.createCipheriv('aes-256-gcm', storeKey, iv);
  const body = Buffer.concat([c.update(JSON.stringify(s), 'utf8'), c.final()]);
  const tmp = STORE + '.tmp';
  fs.writeFileSync(tmp, Buffer.concat([iv, c.getAuthTag(), body]), { mode: 0o600 });
  fs.renameSync(tmp, STORE);
}

let store = loadStore();

// ---- HTTP ----
const app = express();
app.disable('x-powered-by');
app.use(express.json({ limit: '64kb' }));

app.get('/health', (_req, res) => res.json({ ok: true, env: PLAID_ENV }));

function authorized(req) {
  const got = Buffer.from((req.get('authorization') || '').replace(/^Bearer\s+/i, ''));
  const want = Buffer.from(APP_KEY);
  return got.length === want.length && crypto.timingSafeEqual(got, want);
}

app.use('/api', (req, res, next) => {
  if (!authorized(req)) return res.status(401).json({ error: 'Wrong app key' });
  next();
});

const wrap = (fn) => (req, res) => fn(req, res).catch((e) => {
  const p = e.response && e.response.data;
  console.error(req.path, p || e.message);
  const msg = p ? (p.display_message || p.error_message || p.error_code) : e.message;
  res.status(p && p.error_code === 'ITEM_LOGIN_REQUIRED' ? 409 : 500).json({ error: msg, code: p && p.error_code });
});

// Starts Plaid Link. With item_id it opens update mode, to fix a bank login that expired.
app.post('/api/link-token', wrap(async (req, res) => {
  const itemId = req.body && req.body.item_id;
  const request = {
    user: { client_user_id: 'ledgerline-owner' },
    client_name: 'Ledgerline',
    language: 'en',
    country_codes: [CountryCode.Us],
    android_package_name: env.ANDROID_PACKAGE || 'app.ledgerline',
  };
  if (itemId && store.items[itemId]) request.access_token = store.items[itemId].access_token;
  else request.products = [Products.Transactions];
  if (env.PLAID_WEBHOOK) request.webhook = env.PLAID_WEBHOOK;
  const r = await plaid.linkTokenCreate(request);
  res.json({ link_token: r.data.link_token });
}));

app.post('/api/exchange', wrap(async (req, res) => {
  const publicToken = req.body && req.body.public_token;
  if (!publicToken) return res.status(400).json({ error: 'public_token is required' });
  const r = await plaid.itemPublicTokenExchange({ public_token: publicToken });
  const accessToken = r.data.access_token, itemId = r.data.item_id;
  let institution = 'Bank';
  try {
    const item = await plaid.itemGet({ access_token: accessToken });
    const instId = item.data.item.institution_id;
    if (instId) institution = (await plaid.institutionsGetById({ institution_id: instId, country_codes: [CountryCode.Us] })).data.institution.name;
  } catch (e) { /* the name is only cosmetic */ }
  store.items[itemId] = { access_token: accessToken, cursor: null, institution, linked_at: new Date().toISOString() };
  saveStore(store);
  res.json({ item_id: itemId, institution });
}));

// Returns everything new since the last call for this bank login, plus current balances.
app.post('/api/sync', wrap(async (req, res) => {
  const itemId = req.body && req.body.item_id;
  const item = itemId && store.items[itemId];
  if (!item) return res.status(404).json({ error: 'This bank link is not on the server. Link it again.' });
  let cursor = item.cursor || undefined;
  const added = [], modified = [], removed = [];
  for (let page = 0; page < 50; page++) {
    const r = await plaid.transactionsSync({ access_token: item.access_token, cursor, count: 500 });
    added.push(...r.data.added);
    modified.push(...r.data.modified);
    removed.push(...r.data.removed.map((t) => t.transaction_id));
    cursor = r.data.next_cursor;
    if (!r.data.has_more) break;
  }
  const accounts = (await plaid.accountsGet({ access_token: item.access_token })).data.accounts;
  item.cursor = cursor;
  item.last_sync = new Date().toISOString();
  saveStore(store);
  const slim = (t) => ({
    transaction_id: t.transaction_id, pending_transaction_id: t.pending_transaction_id, account_id: t.account_id,
    date: t.date, authorized_date: t.authorized_date, name: t.name, merchant_name: t.merchant_name,
    amount: t.amount, pending: t.pending,
  });
  res.json({ institution: item.institution, accounts, added: added.map(slim), modified: modified.map(slim), removed });
}));

app.post('/api/remove', wrap(async (req, res) => {
  const itemId = req.body && req.body.item_id;
  const item = itemId && store.items[itemId];
  if (item) {
    try { await plaid.itemRemove({ access_token: item.access_token }); } catch (e) { /* already gone at Plaid */ }
    delete store.items[itemId];
    saveStore(store);
  }
  res.json({ ok: true });
}));

if (require.main === module) {
  app.listen(PORT, () => console.log(`Ledgerline server on :${PORT} (Plaid ${PLAID_ENV})`));
}
module.exports = { app };
