/* Quran screen: pick a surah, play / pause / next / previous. Android streams the audio (QuranService). */
(function () {
  'use strict';
  var N = window.Native, App = window.App, t = App.t, num = App.num;
  var $ = function (id) { return document.getElementById(id); };
  var built = '', waitingSince = 0;

  function ar() { return App.S.lang !== 'en'; }
  function name(n) { var x = window.SURAHS[n - 1]; return x ? x[ar() ? 0 : 1] : String(n); }

  function buildList() {
    var key = App.S.lang + '|' + (App.S.quranList || '');
    if (built === key) return;
    built = key;
    var avail = (App.S.quranList || '').split(',').filter(Boolean).map(Number);
    var html = '';
    window.SURAHS.forEach(function (x, i) {
      var n = i + 1;
      if (avail.length && avail.indexOf(n) < 0) return; // this reciter has not recorded it
      html += '<button class="qItem" data-surah="' + n + '"><span class="qNum">' + num(n) + '</span>' + x[ar() ? 0 : 1] + '</button>';
    });
    $('qList').innerHTML = html;
  }

  function render() {
    var q = {};
    try { q = JSON.parse(N.quranState()); } catch (e) { /* ignore */ }
    var n = q.n || App.S.quranLast || 1;
    $('qReciter').textContent = q.reciter || App.S.quranReciter || '';
    $('qName').textContent = (ar() ? 'سورة ' : 'Surah ') + name(n);
    $('qState').textContent = !q.n ? t('q_choose') : q.loading ? t('q_loading') : q.paused ? t('q_paused') : t('q_playing');
    $('qToggle').textContent = q.playing && !q.loading ? t('q_pause') : t('q_play');
    $('qPrev').textContent = ar() ? '→' : '←';
    $('qNext').textContent = ar() ? '←' : '→';
    $('qStop').hidden = !q.n;
    document.querySelectorAll('.qItem').forEach(function (b) { b.classList.toggle('on', +b.getAttribute('data-surah') === q.n); });
    if (q.n) waitingSince = 0;
    else if (waitingSince && Date.now() - waitingSince > 1500) { $('qMsg').textContent = t('q_offline'); waitingSince = 0; }
    var home = document.querySelector('[data-go="quran"]');
    if (home) home.classList.toggle('live', !!q.n);
    return q;
  }

  function play(n) {
    $('qMsg').textContent = '';
    App.S.quranLast = n;
    waitingSince = Date.now();
    N.quran('play', n);
    setTimeout(render, 300);
    setTimeout(render, 12000);
  }

  $('qList').addEventListener('click', function (e) {
    var b = e.target.closest('[data-surah]');
    if (b) play(+b.getAttribute('data-surah'));
  });
  $('qToggle').onclick = function () {
    var q = render();
    if (q.n) N.quran('toggle', 0); else play(App.S.quranLast || 1);
    setTimeout(render, 300);
  };
  $('qNext').onclick = function () { N.quran('next', 0); setTimeout(render, 300); };
  $('qPrev').onclick = function () { N.quran('prev', 0); setTimeout(render, 300); };
  $('qStop').onclick = function () { N.quran('stop', 0); setTimeout(render, 300); };

  window.QuranView = {
    open: function () { buildList(); render(); $('qMsg').textContent = ''; },
    update: function () { if (App.view === 'quran') buildList(); render(); }
  };
  render();
})();
