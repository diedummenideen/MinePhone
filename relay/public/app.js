const $ = (id) => document.getElementById(id);
const EXAMPLE = {
  name: 'Hello', author: 'Your name', desc: 'My first app', color: '#ff9500', icon: 'letter', version: 1, start: 'home',
  pages: {
    home: { title: 'Hello World', items: [
      { type: 'heading', text: 'Welcome' }, { type: 'text', text: 'This is an app without code.' },
      { type: 'counter', text: 'Clicks' }, { type: 'divider' },
      { type: 'button', text: 'Go to info', goto: 'info' }, { type: 'link', text: 'Fabric', url: 'https://fabricmc.net/' } ] },
    info: { title: 'Info', items: [{ type: 'text', text: 'Second page.' }, { type: 'button', text: 'Back', goto: 'home' }] } } };
$('json').value = JSON.stringify(EXAMPLE, null, 2);
async function post(url) {
  const msg = $('msg');
  let body;
  try { body = JSON.parse($('json').value); } catch (e) { msg.className = 'msg err'; msg.textContent = 'Not valid JSON: ' + e.message; return; }
  const r = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
  const j = await r.json();
  msg.className = 'msg ' + (r.ok ? 'ok' : 'err');
  msg.textContent = r.ok ? (j.msg || 'Valid ✓') : j.error;
}
$('check').onclick = () => post('/api/validate');
$('send').onclick = () => post('/api/upload');
fetch('/api/apps').then((r) => r.json()).then((apps) => {
  const l = $('list'); l.textContent = apps.length ? '' : 'No apps yet.';
  for (const a of apps) {
    const d = document.createElement('div'); d.className = 'card app';
    const ic = document.createElement('div'); ic.className = 'ic'; ic.style.background = /^#[0-9a-f]{6}$/i.test(a.color) ? a.color : '#444'; ic.textContent = [...a.name][0];
    const t = document.createElement('div'); const b = document.createElement('b'); b.textContent = a.name;
    const s = document.createElement('small'); s.textContent = ` by ${a.author} · v${a.version}`;
    const p = document.createElement('div'); p.className = 'muted'; p.textContent = a.desc;
    t.append(b, s, p); d.append(ic, t); l.append(d);
  }
});
