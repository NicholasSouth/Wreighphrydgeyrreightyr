const $ = id => document.getElementById(id);
let items = [];
let fridges = [];   // the account's fridges (the picker is filled by initFridgePicker)

async function load() {
  try {
    items = await api('inventory' + ($('showAll').checked ? '?all=1' : '') + fridgeQ($('showAll').checked ? '&' : '?'));
    if (!items.length && fridges.length === 0) {   // nothing shown because no fridge is linked
      $('rows').innerHTML = '<tr><td colspan="6" class="muted">No fridge is linked to your account. Link one under ' +
        '<a href="devices.jsp">My fridges</a> to see and manage your food.</td></tr>';
      return;
    }
    $('rows').innerHTML = items.length ? items.map(r =>
      '<tr><td><strong>' + esc(r.productName) + '</strong><div class="muted small-text">' +
      esc(r.brand || '') + ' ' + esc(r.barcode) + '</div></td>' +
      '<td>' + esc(r.category || '') + '</td>' +
      '<td>' + r.quantity + ' ' + esc(r.unit) + '</td>' +
      '<td>' + esc(r.expirationDate) + '</td>' +
      '<td>' + statusBadge(r.status, r.daysLeft) + '</td>' +
      '<td class="nowrap">' +
        '<button class="small" data-act="use" data-id="' + r.batchId + '"' + (r.quantity < 1 ? ' disabled' : '') + '>Use 1</button> ' +
        '<button class="small" data-act="edit" data-id="' + r.batchId + '">Edit</button> ' +
        '<button class="small danger" data-act="del" data-id="' + r.batchId + '">Delete</button></td></tr>').join('')
      : '<tr><td colspan="6" class="muted">This fridge is empty. Add food above or use Scan barcode.</td></tr>';
  } catch (e) {
    showMsg($('listMsg'), 'Could not load inventory: ' + e.message, false);
  }
}

function resetForm() {
  $('form').reset();
  $('batchId').value = '';
  $('barcode').disabled = false;
  $('formTitle').textContent = 'Add food';
  $('saveBtn').textContent = 'Add to fridge';
  $('cancelBtn').classList.add('hidden');
  $('unit').value = 'piece';
  $('quantity').value = 1;
}

// When the barcode is already in the catalog, fill in the name automatically
$('barcode').addEventListener('blur', async () => {
  if ($('batchId').value || !$('barcode').value.trim() || $('productName').value) return;
  try {
    const p = await api('products?barcode=' + encodeURIComponent($('barcode').value.trim()));
    $('productName').value = p.productName;
    $('brand').value = p.brand || '';
    $('category').value = p.category || '';
  } catch (e) { /* unknown barcode: the user types the name */ }
});

$('form').addEventListener('submit', async ev => {
  ev.preventDefault();
  const editing = $('batchId').value !== '';
  const body = {
    productName: $('productName').value, brand: $('brand').value, category: $('category').value,
    quantity: $('quantity').value, unit: $('unit').value, expirationDate: $('expirationDate').value
  };
  try {
    if (editing) {
      await api('inventory/' + $('batchId').value, { method: 'PUT', body });
      showMsg($('formMsg'), 'Saved.', true);
    } else {
      body.barcode = $('barcode').value.trim();
      const r = await api('inventory', { method: 'POST', body: withFridge(body) });
      showMsg($('formMsg'), r.merged ? 'Added to the existing batch with the same expiration date.' : 'Added.', true);
    }
    resetForm();
    load();
  } catch (e) {
    showMsg($('formMsg'), e.message, false);
  }
});

$('cancelBtn').addEventListener('click', () => { resetForm(); $('formMsg').className = 'msg'; });
$('showAll').addEventListener('change', load);

$('rows').addEventListener('click', async ev => {
  const btn = ev.target.closest('button[data-act]');
  if (!btn) return;
  const id = Number(btn.dataset.id);
  const item = items.find(r => r.batchId === id);
  try {
    if (btn.dataset.act === 'use') {
      const r = await api('scan-out', { method: 'POST', body: withFridge({ barcode: item.barcode, quantity: 1, batchId: id }) });
      showMsg($('listMsg'), 'Used 1 ' + item.productName + '. ' + r.remaining + ' left in total.', true);
    } else if (btn.dataset.act === 'del') {
      if (!confirm('Delete this batch of ' + item.productName + '?')) return;
      await api('inventory/' + id, { method: 'DELETE' });
      showMsg($('listMsg'), 'Deleted.', true);
    } else if (btn.dataset.act === 'edit') {
      $('batchId').value = id;
      $('barcode').value = item.barcode; $('barcode').disabled = true;
      $('productName').value = item.productName; $('brand').value = item.brand || '';
      $('category').value = item.category || ''; $('quantity').value = item.quantity;
      $('unit').value = item.unit; $('expirationDate').value = item.expirationDate;
      $('formTitle').textContent = 'Edit batch #' + id;
      $('saveBtn').textContent = 'Save changes';
      $('cancelBtn').classList.remove('hidden');
      window.scrollTo({ top: 0, behavior: 'smooth' });
      return;
    }
    load();
  } catch (e) {
    showMsg($('listMsg'), e.message, false);
  }
});

initFridgePicker(() => { resetForm(); load(); }).then(list => {
  fridges = list;
  load();
  setInterval(() => { if (!$('batchId').value) load(); }, 10000);
});
