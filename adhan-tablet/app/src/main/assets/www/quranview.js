/* Quran screen: pick a surah, play / pause / next / previous.
 * Two sources: a YouTube playlist (default: Islam Al-Jazairi, played on this screen, surah n = video n)
 * or an mp3quran.net reciter (streamed by Android's QuranService, works with the screen off). */
(function () {
  'use strict';
  var N = window.Native, App = window.App, t = App.t, num = App.num;
  var $ = function (id) { return document.getElementById(id); };
  var built = '', waitingSince = 0;
  var yt = null, ytState = { n: 0, playing: false, paused: false, loading: false, title: '' }, ytIndex = -1;

  function ar() { return App.S.lang === 'ar'; }
  function both() { return App.S.lang === 'both'; }
  function onYoutube() { return App.S.quranSource === 'youtube'; }
  function onFolder() { return App.S.quranSource !== 'youtube' && App.S.quranSource !== 'mp3'; }
  function name(n) { var x = window.SURAHS[n - 1]; return x ? x[ar() ? 0 : 1] : String(n); }

  // ---- search (English or Arabic) ----------------------------------------------------------
  var searchLang = App.S.lang === 'ar' ? 'ar' : 'en';
  function normAr(s) {
    return String(s).replace(/[\u064B-\u0652\u0670\u0640]/g, '').replace(/[أإآٱ]/g, 'ا').replace(/ة/g, 'ه').replace(/ى/g, 'ي').replace(/^سوره\s*/, '').replace(/\s+/g, '');
  }
  function normEn(s) { return String(s).toLowerCase().replace(/^surah?\s*/, '').replace(/[^a-z0-9]/g, ''); }
  function filter() {
    var q = $('qSearch').value.trim();
    if (/[\u0600-\u06FF]/.test(q) && searchLang !== 'ar') setSearchLang('ar');
    var shown = 0;
    document.querySelectorAll('.qItem').forEach(function (b) {
      var n = +b.getAttribute('data-surah'), x = window.SURAHS[n - 1], ok = true;
      if (q) {
        if (/^\d+$/.test(q)) ok = String(n).indexOf(q) === 0;
        else if (searchLang === 'ar') ok = normAr(x[0]).indexOf(normAr(q)) >= 0;
        else ok = normEn(x[1]).indexOf(normEn(q)) >= 0 || normEn(x[1]).replace(/^(al|an|ar|as|at|ad|adh|ash|az|aal)/, '').indexOf(normEn(q)) === 0;
      }
      b.hidden = !ok;
      if (ok) shown++;
    });
    $('qNone').hidden = shown > 0;
    $('qNone').textContent = t('q_none');
  }
  function setSearchLang(l) {
    searchLang = l;
    $('qSearch').placeholder = l === 'ar' ? '🔍 ابحث عن سورة… (مثال: الكهف)' : '🔍 Search a surah… (e.g. Kahf)';
    $('qSearch').dir = l === 'ar' ? 'rtl' : 'ltr';
    $('qSearch').lang = l;
    document.querySelectorAll('#qLangSeg [data-ql]').forEach(function (b) { b.classList.toggle('on', b.getAttribute('data-ql') === l); });
    filter();
  }
  $('qSearch').addEventListener('input', filter);
  $('qLangSeg').addEventListener('click', function (e) {
    var b = e.target.closest('[data-ql]');
    if (b) { setSearchLang(b.getAttribute('data-ql')); $('qSearch').focus(); }
  });

  function buildList() {
    var key = App.S.lang + '|' + (onYoutube() ? 'yt' : App.S.quranList || '');
    if (built === key) return;
    built = key;
    var avail = onYoutube() || onFolder() ? [] : (App.S.quranList || '').split(',').filter(Boolean).map(Number);
    var html = '';
    window.SURAHS.forEach(function (x, i) {
      var n = i + 1;
      if (avail.length && avail.indexOf(n) < 0) return; // this reciter has not recorded it
      html += '<button class="qItem" data-surah="' + n + '"><span class="qNum">' + num(n) + '</span><span>' + x[ar() ? 0 : 1] +
        (both() ? '<small class="qAr">' + x[0] + '</small>' : '') + '</span></button>';
    });
    $('qList').innerHTML = html;
    filter();
  }

  function state() {
    if (onYoutube()) return ytState;
    try { return JSON.parse(N.quranState()); } catch (e) { return {}; }
  }

  function render() {
    var q = state();
    var n = q.n || App.S.quranLast || 1;
    $('qReciter').textContent = onYoutube() ? 'YouTube' : onFolder() ? (App.S.quranFolderName || '') : (q.reciter || App.S.quranReciter || '');
    $('qName').textContent = (ar() ? 'سورة ' : 'Surah ') + name(n);
    $('qNameAr').hidden = !both();
    $('qNameAr').textContent = 'سورة ' + window.SURAHS[n - 1][0];
    $('qState').textContent = !q.n ? t('q_choose') : q.loading ? t('q_loading') : q.paused ? t('q_paused') : t('q_playing');
    $('qToggle').textContent = q.playing && !q.loading ? t('q_pause') : t('q_play');
    $('qPrev').textContent = ar() ? '→' : '←';
    $('qNext').textContent = ar() ? '←' : '→';
    $('qStop').hidden = !q.n;
    $('qVideo').hidden = !(onYoutube() && q.n);
    document.querySelectorAll('.qItem').forEach(function (b) { b.classList.toggle('on', +b.getAttribute('data-surah') === q.n); });
    if (q.n) waitingSince = 0;
    else if (waitingSince && Date.now() - waitingSince > 1500 && !onYoutube()) { $('qMsg').textContent = t('q_offline'); waitingSince = 0; }
    var home = document.querySelector('[data-go="quran"]');
    if (home) home.classList.toggle('live', !!q.n);
    return q;
  }

  // ---- YouTube playlist ------------------------------------------------------------

  function report() {
    N.quranReport(JSON.stringify(ytState));
    render();
  }

  function playlistId() {
    var y = App.youtubeId(App.S.quranPlaylist || '');
    return y && y.list;
  }

  function ytPlay(n) {
    var list = playlistId();
    if (!list) { $('qMsg').textContent = t('q_offline'); return; }
    if (!$('adhanOverlay').hidden) return; // never over the adhan
    ytState = { n: n, playing: false, paused: false, loading: true, title: '' };
    ytIndex = n - 1;
    $('qVideo').hidden = false;
    report();
    if (!yt) N.azkarStart(App.S.quranVol || 50);
    App.loadYouTubeApi().then(function () {
      if (yt && yt.playVideoAt) { yt.playVideoAt(n - 1); return; }
      $('qVideo').innerHTML = '<div id="qYt"></div>';
      yt = new YT.Player('qYt', {
        width: '100%', height: '100%',
        playerVars: { listType: 'playlist', list: list, index: n - 1, autoplay: 1, playsinline: 1, rel: 0, modestbranding: 1, origin: location.origin },
        events: {
          onReady: function (e) { e.target.unMute(); e.target.setVolume(100); e.target.playVideoAt(ytIndex); },
          onStateChange: function (e) {
            var idx = e.target.getPlaylistIndex ? e.target.getPlaylistIndex() : ytIndex;
            if (e.data === YT.PlayerState.PLAYING && idx !== ytIndex) {
              // the playlist moved on to the next video by itself
              if (!App.S.quranContinue) { ytStop(); return; }
              ytIndex = idx;
              ytState.n = idx + 1;
            }
            if (e.data === YT.PlayerState.ENDED) { ytStop(); return; }
            ytState.playing = e.data === YT.PlayerState.PLAYING;
            ytState.paused = e.data === YT.PlayerState.PAUSED;
            ytState.loading = e.data === YT.PlayerState.BUFFERING || e.data === -1 || e.data === YT.PlayerState.CUED;
            var d = e.target.getVideoData ? e.target.getVideoData() : null;
            if (d && d.title) ytState.title = d.title;
            report();
          },
          onError: function () { $('qMsg').textContent = t('q_offline'); ytStop(); }
        }
      });
    }).catch(function () { $('qMsg').textContent = t('q_offline'); ytStop(); });
  }

  function ytStop() {
    if (yt && yt.destroy) { try { yt.destroy(); } catch (e) { /* ignore */ } }
    if (yt || ytState.n) N.azkarEnd();
    yt = null;
    ytState = { n: 0, playing: false, paused: false, loading: false, title: '' };
    $('qVideo').innerHTML = '<div id="qYt"></div>';
    report();
  }

  function ytToggle() {
    if (!yt || !yt.getPlayerState) return;
    if (yt.getPlayerState() === YT.PlayerState.PLAYING) yt.pauseVideo(); else yt.playVideo();
  }

  // ---- commands (screen and phone remote) -------------------------------------------------

  function play(n) {
    $('qMsg').textContent = '';
    App.S.quranLast = n;
    if (onYoutube()) { App.saveSettings({ quranLast: n }); ytPlay(n); return; }
    waitingSince = Date.now();
    N.quran('play', n);
    setTimeout(render, 300);
    setTimeout(render, 12000);
  }

  function command(action, n) {
    var q = state();
    if (action === 'play') play(n >= 1 && n <= 114 ? n : (q.n || App.S.quranLast || 1));
    else if (action === 'toggle') { if (!q.n) play(App.S.quranLast || 1); else if (onYoutube()) ytToggle(); else N.quran('toggle', 0); }
    else if (action === 'next') { if (q.n) play(q.n >= 114 ? 1 : q.n + 1); }
    else if (action === 'prev') { if (q.n) play(q.n <= 1 ? 114 : q.n - 1); }
    else if (action === 'stop') { if (onYoutube()) ytStop(); else N.quran('stop', 0); }
    setTimeout(render, 300);
  }

  $('qList').addEventListener('click', function (e) {
    var b = e.target.closest('[data-surah]');
    if (b) play(+b.getAttribute('data-surah'));
  });
  $('qToggle').onclick = function () { command('toggle'); };
  $('qNext').onclick = function () { command('next'); };
  $('qPrev').onclick = function () { command('prev'); };
  $('qStop').onclick = function () { command('stop'); };

  window.QuranView = {
    open: function () { buildList(); setSearchLang(searchLang); render(); $('qMsg').textContent = ''; },
    update: function () { if (App.view === 'quran') buildList(); render(); },
    /** "play:18", "toggle:0" ... from the phone remote */
    command: function (key) {
      var p = String(key).split(':');
      if (p[0] === 'play' && App.view !== 'quran') App.show('quran');
      command(p[0], +p[1] || 0);
    },
    stopYoutube: function () { if (ytState.n) ytStop(); }
  };
  render();
})();
