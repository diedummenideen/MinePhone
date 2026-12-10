// Selbsttest: zwei Fake-Clients telefonieren (Audio-Frame wird weitergeleitet).
process.env.INSECURE = '1'; process.env.PORT = '18765'; process.env.KNOWN_FILE = require('os').tmpdir() + '/phone-known-' + Date.now() + '.json'; process.env.ADMIN_TOKEN = 'tok123'; process.env.DATA_DIR = require('fs').mkdtempSync(require('os').tmpdir() + '/phone-store-'); process.env.NUMBERS_FILE = require('os').tmpdir() + '/phone-test-numbers-' + Date.now() + '.json';
const assert = require('assert');
const wss = require('./server');
const WebSocket = require('ws');

function client(uuid, name) {
  const ws = new WebSocket('ws://localhost:18765'); const q = []; const waiters = [];
  ws.on('message', (d, bin) => {
    const v = bin ? d : JSON.parse(d.toString());
    const w = waiters.shift(); w ? w(v) : q.push(v);
  });
  const next = () => new Promise((r) => (q.length ? r(q.shift()) : waiters.push(r)));
  const expect = async (t) => { const m = await next(); assert.strictEqual(m.t, t, `erwartet ${t}, bekam ${JSON.stringify(m)}`); return m; };
  const open = new Promise((r) => ws.on('open', r));
  return { ws, next, expect, open, send: (o) => ws.send(JSON.stringify(o)),
    async login() { await open; await expect('hello'); send_auth(); await expect('ready'); } , _a: () => ({ t: 'auth', uuid, name }) };
  function send_auth() {}
}
(async () => {
  const a = client('11111111-1111-1111-1111-111111111111', 'Alice');
  const b = client('22222222-2222-2222-2222-222222222222', 'Bob');
  for (const c of [a, b]) { await c.open; await c.expect('hello'); c.send(c._a()); const r = await c.expect('ready'); assert.match(r.number, /^\d{3}-\d{3}-\d{4}$/); }
  a.send({ t: 'who' }); assert.strictEqual((await a.expect('users')).list.length, 2);

  a.send({ t: 'avatar', data: 'QUJD' });
  a.send({ t: 'call', to: '22222222-2222-2222-2222-222222222222', video: true });
  await a.expect('ringing');
  const inc = await b.expect('incoming'); const pic = await b.expect('pic'); assert.strictEqual(pic.data, 'QUJD'); assert.strictEqual(inc.name, 'Alice'); assert.strictEqual(inc.video, true);
  b.send({ t: 'accept' });
  await a.expect('connected'); await b.expect('connected');
  a.ws.send(Buffer.from([1, 9, 9, 9]));
  const frame = await b.next(); assert.deepStrictEqual([...frame], [1, 9, 9, 9]);

  const c = client('33333333-3333-3333-3333-333333333333', 'Carl');
  await c.open; await c.expect('hello'); c.send(c._a()); await c.expect('ready');
  c.send({ t: 'call', to: '11111111-1111-1111-1111-111111111111' });
  assert.strictEqual((await c.expect('end')).reason, 'busy');

  b.send({ t: 'end' }); assert.strictEqual((await a.expect('end')).reason, 'ended');
  a.send({ t: 'call', to: '22222222-2222-2222-2222-222222222222' }); await a.expect('ringing'); await b.expect('incoming');
  b.send({ t: 'decline', reason: 'dnd' }); assert.strictEqual((await a.expect('end')).reason, 'dnd');
  a.send({ t: 'call', to: '99999999-9999-9999-9999-999999999999' }); assert.strictEqual((await a.expect('end')).reason, 'offline');
  // ---- App-Store: Angriffe müssen scheitern, gültige Apps erst nach Freigabe sichtbar ----
  const H = 'http://localhost:18765';
  const post = (u, b, h = {}) => fetch(H + u, { method: 'POST', headers: { 'Content-Type': 'application/json', ...h }, body: typeof b === 'string' ? b : JSON.stringify(b) });
  const good = { name: 'T', author: 'A', desc: '', color: '#ff0000', icon: 'letter', version: 1, start: 'home',
    pages: { home: { title: 'H', items: [{ type: 'text', text: 'x' }, { type: 'link', text: 'l', url: 'https://fabricmc.net/' }, { type: 'button', text: 'b', goto: 'home' }] } } };
  const bad = (m) => JSON.parse(JSON.stringify(m(JSON.parse(JSON.stringify(good)))));
  const cases = {
    unknownField: bad((a) => (a.script = 'alert(1)', a)),
    jsLink: bad((a) => (a.pages.home.items[1].url = 'javascript:alert(1)', a)),
    httpLink: bad((a) => (a.pages.home.items[1].url = 'http://example.com/', a)),
    fileLink: bad((a) => (a.pages.home.items[1].url = 'file:///C:/Windows/system32/calc.exe', a)),
    ipLink: bad((a) => (a.pages.home.items[1].url = 'https://127.0.0.1/', a)),
    userinfo: bad((a) => (a.pages.home.items[1].url = 'https://evil.com@good.com/', a)),
    formatCode: bad((a) => (a.name = 'a§cb', a)),
    badType: bad((a) => (a.pages.home.items[0].type = 'script', a)),
    badGoto: bad((a) => (a.pages.home.items[2].goto = 'nope', a)),
    proto: JSON.parse('{"__proto__":{"x":1},"name":"a"}'),
    huge: bad((a) => (a.pages.home.items = Array(500).fill({ type: 'divider' }), a)),
  };
  for (const [k, v] of Object.entries(cases)) assert.strictEqual((await post('/api/upload', v)).status, 400, 'sollte abgelehnt werden: ' + k);
  assert.strictEqual((await post('/api/upload', '{not json')).status, 400);
  assert.strictEqual((await post('/api/upload', good)).status, 200);
  assert.deepStrictEqual(await (await fetch(H + '/api/apps')).json(), [], 'nicht freigegebene App darf nicht sichtbar sein');
  assert.strictEqual((await fetch(H + '/api/admin/pending', { headers: { 'x-admin-token': 'falsch' } })).status, 403);
  const pend = await (await fetch(H + '/api/admin/pending', { headers: { 'x-admin-token': 'tok123' } })).json();
  assert.strictEqual(pend.length, 1);
  assert.strictEqual((await post('/api/admin/approve/' + pend[0].id, '{}', { 'x-admin-token': 'tok123' })).status, 200);
  const list = await (await fetch(H + '/api/apps')).json();
  assert.strictEqual(list.length, 1); assert.strictEqual((await fetch(H + '/api/apps/' + list[0].id)).status, 200);
  assert.strictEqual((await fetch(H + '/api/apps/../../server.js')).status, 404);
  assert.strictEqual((await fetch(H + '/')).status, 200);
  console.log('relay test OK'); process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
