const $ = id => document.getElementById(id);
let mode = 'in';          // 'in' = add food, 'out' = remove food
let scanner = null;
let cameraOn = false;
let busy = false;         // ignore repeated detections of the same barcode

// ---------------------------------------------------------------- mode switch
function setMode(m) {
  mode = m;
  $('modeIn').className = m === 'in' ? 'on' : '';
  $('modeOut').className = m === 'out' ? 'on' : '';
  $('panel').classList.add('hidden');
  $('msg').className = 'msg';
}
$('modeIn').addEventListener('click', () => setMode('in'));
$('modeOut').addEventListener('click', () => setMode('out'));

// ---------------------------------------------------------------- camera
async function startCamera() {
  if (!window.isSecureContext || !navigator.mediaDevices) {
    $('camNote').textContent = 'The camera needs https:// or localhost. Type the barcode below instead, ' +
      'or see the guide (HTTPS section).';
    return;
  }
  try {
    if (!scanner) {
      scanner = new Html5Qrcode('reader', {
        formatsToSupport: [Html5QrcodeSupportedFormats.EAN_13, Html5QrcodeSupportedFormats.EAN_8,
          Html5QrcodeSupportedFormats.UPC_A, Html5QrcodeSupportedFormats.UPC_E,
          Html5QrcodeSupportedFormats.CODE_128, Html5QrcodeSupportedFormats.QR_CODE],
        verbose: false
      });
    }
    await scanner.start({ facingMode: 'environment' }, { fps: 10, qrbox: { width: 260, height: 140 } },
      code => onBarcode(code), () => { /* no code in this frame */ });
    cameraOn = true;
    $('camBtn').textContent = 'Stop camera';
    $('camNote').textContent = '';
  } catch (e) {
    $('camNote').textContent = 'Camera error: ' + (e && e.message ? e.message : e);
  }
}

async function stopCamera() {
  if (scanner && cameraOn) {
    try { await scanner.stop(); } catch (e) { /* already stopped */ }
  }
  cameraOn = false;
  $('camBtn').textContent = 'Start camera';
}

$('camBtn').addEventListener('click', () => cameraOn ? stopCamera() : startCamera());

$('manual').addEventListener('submit', ev => {
  ev.preventDefault();
  const code = $('code').value.trim();
  if (code) onBarcode(code);
});

// ---------------------------------------------------------------- after a barcode is read
let resumeCamera = false;

async function onBarcode(code) {
  if (busy) return;
  busy = true;
  $('code').value = code;
  $('msg').className = 'msg';
  resumeCamera = cameraOn;
  if (cameraOn) await stopCamera();   // freeze the camera while the user fills in the form

  try {
    let product = null;
    try { product = await api('products?barcode=' + encodeURIComponent(code)); }
    catch (e) { if (e.code !== 'UNKNOWN_PRODUCT') throw e; }

    if (mode === 'in') await showAddForm(code, product);
    else await showRemoveForm(code, product);
  } catch (e) {
    showMsg($('msg'), e.message, false);
  } finally {
    busy = false;
  }
}

function done(text) {
  $('panel').classList.add('hidden');
  showMsg($('msg'), text, true);
  $('code').value = '';
  if (resumeCamera) startCamera();
}

// ---------------------------------------------------------------- Scan IN
async function lookupOpenFoodFacts(code) {   // optional: needs internet, never required
  try {
    const ctl = new AbortController();
    const timer = setTimeout(() => ctl.abort(), 4000);
    const r = await fetch('https://world.openfoodfacts.org/api/v2/product/' + encodeURIComponent(code) +
      '.json?fields=product_name,brands,categories', { signal: ctl.signal });
    clearTimeout(timer);
    if (!r.ok) return null;
    const j = await r.json();
    if (j.status !== 1 || !j.product) return null;
    return {
      productName: j.product.product_name || '',
      brand: (j.product.brands || '').split(',')[0].trim(),
      category: (j.product.categories || '').split(',')[0].trim()
    };
  } catch (e) { return null; }
}

async function showAddForm(code, product) {
  let known = !!product;
  let info = product;
  if (!known) info = (await lookupOpenFoodFacts(code)) || { productName: '', brand: '', category: '' };

  $('panel').innerHTML =
    '<h2>Add food</h2>' +
    '<p class="muted">Barcode <strong>' + esc(code) + '</strong> &mdash; ' +
    (known ? 'recognized from your catalog.' : 'new product: please check the name (it is remembered for next time).') + '</p>' +
    '<form id="addForm" autocomplete="off">' +
    '<div class="row">' +
      '<div><label>Product name</label><input id="aName" required maxlength="150" value="' + esc(info.productName) + '"' + (known ? ' readonly' : '') + '></div>' +
      '<div><label>Brand</label><input id="aBrand" maxlength="100" value="' + esc(info.brand || '') + '"' + (known ? ' readonly' : '') + '></div>' +
      '<div><label>Category</label><input id="aCat" maxlength="60" value="' + esc(info.category || '') + '"' + (known ? ' readonly' : '') + '></div>' +
    '</div><div class="row">' +
      '<div><label>Quantity</label><input id="aQty" type="number" min="1" value="1" required></div>' +
      '<div><label>Unit</label><input id="aUnit" value="piece" maxlength="30" required></div>' +
      '<div><label>Expiration date</label><input id="aDate" type="date" required></div>' +
    '</div>' +
    '<button class="primary" type="submit">Add to fridge</button> ' +
    '<button type="button" id="aCancel">Cancel</button></form>';
  $('panel').classList.remove('hidden');
  $(known ? 'aQty' : 'aName').focus();

  $('aCancel').addEventListener('click', () => done('Cancelled.'));
  $('addForm').addEventListener('submit', async ev => {
    ev.preventDefault();
    try {
      const r = await api('inventory', { method: 'POST', body: withFridge({
        barcode: code, productName: $('aName').value, brand: $('aBrand').value, category: $('aCat').value,
        quantity: $('aQty').value, unit: $('aUnit').value, expirationDate: $('aDate').value }) });
      done('Added ' + $('aQty').value + ' x ' + $('aName').value + (r.merged ? ' (added to an existing batch).' : '.'));
    } catch (e) {
      showMsg($('msg'), e.message, false);
    }
  });
}

// ---------------------------------------------------------------- Scan OUT
async function showRemoveForm(code, product) {
  if (!product) {
    showMsg($('msg'), 'This barcode is not in your catalog, so it cannot be in the fridge.', false);
    $('panel').classList.add('hidden');
    return;
  }
  const batches = await api('inventory?barcode=' + encodeURIComponent(code) + fridgeQ('&'));
  if (!batches.length) {
    showMsg($('msg'), product.productName + ' is not in the fridge.', false);
    $('panel').classList.add('hidden');
    return;
  }
  const total = batches.reduce((s, b) => s + b.quantity, 0);
  $('panel').innerHTML =
    '<h2>Remove ' + esc(product.productName) + '</h2>' +
    '<p class="muted">' + total + ' in the fridge.</p>' +
    '<div class="table-wrap"><table><thead><tr><th>Batch</th><th>Qty</th><th>Expires</th><th>Status</th></tr></thead><tbody>' +
    batches.map(b => '<tr><td>#' + b.batchId + '</td><td>' + b.quantity + ' ' + esc(b.unit) + '</td><td>' +
      esc(b.expirationDate) + '</td><td>' + statusBadge(b.status, b.daysLeft) + '</td></tr>').join('') +
    '</tbody></table></div>' +
    '<form id="outForm"><div class="row">' +
      '<div><label>How many to remove</label><input id="oQty" type="number" min="1" max="' + total + '" value="1" required></div>' +
      '<div><label>From</label><select id="oBatch"><option value="">Earliest expiration first (FEFO)</option>' +
        batches.map(b => '<option value="' + b.batchId + '">Batch #' + b.batchId + ' (' + esc(b.expirationDate) + ')</option>').join('') +
      '</select></div></div>' +
    '<button class="primary" type="submit">Remove</button> ' +
    '<button type="button" id="oAll">Remove all (' + total + ')</button> ' +
    '<button type="button" id="oCancel">Cancel</button></form>';
  $('panel').classList.remove('hidden');

  async function send(body) {
    try {
      const r = await api('scan-out', { method: 'POST', body: withFridge(body) });
      done('Removed ' + r.removed + ' x ' + r.product + '. ' + r.remaining + ' left.');
    } catch (e) {
      showMsg($('msg'), e.message, false);
    }
  }
  $('outForm').addEventListener('submit', ev => {
    ev.preventDefault();
    const body = { barcode: code, quantity: $('oQty').value };
    if ($('oBatch').value) body.batchId = $('oBatch').value;
    send(body);
  });
  $('oAll').addEventListener('click', () => send({ barcode: code, all: true }));
  $('oCancel').addEventListener('click', () => done('Cancelled.'));
}

initFridgePicker();
