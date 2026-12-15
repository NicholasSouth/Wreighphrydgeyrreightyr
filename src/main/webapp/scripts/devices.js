const $ = id => document.getElementById(id);

async function load() {
  try {
    const rows = await api('devices');
    $('rows').innerHTML = rows.length
      ? rows.map(d => '<tr><td>' + esc(d.name || 'Fridge') + '</td><td><code>' + esc(d.key) + '</code></td><td>'
          + esc(d.lastSeen || 'never') + '</td><td><button class="small danger" data-id="' + Number(d.id)
          + '" data-name="' + esc(d.name || 'this fridge') + '">Unlink</button></td></tr>').join('')
      : '<tr><td colspan="4" class="muted">No fridge linked yet.</td></tr>';
  } catch (e) {
    $('rows').innerHTML = '<tr><td colspan="4" class="muted">' + esc(e.message) + '</td></tr>';
  }
}

$('form').addEventListener('submit', async e => {
  e.preventDefault();
  try {
    await api('devices', { method: 'POST', body: { productKey: $('productKey').value.trim(), name: $('name').value.trim() } });
    showMsg($('formMsg'), 'Linked. Readings from this fridge now go to your account.', true);
    $('form').reset();
    load();
  } catch (err) {
    showMsg($('formMsg'), err.message, false);
  }
});

$('rows').addEventListener('click', async ev => {
  const btn = ev.target.closest('button[data-id]');
  if (!btn) return;
  if (!confirm('Unlink ' + btn.dataset.name + '? It will stop sending data to your account until you link it again.')) return;
  try {
    await api('devices/' + btn.dataset.id, { method: 'DELETE' });
    showMsg($('formMsg'), 'Unlinked. The key is free again: you can link it again, here or on another account.', true);
    load();
  } catch (err) {
    showMsg($('formMsg'), err.message, false);
  }
});

load();
