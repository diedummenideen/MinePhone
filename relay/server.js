// Relay für den Phone-Mod: Signalisierung (JSON) + Medien-Weiterleitung (binär) zwischen zwei Spielern.
// Start:  npm install && npm start     (INSECURE=1 überspringt die Mojang-Prüfung, nur zum Testen / Offline-Accounts)
const { WebSocketServer } = require('ws');
const http = require('http');
const store = require('./store');
const https = require('https');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const PORT = +process.env.PORT || 45590;
const INSECURE = process.env.INSECURE === '1';
const RING_MS = 45000;
// Konten, die ALLE Spieler (auch gerade offline) als Kontakte sehen: 2Raptrix, Raptrix_
const VIP = new Set(['0b1792ef-4291-452e-b7b7-6489dd7d1d77', 'ac61b63c-d367-4514-9483-7e8e5b2a2436']);
const KNOWN_FILE = process.env.KNOWN_FILE || path.join(__dirname, 'known_users.json');
let known = {};
try { known = JSON.parse(fs.readFileSync(KNOWN_FILE, 'utf8')); } catch { /* first start */ }
const pics = new Map(); // uuid -> base64-JPEG (Profilbild, nur im Speicher; Clients senden es beim Verbinden neu)
const users = new Map(); // uuid -> { ws, uuid, name, number, call }

const send = (ws, o) => ws.readyState === 1 && ws.send(JSON.stringify(o));
// Jeder Spieler bekommt einmalig eine zufällige, eindeutige Nummer (NNN-NNN-NNNN), gespeichert in numbers.json.
const NUM_FILE = process.env.NUMBERS_FILE || path.join(__dirname, 'numbers.json');
let nums = {};
try { nums = JSON.parse(fs.readFileSync(NUM_FILE, 'utf8')); } catch { /* erster Start */ }
function numberOf(uuid) {
  if (nums[uuid]) return nums[uuid];
  const used = new Set(Object.values(nums));
  let n;
  do { const d = String(crypto.randomInt(1e9, 1e10)); n = `${d.slice(0, 3)}-${d.slice(3, 6)}-${d.slice(6)}`; } while (used.has(n));
  nums[uuid] = n;
  fs.writeFileSync(NUM_FILE, JSON.stringify(nums, null, 1));
  return n;
}

// Mojang prüft, dass der Client wirklich diese UUID besitzt (Client ruft joinServer mit dem Nonce auf).
function verify(name, nonce, uuid) {
  if (INSECURE) return Promise.resolve(true);
  return new Promise((resolve) => {
    https.get(`https://sessionserver.mojang.com/session/minecraft/hasJoined?username=${encodeURIComponent(name)}&serverId=${nonce}`, (res) => {
      let b = '';
      res.on('data', (d) => (b += d));
      res.on('end', () => {
        try { resolve(res.statusCode === 200 && JSON.parse(b).id === uuid.replace(/-/g, '')); } catch { resolve(false); }
      });
    }).on('error', () => resolve(false));
  });
}

function endCall(u, reason) {
  const c = u.call;
  if (!c) return;
  clearTimeout(c.timer);
  const peer = users.get(c.peer);
  u.call = null;
  if (peer && peer.call && peer.call.peer === u.uuid) {
    peer.call = null;
    send(peer.ws, { t: 'end', reason });
  }
}

const server = http.createServer((req, res) => {
  try { store.handle(req, res, req.socket.remoteAddress); } catch (e) { res.writeHead(500); res.end(); }
});
const wss = new WebSocketServer({ server, maxPayload: 262144 });
server.listen(PORT);

wss.on('connection', (ws) => {
  const nonce = crypto.randomBytes(16).toString('hex');
  let u = null;
  send(ws, { t: 'hello', nonce });
  const authTimeout = setTimeout(() => !u && ws.close(), 10000);

  ws.on('message', async (data, isBinary) => {
    if (isBinary) { // Audio/Pose nur während eines aktiven Gesprächs weiterleiten
      const peer = u && u.call && u.call.state === 'active' && users.get(u.call.peer);
      if (peer) peer.ws.send(data, { binary: true });
      return;
    }
    let m;
    try { m = JSON.parse(data.toString()); } catch { return; }

    if (m.t === 'auth') {
      if (u) return;
      if (!/^[0-9a-f-]{36}$/i.test(m.uuid || '') || !/^\w{1,16}$/.test(m.name || '')) return ws.close();
      const uuid = m.uuid.toLowerCase();
      if (!(await verify(m.name, nonce, uuid))) { send(ws, { t: 'error', msg: 'Mojang verification failed' }); return ws.close(); }
      clearTimeout(authTimeout);
      const old = users.get(uuid);
      if (old) { endCall(old, 'ended'); old.ws.close(); }
      u = { ws, uuid, name: m.name, number: numberOf(uuid), call: null };
      users.set(uuid, u);
      if (known[uuid] !== m.name) { known[uuid] = m.name; fs.writeFileSync(KNOWN_FILE, JSON.stringify(known, null, 1)); }
      return send(ws, { t: 'ready', number: u.number, vip: VIP.has(uuid) });
    }
    if (!u) return;

    switch (m.t) {
      case 'avatar':
        if (typeof m.data === 'string' && m.data.length <= 40000 && /^[A-Za-z0-9+/=]*$/.test(m.data)) m.data ? pics.set(u.uuid, m.data) : pics.delete(u.uuid);
        return;
      case 'who':
        return send(ws, { t: 'users', list: [...users.values()].map((x) => ({ uuid: x.uuid, name: x.name, number: x.number })),
          ...(VIP.has(u.uuid) ? { known: Object.entries(known).map(([uuid, name]) => ({ uuid, name })) } : {}) });
      case 'call': {
        const peer = users.get(String(m.to).toLowerCase());
        if (u.call) return send(ws, { t: 'end', reason: 'busy' });
        if (!peer || peer === u) return send(ws, { t: 'end', reason: 'offline' });
        if (peer.call) return send(ws, { t: 'end', reason: 'busy' });
        const timer = setTimeout(() => { endCall(u, 'missed'); send(ws, { t: 'end', reason: 'missed' }); }, RING_MS);
        u.call = { peer: peer.uuid, state: 'out', timer };
        peer.call = { peer: u.uuid, state: 'in', timer };
        send(peer.ws, { t: 'incoming', from: u.uuid, name: u.name, video: !!m.video });
        if (pics.has(u.uuid)) send(peer.ws, { t: 'pic', uuid: u.uuid, data: pics.get(u.uuid) });
        if (pics.has(peer.uuid)) send(ws, { t: 'pic', uuid: peer.uuid, data: pics.get(peer.uuid) });
        return send(ws, { t: 'ringing' });
      }
      case 'accept': {
        if (!u.call || u.call.state !== 'in') return;
        const peer = users.get(u.call.peer);
        clearTimeout(u.call.timer);
        u.call.state = 'active';
        peer.call.state = 'active';
        send(peer.ws, { t: 'connected' });
        return send(ws, { t: 'connected' });
      }
      case 'decline': {
        if (!u.call || u.call.state !== 'in') return;
        return endCall(u, m.reason === 'dnd' ? 'dnd' : 'declined');
      }
      case 'end':
        return endCall(u, 'ended');
    }
  });

  ws.on('close', () => {
    clearTimeout(authTimeout);
    if (u && users.get(u.uuid) === u) { endCall(u, 'ended'); users.delete(u.uuid); }
  });
});

console.log(`App-Store/Website: http://localhost:${PORT}/   Admin: /admin   Token: ${store.adminToken()}`);
console.log(`Phone relay on :${PORT}${INSECURE ? ' (INSECURE: no Mojang verification)' : ''}`);
module.exports = wss;
