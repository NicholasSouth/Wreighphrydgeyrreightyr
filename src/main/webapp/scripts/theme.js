// Theme + accent picker. Loaded in <head> so the saved choice is applied before the page paints (no flash).
//   data-theme  on <html>: "light" | "dark"     (first visit: follows the device setting)
//   data-accent on <html>: "blue"  | "orange"
// Pages can react with: window.addEventListener('themechange', e => e.detail.theme / e.detail.accent)
(function () {
  var THEMES = ['light', 'dark'], ACCENTS = ['blue', 'orange'];
  var root = document.documentElement;
  var mq = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;

  function load(key) { try { return localStorage.getItem(key); } catch (e) { return null; } }
  function save(key, v) { try { localStorage.setItem(key, v); } catch (e) { /* private mode: ignore */ } }

  var theme = load('ui-theme');
  var accent = load('ui-accent');
  if (THEMES.indexOf(theme) < 0) theme = (mq && mq.matches) ? 'dark' : 'light';
  if (ACCENTS.indexOf(accent) < 0) accent = 'blue';

  var fadeTimer = 0;
  function apply(animate) {
    if (animate) {
      root.classList.add('theme-fade');
      clearTimeout(fadeTimer);
      fadeTimer = setTimeout(function () { root.classList.remove('theme-fade'); }, 400);
    }
    root.setAttribute('data-theme', theme);
    root.setAttribute('data-accent', accent);
    sync();
    window.dispatchEvent(new CustomEvent('themechange', { detail: { theme: theme, accent: accent } }));
  }

  function sync() {
    var t = document.querySelectorAll('.theme-toggle');
    for (var i = 0; i < t.length; i++) {
      t[i].setAttribute('aria-pressed', String(theme === 'dark'));
      t[i].title = theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme';
    }
    var s = document.querySelectorAll('.swatch');
    for (var j = 0; j < s.length; j++) {
      s[j].setAttribute('aria-checked', String(s[j].getAttribute('data-accent') === accent));
    }
  }

  var SUN = '<svg class="i-sun" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true">' +
    '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>';
  var MOON = '<svg class="i-moon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
    '<path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/></svg>';

  function build() {
    var slots = document.querySelectorAll('[data-theme-controls]');
    for (var i = 0; i < slots.length; i++) {
      var el = slots[i];
      el.className = (el.className + ' theme-controls').trim();
      el.innerHTML =
        '<button type="button" class="theme-toggle" aria-label="Dark theme">' + SUN + MOON + '</button>' +
        '<span class="swatches" role="radiogroup" aria-label="Accent color">' +
          '<button type="button" class="swatch" role="radio" data-accent="blue" aria-label="Blue" title="Blue"></button>' +
          '<button type="button" class="swatch" role="radio" data-accent="orange" aria-label="Orange" title="Orange"></button>' +
        '</span>';
    }
    document.addEventListener('click', function (ev) {
      var tg = ev.target.closest && ev.target.closest('.theme-toggle');
      if (tg) { theme = theme === 'dark' ? 'light' : 'dark'; save('ui-theme', theme); apply(true); return; }
      var sw = ev.target.closest && ev.target.closest('.swatch');
      if (sw) { accent = sw.getAttribute('data-accent'); save('ui-accent', accent); apply(true); }
    });
    sync();
  }

  // until the person picks a theme themselves, follow the device setting live
  if (mq && mq.addEventListener) {
    mq.addEventListener('change', function (e) {
      if (load('ui-theme')) return;
      theme = e.matches ? 'dark' : 'light';
      apply(true);
    });
  }
  // keep several open tabs in sync
  window.addEventListener('storage', function (e) {
    if (e.key !== 'ui-theme' && e.key !== 'ui-accent') return;
    var t = load('ui-theme'), a = load('ui-accent');
    if (THEMES.indexOf(t) >= 0) theme = t;
    if (ACCENTS.indexOf(a) >= 0) accent = a;
    apply(true);
  });

  apply(false);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', build);
  else build();
})();
