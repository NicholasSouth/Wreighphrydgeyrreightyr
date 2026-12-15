let chart = null;
const reduceMotion = window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches;

/** Reads a color token (see styles/style.css) so the chart follows the theme and accent. */
function token(name) { return getComputedStyle(document.documentElement).getPropertyValue(name).trim(); }
/** "#rrggbb" + alpha -> "rgba(...)" (the tokens are written as hex). */
function withAlpha(hex, a) {
  const m = /^#([0-9a-f]{6})/i.exec(hex);
  if (!m) return hex;
  const n = parseInt(m[1], 16);
  return 'rgba(' + (n >> 16) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + a + ')';
}

function paintChart() {
  if (!chart) return;
  const accent = token('--accent'), bad = token('--bad'), muted = token('--text-muted'), grid = token('--border');
  const t = chart.data.datasets[0], lim = chart.data.datasets[1];
  t.borderColor = accent; t.backgroundColor = withAlpha(accent, 0.14);
  lim.borderColor = bad;
  chart.options.scales.x.ticks.color = muted; chart.options.scales.x.grid.color = grid;
  chart.options.scales.y.ticks.color = muted; chart.options.scales.y.grid.color = grid;
  chart.options.scales.y.title.color = muted;
  chart.options.plugins.legend.labels.color = muted;
  chart.update('none');
}

function buildChart() {
  chart = new Chart(document.getElementById('chart'), {
    type: 'line',
    data: {
      labels: [],
      datasets: [
        { label: 'Temperature (°C)', data: [], fill: true, tension: 0.25, pointRadius: 0, spanGaps: true, borderWidth: 2.5 },
        { label: 'Limit', data: [], borderDash: [6, 4], pointRadius: 0, fill: false, borderWidth: 1.5 }
      ]
    },
    options: {
      responsive: true, maintainAspectRatio: false,
      animation: reduceMotion ? false : { duration: 700, easing: 'easeOutQuart' },
      scales: {
        y: { title: { display: true, text: '°C' }, grid: {}, ticks: {} },
        x: { ticks: { maxTicksLimit: 8 }, grid: {} }
      },
      plugins: { legend: { position: 'bottom' } }
    }
  });
  paintChart();
}
window.addEventListener('themechange', paintChart);

async function loadHistory() {
  try {
    const h = await api('history?hours=' + document.getElementById('range').value + fridgeQ('&'));
    const long = h.hours > 6;
    chart.data.labels = h.points.map(p => long ? p.t.substring(5, 16) : p.t.substring(11, 19));
    chart.data.datasets[0].data = h.points.map(p => p.temperature);
    chart.data.datasets[1].data = h.points.map(() => h.limit);
    chart.update();
  } catch (e) { /* the status tile already shows connection problems */ }
}

function setTile(id, text, cls) {
  const el = document.getElementById(id);
  const changed = el.textContent !== text;
  el.textContent = text;
  el.className = 'value ' + (cls || '');
  if (changed && !reduceMotion) {            // small pop only when the number really changed
    el.classList.remove('bump'); void el.offsetWidth; el.classList.add('bump');
  }
}

/** Fill = temperature, tick = the limit. Scale runs from 0 to 1.5 x limit. */
function setGauge(temp, limit, cls) {
  const g = document.getElementById('tempGauge');
  if (!g) return;
  const max = limit * 1.5;
  const pct = temp == null || !(max > 0) ? 0 : Math.max(0, Math.min(100, temp / max * 100));
  g.style.setProperty('--pct', pct.toFixed(1));
  g.style.setProperty('--limit', (100 / 1.5).toFixed(1));
  g.className = 'gauge ' + (cls || '');
}

async function loadStatus() {
  const banner = document.getElementById('banner');
  try {
    const s = await api('status' + fridgeQ('?'));
    if (!s.hasData) {
      setTile('temp', '--', 'off'); setGauge(null, 0, 'off'); setTile('door', '--', 'off'); setTile('online', 'No data', 'off');
      document.getElementById('onlineSub').textContent = s.fridgeLinked ? 'Waiting for the ESP32' : 'No fridge linked';
      banner.className = 'banner off show';
      banner.textContent = s.fridgeLinked
        ? 'No sensor data received yet. Is your fridge linked under "My fridges" with its product key?'
        : 'No fridge is linked to your account. Link one under "My fridges" to see your data again.';
      return;
    }
    const tempHigh = s.temperature != null && s.temperature > s.tempLimit;
    const tempCls = s.state === 'TEMPERATURE_ALARM' ? 'bad' : tempHigh ? 'warn' : 'ok';
    setTile('temp', s.temperature == null ? '--' : s.temperature.toFixed(1) + ' °C', tempCls);
    setGauge(s.temperature, s.tempLimit, tempCls);
    document.getElementById('tempSub').textContent = s.sensorError
      ? 'Probe error' : 'Limit ' + s.tempLimit + ' °C';
    setTile('door', s.doorOpen ? 'OPEN' : 'Closed',
            s.state === 'DOOR_ALARM' ? 'bad' : s.doorOpen ? 'warn' : 'ok');
    document.getElementById('doorSub').textContent = s.doorOpen ? 'Open for ' + s.doorOpenSeconds + ' s' : ' ';
    setTile('online', s.online ? 'Online' : 'Offline', s.online ? 'ok' : 'bad');
    document.getElementById('onlineSub').textContent = 'Last data ' + s.ageSeconds + ' s ago';

    const msgs = {
      TEMPERATURE_ALARM: ['bad', 'Temperature has been above ' + s.tempLimit + ' °C for ' + s.tempHighSeconds + ' s'],
      DOOR_ALARM: ['bad', 'The door has been open for ' + s.doorOpenSeconds + ' s'],
      OFFLINE: ['off', 'The ESP32 has not sent data for ' + s.ageSeconds + ' s'],
      SENSOR_ERROR: ['warn', 'The temperature probe is not giving valid readings']
    };
    if (msgs[s.state]) { banner.className = 'banner ' + msgs[s.state][0] + ' show'; banner.textContent = msgs[s.state][1]; }
    else { banner.className = 'banner'; }
  } catch (e) {
    banner.className = 'banner bad show';
    banner.textContent = 'Cannot reach the server: ' + e.message;
  }
}

async function loadSummary() {
  try {
    const s = await api('summary' + fridgeQ('?'));
    document.getElementById('units').textContent = s.totalUnits;
    document.getElementById('unitsSub').textContent = s.activeBatches + ' batches, ' +
      s.expiringBatches + ' expiring, ' + s.expiredBatches + ' expired';
  } catch (e) { /* ignore */ }
}

async function loadAlerts() {
  try {
    const list = await api('alerts?limit=12' + fridgeQ('&'));
    const el = document.getElementById('alerts');
    el.innerHTML = list.length ? list.map(a =>
      '<div class="alert-item' + (a.isRead ? '' : ' unread') + '">' +
      '<span class="tag ' + esc(a.type) + '">' + esc(a.type.replace('_', ' ')) + '</span>' +
      '<span class="grow">' + esc(a.message) + '</span>' +
      '<span class="when">' + esc(a.createdAt.substring(5, 16)) + '</span></div>').join('')
      : '<span class="muted">No alerts yet.</span>';
  } catch (e) { /* ignore */ }
}

async function loadAttention() {
  try {
    const rows = (await api('inventory' + fridgeQ('?'))).filter(r => r.status === 'expired' || r.status === 'expiring');
    document.getElementById('attention').innerHTML = rows.length ? rows.map(r =>
      '<tr><td>' + esc(r.productName) + '</td><td>' + r.quantity + ' ' + esc(r.unit) + '</td><td>' +
      esc(r.expirationDate) + '</td><td>' + statusBadge(r.status, r.daysLeft) + '</td></tr>').join('')
      : '<tr><td colspan="4" class="muted">Nothing is expiring.</td></tr>';
  } catch (e) { /* ignore */ }
}

document.getElementById('readAll').addEventListener('click', async () => {
  await api('alerts/read', { method: 'POST', body: withFridge({ all: true }) });
  loadAlerts();
});
document.getElementById('range').addEventListener('change', loadHistory);

function refreshFast() { loadStatus(); loadSummary(); loadAlerts(); loadAttention(); }

buildChart();
initFridgePicker(() => { refreshFast(); loadHistory(); }).then(() => {
  refreshFast();
  loadHistory();
  setInterval(refreshFast, 5000);
  setInterval(loadHistory, 15000);
});
