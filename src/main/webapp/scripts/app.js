// Shared helpers for all pages.

/** Calls the Java backend. Paths are relative, so it works under any context path (/Wreighphrydgeyrreightyr). */
async function api(path, options) {
  const opts = Object.assign({ headers: { 'Content-Type': 'application/json' } }, options || {});
  if (opts.body && typeof opts.body !== 'string') opts.body = JSON.stringify(opts.body);
  const res = await fetch('api/' + path, opts);
  let data = null;
  try { data = await res.json(); } catch (e) { /* empty body */ }
  if (res.status === 401 && !path.startsWith('auth/')) {   // session ended: go to the login page
    location.href = 'login.jsp';
  }
  if (!res.ok) {
    const err = new Error((data && data.error) || res.statusText || 'Request failed');
    err.status = res.status;
    err.code = data && data.code;
    err.data = data;
    throw err;
  }
  return data;
}

/** Escape text before putting it in innerHTML (product names come from users). */
function esc(s) {
  return String(s == null ? '' : s).replace(/[&<>"']/g, c =>
    ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function showMsg(el, text, ok) {
  el.textContent = text;
  el.className = 'msg show ' + (ok ? 'ok' : 'err');
}

function statusBadge(status, daysLeft) {
  const text = status === 'expired' ? 'Expired'
    : status === 'expiring' ? (daysLeft === 0 ? 'Expires today' : 'Expires in ' + daysLeft + 'd')
    : status === 'depleted' ? 'Depleted' : 'Good';
  return '<span class="badge ' + esc(status) + '">' + text + '</span>';
}

// ---- Logged-in user in the top bar (not present on login.jsp) ----
(function () {
  const who = document.getElementById('who');
  const out = document.getElementById('logoutBtn');
  if (who) {
    api('auth/me').then(me => { who.textContent = me.email; }).catch(() => {});
  }
  if (out) {
    out.addEventListener('click', async () => {
      try { await api('auth/logout', { method: 'POST', body: {} }); } catch (e) { /* ignore */ }
      location.href = 'login.jsp';
    });
  }
})();

// ---- the selected fridge: shared by Dashboard, Inventory and Scan, remembered in this browser ----
function currentFridge() { try { return localStorage.getItem('fridge') || ''; } catch (e) { return ''; } }
function setCurrentFridge(id) { try { localStorage.setItem('fridge', String(id)); } catch (e) { /* private mode: ignore */ } }
/** "?device=3" / "&device=3" for GET requests ('' when no fridge is selected). */
function fridgeQ(sep) { const f = currentFridge(); return f ? sep + 'device=' + encodeURIComponent(f) : ''; }
/** Adds the selected fridge to the body of a POST request. */
function withFridge(body) { const f = currentFridge(); if (f) body.device = f; return body; }

/**
 * Loads the account's fridges and picks the one to show (the remembered one, else the first).
 * The picker (<div id="fridgeBar"> with <select id="fridgeSel">) appears only when there are 2 or more fridges.
 * onChange() is called when the person picks another fridge. Resolves to the list of fridges.
 */
async function initFridgePicker(onChange) {
  let list = [];
  try { list = await api('devices'); } catch (e) { return []; }
  if (!list.length) { setCurrentFridge(''); return list; }
  let cur = currentFridge();
  if (!list.some(d => String(d.id) === cur)) cur = String(list[0].id);
  setCurrentFridge(cur);
  const bar = document.getElementById('fridgeBar'), sel = document.getElementById('fridgeSel');
  if (bar && sel && list.length > 1) {
    sel.innerHTML = list.map(d => '<option value="' + Number(d.id) + '">' + esc(d.name || d.key) + '</option>').join('');
    sel.value = cur;
    sel.onchange = () => { setCurrentFridge(sel.value); if (onChange) onChange(); };
    bar.classList.remove('hidden');
  }
  return list;
}
