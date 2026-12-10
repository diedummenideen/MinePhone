// App-Store des Relays. Apps sind reine DATEN (JSON), nie Code: es gibt keinen Weg, etwas auszuführen.
// Jede Upload-App wird streng gegen ein festes Schema geprüft (unbekannte Felder -> Ablehnung), in kanonischer
// Form gespeichert und erscheint erst nach Freigabe durch den Admin.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const DIR = process.env.DATA_DIR || __dirname;
const PENDING = path.join(DIR, 'apps', 'pending');
const APPROVED = path.join(DIR, 'apps', 'approved');
fs.mkdirSync(PENDING, { recursive: true });
fs.mkdirSync(APPROVED, { recursive: true });

const ICONS = ['letter', 'handset', 'camera', 'person', 'gear', 'clock', 'mic', 'speaker', 'flip', 'plus', 'back'];
const MAX_BYTES = 40000, MAX_PAGES = 12, MAX_ITEMS = 40;
const ID_RE = /^[a-f0-9]{16}$/, PAGE_RE = /^[a-z0-9_]{1,16}$/, COLOR_RE = /^#[0-9a-fA-F]{6}$/;

const isObj = (o) => o && typeof o === 'object' && !Array.isArray(o);
function only(o, keys, where) {
  for (const k of Object.keys(o)) if (!keys.includes(k)) throw new Error(`${where}: unknown field "${k}"`);
}
function str(o, k, min, max, where) {
  const v = o[k];
  if (typeof v !== 'string') throw new Error(`${where}.${k} is missing or not text`);
  const s = v.normalize('NFC').trim();
  const len = [...s].length;
  if (len < min || len > max) throw new Error(`${where}.${k}: ${min}-${max} characters allowed`);
  if (/[\u0000-\u001f\u007f-\u009f‪-‮⁦-⁩§]/.test(s)) throw new Error(`${where}.${k}: control/format characters not allowed`);
  return s;
}
function url(v, where) {
  if (typeof v !== 'string' || v.length > 200) throw new Error(`${where}: invalid URL`);
  let u;
  try { u = new URL(v); } catch { throw new Error(`${where}: invalid URL`); }
  const h = u.hostname;
  if (u.protocol !== 'https:' || u.username || u.password || u.port) throw new Error(`${where}: only https links without login/port`);
  if (!h.includes('.') || /^[\d.]+$/.test(h) || h.includes(':') || h.endsWith('.local') || h.endsWith('.internal') || h === 'localhost' || h.startsWith('xn--') || h.includes('.xn--'))
    throw new Error(`${where}: domain not allowed`);
  if (/[\u0000-\u001f\u007f-\u009f\s]/.test(v)) throw new Error(`${where}: invalid URL`);
  return u.toString();
}

/** Validates and normalizes an app definition. Throws Error with a readable message. */
function validateApp(a) {
  if (!isObj(a)) throw new Error('App must be a JSON object');
  only(a, ['name', 'author', 'desc', 'color', 'icon', 'version', 'start', 'pages'], 'app');
  const out = { name: str(a, 'name', 1, 20, 'app'), author: str(a, 'author', 1, 20, 'app'), desc: str(a, 'desc', 0, 120, 'app') };
  if (typeof a.color !== 'string' || !COLOR_RE.test(a.color)) throw new Error('app.color must look like #RRGGBB');
  out.color = a.color.toLowerCase();
  if (!ICONS.includes(a.icon)) throw new Error('app.icon must be one of: ' + ICONS.join(', ') + '');
  out.icon = a.icon;
  if (!Number.isInteger(a.version) || a.version < 1 || a.version > 999) throw new Error('app.version: integer 1-999');
  out.version = a.version;
  if (!isObj(a.pages)) throw new Error('app.pages missing');
  const names = Object.keys(a.pages);
  if (names.length < 1 || names.length > MAX_PAGES) throw new Error(`1-${MAX_PAGES} pages allowed`);
  for (const n of names) if (!PAGE_RE.test(n)) throw new Error(`Page name "${n}": only a-z, 0-9, _ (max 16)`);
  if (typeof a.start !== 'string' || !names.includes(a.start)) throw new Error('app.start must be an existing page');
  out.start = a.start;
  out.pages = {};
  for (const n of names) {
    const p = a.pages[n];
    if (!isObj(p)) throw new Error(`Page ${n} invalid`);
    only(p, ['title', 'items'], `pages.${n}`);
    if (!Array.isArray(p.items) || p.items.length > MAX_ITEMS) throw new Error(`pages.${n}.items: list with at most ${MAX_ITEMS} entries`);
    const items = p.items.map((it, i) => {
      const w = `pages.${n}.items[${i}]`;
      if (!isObj(it)) throw new Error(`${w} invalid`);
      switch (it.type) {
        case 'heading': only(it, ['type', 'text'], w); return { type: 'heading', text: str(it, 'text', 1, 40, w) };
        case 'text': only(it, ['type', 'text'], w); return { type: 'text', text: str(it, 'text', 1, 200, w) };
        case 'divider': only(it, ['type'], w); return { type: 'divider' };
        case 'counter': only(it, ['type', 'text'], w); return { type: 'counter', text: str(it, 'text', 1, 30, w) };
        case 'button': {
          only(it, ['type', 'text', 'goto'], w);
          if (typeof it.goto !== 'string' || !names.includes(it.goto)) throw new Error(`${w}.goto: unknown page`);
          return { type: 'button', text: str(it, 'text', 1, 30, w), goto: it.goto };
        }
        case 'link': only(it, ['type', 'text', 'url'], w); return { type: 'link', text: str(it, 'text', 1, 30, w), url: url(it.url, w + '.url') };
        default: throw new Error(`${w}.type must be heading, text, button, link, counter or divider`);
      }
    });
    out.pages[n] = { title: str(p, 'title', 1, 24, `pages.${n}`), items };
  }
  if (Buffer.byteLength(JSON.stringify(out)) > MAX_BYTES) throw new Error('App too large (max 40 KB)');
  return out;
}

const read = (dir, id) => JSON.parse(fs.readFileSync(path.join(dir, id + '.json'), 'utf8'));
const ids = (dir) => fs.readdirSync(dir).filter((f) => f.endsWith('.json')).map((f) => f.slice(0, -5)).filter((i) => ID_RE.test(i));
const meta = (id, a) => ({ id, name: a.name, author: a.author, desc: a.desc, color: a.color, icon: a.icon, version: a.version });

const uploads = new Map(); // ip -> [timestamps]
function rateOk(ip) {
  const now = Date.now(), l = (uploads.get(ip) || []).filter((t) => now - t < 3600000);
  if (l.length >= 5) return false;
  l.push(now); uploads.set(ip, l);
  return true;
}

let adminToken = process.env.ADMIN_TOKEN;
const tokenFile = path.join(DIR, 'admin_token.txt');
if (!adminToken) {
  try { adminToken = fs.readFileSync(tokenFile, 'utf8').trim(); } catch { adminToken = crypto.randomBytes(16).toString('hex'); fs.writeFileSync(tokenFile, adminToken); }
}
const isAdmin = (req) => {
  const a = Buffer.from(String(req.headers['x-admin-token'] || '')), b = Buffer.from(adminToken);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
};

const PUBLIC = path.join(__dirname, 'public');
const STATIC = { '/': ['index.html', 'text/html'], '/admin': ['admin.html', 'text/html'], '/style.css': ['style.css', 'text/css'], '/app.js': ['app.js', 'text/javascript'], '/admin.js': ['admin.js', 'text/javascript'] };

function handle(req, res, ip) {
  const send = (code, body, type = 'application/json') => {
    res.writeHead(code, { 'Content-Type': type + '; charset=utf-8', 'X-Content-Type-Options': 'nosniff', 'Cache-Control': 'no-store',
      'Content-Security-Policy': "default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'" });
    res.end(typeof body === 'string' ? body : JSON.stringify(body));
  };
  const json = (code, o) => send(code, o);
  const body = () => new Promise((resolve, reject) => {
    let b = '';
    req.on('data', (d) => { b += d; if (b.length > 60000) { reject(new Error('too large')); req.destroy(); } });
    req.on('end', () => { try { resolve(JSON.parse(b)); } catch { reject(new Error('not valid JSON')); } });
  });
  const u = req.url.split('?')[0];
  const m = /^\/api\/apps\/([a-f0-9]{16})$/.exec(u);

  if (req.method === 'GET' && STATIC[u]) return send(200, fs.readFileSync(path.join(PUBLIC, STATIC[u][0]), 'utf8'), STATIC[u][1]);
  if (req.method === 'GET' && u === '/api/apps') return json(200, ids(APPROVED).map((i) => meta(i, read(APPROVED, i))));
  if (req.method === 'GET' && m && fs.existsSync(path.join(APPROVED, m[1] + '.json'))) return json(200, { id: m[1], ...read(APPROVED, m[1]) });
  if (req.method === 'POST' && (u === '/api/validate' || u === '/api/upload')) {
    return body().then((b) => {
      const app = validateApp(b);
      if (u === '/api/validate') return json(200, { ok: true });
      if (!rateOk(ip)) return json(429, { error: 'Too many uploads, try again later' });
      if (ids(PENDING).length >= 200) return json(503, { error: 'Queue full' });
      const id = crypto.randomBytes(8).toString('hex');
      fs.writeFileSync(path.join(PENDING, id + '.json'), JSON.stringify(app));
      json(200, { ok: true, msg: 'Submitted! It becomes visible after admin approval.' });
    }).catch((e) => json(400, { error: e.message }));
  }
  if (u.startsWith('/api/admin/')) {
    if (!isAdmin(req)) return json(403, { error: 'Wrong admin token' });
    if (req.method === 'GET' && u === '/api/admin/pending') return json(200, ids(PENDING).map((i) => ({ id: i, app: read(PENDING, i) })));
    if (req.method === 'GET' && u === '/api/admin/approved') return json(200, ids(APPROVED).map((i) => meta(i, read(APPROVED, i))));
    const a = /^\/api\/admin\/(approve|reject|remove)\/([a-f0-9]{16})$/.exec(u);
    if (req.method === 'POST' && a) {
      const [, act, id] = a, from = act === 'remove' ? APPROVED : PENDING, f = path.join(from, id + '.json');
      if (!fs.existsSync(f)) return json(404, { error: 'not found' });
      if (act === 'approve') {
        const app = validateApp(read(PENDING, id)); // erneut prüfen, falls das Schema strenger wurde
        fs.writeFileSync(path.join(APPROVED, id + '.json'), JSON.stringify(app));
      }
      fs.unlinkSync(f);
      return json(200, { ok: true });
    }
  }
  json(404, { error: 'not found' });
}

module.exports = { handle, validateApp, adminToken: () => adminToken, PENDING, APPROVED };
