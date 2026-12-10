const $ = (id) => document.getElementById(id);
$('tok').value = sessionStorage.getItem('t') || '';
const api = (m, u) => fetch(u, { method: m, headers: { 'x-admin-token': $('tok').value } }).then(async (r) => { const j = await r.json(); if (!r.ok) throw new Error(j.error); return j; });
function btn(label, cls, fn) { const b = document.createElement('button'); b.textContent = label; b.className = cls; b.onclick = fn; return b; }
async function load() {
  sessionStorage.setItem('t', $('tok').value);
  try {
    const [p, a] = await Promise.all([api('GET', '/api/admin/pending'), api('GET', '/api/admin/approved')]);
    $('pending').textContent = p.length ? '' : 'Nothing to review.';
    for (const x of p) {
      const d = document.createElement('div'); d.className = 'card';
      const h = document.createElement('b'); h.textContent = `${x.app.name} by ${x.app.author}`;
      const pre = document.createElement('pre'); pre.textContent = JSON.stringify(x.app, null, 2); // textContent: kein HTML möglich
      d.append(h, pre, btn('Approve', '', () => api('POST', '/api/admin/approve/' + x.id).then(load).catch((e) => alert(e.message))),
        btn('Reject', 'red', () => api('POST', '/api/admin/reject/' + x.id).then(load)));
      $('pending').append(d);
    }
    $('approved').textContent = a.length ? '' : 'None.';
    for (const x of a) {
      const d = document.createElement('div'); d.className = 'card'; d.textContent = `${x.name} (${x.author}) `;
      d.append(btn('Remove', 'red', () => api('POST', '/api/admin/remove/' + x.id).then(load)));
      $('approved').append(d);
    }
  } catch (e) { $('pending').textContent = e.message; }
}
$('go').onclick = load;
