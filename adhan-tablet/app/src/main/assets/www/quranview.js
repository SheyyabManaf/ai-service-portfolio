/* Quran screen: pick a surah, play / pause / next / previous.
 * #quran is the list, #player the now-playing screen, .mini the small bar on the home and list screens.
 * Two sources: a YouTube playlist (default: Islam Al-Jazairi, played on this screen, surah n = video n)
 * or an mp3quran.net reciter (streamed by Android's QuranService, works with the screen off). */
(function () {
  'use strict';
  var N = window.Native, App = window.App, t = App.t, num = App.num;
  var $ = function (id) { return document.getElementById(id); };
  var built = '', seeking = false, chosenAt = 0, soughtAt = 0;
  var yt = null, ytState = { n: 0, playing: false, paused: false, loading: false, title: '', pos: 0, dur: 0 }, ytIndex = -1;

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

  // ---- the small bar -----------------------------------------------------------------

  document.querySelectorAll('.mini').forEach(function (m) {
    m.innerHTML = '<button class="miniOpen"><span class="miniName"></span><span class="miniSub"></span></button>' +
      '<span class="miniCtl" dir="ltr"><button data-q="prev">' + icon('prev') + '</button><button data-q="toggle" class="main"></button><button data-q="next">' + icon('next') + '</button></span>' +
      '<span class="miniLine" dir="ltr"><span></span></span>';
    m.addEventListener('click', function (e) {
      var b = e.target.closest('[data-q]');
      if (b) command(b.getAttribute('data-q')); else App.show('player');
    });
  });

  // ---- drawing ------------------------------------------------------------------------

  function clock(sec) {
    sec = Math.max(0, Math.floor(sec || 0));
    var h = Math.floor(sec / 3600), m = Math.floor(sec / 60) % 60;
    return (h ? num(h) + ':' : '') + num(m, h ? 2 : 1) + ':' + num(sec % 60, 2);
  }
  function label(el, text) { el.setAttribute('aria-label', text); el.title = text; }

  var artShown = 0;
  /** Each surah gets its own colours and star pattern. */
  function art(n) {
    if (artShown === n) return;
    artShown = n;
    var hue = (168 + n * 47) % 360;
    $('plArt').style.background = Patterns.css(n % Patterns.count, 150, '#e2c27c', 0.3) +
      ', linear-gradient(150deg, hsl(' + hue + ', 42%, 27%), hsl(' + ((hue + 40) % 360) + ', 48%, 13%))';
    $('plArtName').textContent = window.SURAHS[n - 1][0];
  }

  function progress(q) {
    var dur = q.n ? q.dur || 0 : 0, pos = q.n ? Math.min(q.pos || 0, dur || Infinity) : 0;
    if (!seeking) {
      $('plSeek').max = Math.max(1, Math.floor(dur));
      $('plSeek').value = pos;
      $('plPos').textContent = clock(pos);
    }
    $('plSeek').disabled = !dur;
    $('plSeek').style.setProperty('--at', (100 * $('plSeek').value / $('plSeek').max) + '%');
    $('plDur').textContent = dur ? clock(dur) : '–:––';
    document.querySelectorAll('.miniLine span').forEach(function (l) { l.style.width = (dur ? 100 * pos / dur : 0) + '%'; });
  }

  function render() {
    var q = state();
    var n = q.n || App.S.quranLast || 1;
    var reciter = onYoutube() ? 'YouTube' : onFolder() ? (App.S.quranFolderName || '') : (q.reciter || App.S.quranReciter || '');
    var title = (ar() ? 'سورة ' : 'Surah ') + name(n);
    var stateText = q.error ? '' : !q.n ? t('q_choose') : q.loading ? t('q_loading') : q.paused ? t('q_paused') : t('q_playing');
    var going = !!q.n && !q.paused;
    $('qReciter').textContent = $('plReciter').textContent = reciter;
    $('plName').textContent = title;
    $('plState').textContent = stateText;
    art(n);
    setIcon($('plToggle'), going ? 'pause' : 'play');
    label($('plToggle'), t(going ? 'q_pauseTxt' : 'q_playTxt'));
    label($('plPrev'), t('q_prev')); label($('plNext'), t('q_next'));
    label($('plBack'), t('q_back10')); label($('plFwd'), t('q_fwd10'));
    label($('plSeek'), t('q_seek')); label($('plVol'), t('s_quranVol'));
    ['plPrev', 'plNext', 'plBack', 'plFwd', 'plStop'].forEach(function (id) { $(id).disabled = !q.n; });
    var rep = App.S.quranRepeat || 'off';
    setIcon($('plRepeat'), rep === 'one' ? 'repeat1' : 'repeat');
    $('plRepeat').classList.toggle('on', rep !== 'off');
    label($('plRepeat'), t('q_repeat_' + rep));
    $('plShuffle').classList.toggle('on', !!App.S.quranShuffle);
    $('plShuffle').setAttribute('aria-pressed', !!App.S.quranShuffle);
    label($('plShuffle'), t('q_shuffle'));
    if (document.activeElement !== $('plVol')) $('plVol').value = App.S.quranVol;
    $('plVol').style.setProperty('--at', (($('plVol').value - 5) / 0.95) + '%');
    $('qVideo').hidden = !(onYoutube() && q.n);
    if (q.error) $('qMsg').textContent = t('q_offline');
    else if (q.n) $('qMsg').textContent = '';
    progress(q);

    document.querySelectorAll('.mini').forEach(function (m) {
      m.hidden = !q.n;
      m.querySelector('.miniName').textContent = title + (both() ? ' · ' + window.SURAHS[n - 1][0] : '');
      m.querySelector('.miniSub').textContent = stateText + (reciter ? ' — ' + reciter : '');
      setIcon(m.querySelector('[data-q=toggle]'), going ? 'pause' : 'play');
      label(m.querySelector('[data-q=toggle]'), t(going ? 'q_pauseTxt' : 'q_playTxt'));
      label(m.querySelector('[data-q=prev]'), t('q_prev'));
      label(m.querySelector('[data-q=next]'), t('q_next'));
    });
    $('home').classList.toggle('hasMini', !!q.n);
    document.querySelectorAll('.qItem').forEach(function (b) { b.classList.toggle('on', +b.getAttribute('data-surah') === q.n); });
    document.querySelector('#tools [data-go="quran"]').classList.toggle('live', !!q.n);
    return q;
  }

  setInterval(function () { // move the progress line
    if (yt && yt.getCurrentTime && ytState.n) {
      ytState.pos = ytTime();
      ytState.dur = (yt.getDuration && yt.getDuration()) || 0;
      N.quranReport(JSON.stringify(ytState));
    }
    if (App.view === 'player' || !$('homeMini').hidden) progress(state());
  }, 1000);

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
    if (!list) { ytFail(); return; }
    if (!$('adhanOverlay').hidden) return; // never over the adhan
    ytState = { n: n, playing: false, paused: false, loading: true, title: '', pos: 0, dur: 0 };
    ytIndex = n - 1;
    chosenAt = Date.now();
    $('qVideo').hidden = false;
    report();
    if (!yt) N.azkarStart(App.S.quranVol || 50);
    App.loadYouTubeApi().then(function () {
      if (yt && yt.playVideoAt) { yt.playVideoAt(n - 1); return; }
      $('qVideo').innerHTML = '<div id="qYt"></div>';
      yt = new YT.Player('qYt', {
        width: '100%', height: '100%',
        playerVars: { listType: 'playlist', list: list, index: n - 1, autoplay: 1, playsinline: 1, rel: 0, controls: 0, modestbranding: 1, origin: location.origin },
        events: {
          onReady: function (e) { e.target.unMute(); e.target.setVolume(100); e.target.playVideoAt(ytIndex); },
          onStateChange: function (e) {
            var idx = e.target.getPlaylistIndex ? e.target.getPlaylistIndex() : ytIndex;
            if (e.data === YT.PlayerState.PLAYING && idx !== ytIndex) {
              // YouTube moved to the next video by itself: just after we chose one, insist on ours;
              // otherwise the surah ended
              if (Date.now() - chosenAt < 5000) e.target.playVideoAt(ytIndex); else ytEnded();
              return;
            }
            if (e.data === YT.PlayerState.ENDED) {
              if (Date.now() - chosenAt > 5000) ytEnded();
              return;
            }
            ytState.playing = e.data === YT.PlayerState.PLAYING;
            ytState.paused = e.data === YT.PlayerState.PAUSED;
            ytState.loading = e.data === YT.PlayerState.BUFFERING || e.data === -1 || e.data === YT.PlayerState.CUED;
            var d = e.target.getVideoData ? e.target.getVideoData() : null;
            if (d && d.title) ytState.title = d.title;
            report();
          },
          onError: ytFail
        }
      });
    }).catch(ytFail);
  }

  function ytFail() {
    ytStop();
    ytState.error = true;
    report();
  }

  /** The surah finished: go on, repeat or stop, as chosen on the player. */
  function ytEnded() {
    var next = N.quranStep(ytState.n, 1, true);
    if (next) { App.saveSettings({ quranLast: next }); ytPlay(next); return; }
    ytStop();
    if (App.view === 'player') App.show('home');
  }

  /** Right after a seek YouTube still reports the old time, so trust ours for a moment. */
  function ytTime() {
    if (Date.now() - soughtAt < 1500) return ytState.pos;
    return (yt && yt.getCurrentTime && yt.getCurrentTime()) || 0;
  }

  function ytSeek(sec) {
    if (!yt || !yt.seekTo) return;
    var dur = yt.getDuration() || 0;
    sec = Math.max(0, dur ? Math.min(sec, dur - 1) : sec);
    yt.seekTo(sec, true);
    ytState.pos = sec;
    soughtAt = Date.now();
    report();
  }

  function ytStop() {
    if (yt && yt.destroy) { try { yt.destroy(); } catch (e) { /* ignore */ } }
    if (yt || ytState.n) N.azkarEnd();
    yt = null;
    ytState = { n: 0, playing: false, paused: false, loading: false, title: '', pos: 0, dur: 0 };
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
    N.quran('play', n);
  }

  /** n: the surah for "play", seconds for "skip" and "seek", percent for "volume". */
  function command(action, n) {
    var q = state();
    if (action === 'play') play(n >= 1 && n <= 114 ? n : (q.n || App.S.quranLast || 1));
    else if (action === 'toggle' && !q.n) play(App.S.quranLast || 1);
    else if (!onYoutube()) { if (action !== 'volume') N.quran(action, n || 0); }
    else if (action === 'volume') { if (q.n) N.azkarStart(n); }
    else if (action === 'stop') ytStop();
    else if (!q.n) return;
    else if (action === 'toggle') ytToggle();
    else if (action === 'next') play(N.quranStep(q.n, 1, false));
    else if (action === 'prev') { if (ytTime() > 3) ytSeek(0); else play(N.quranStep(q.n, -1, false)); }
    else if (action === 'skip') ytSeek(ytTime() + n);
    else if (action === 'seek') ytSeek(n);
    setTimeout(render, 300);
  }

  function reload() { App.S = JSON.parse(N.getSettings()); }

  $('qList').addEventListener('click', function (e) {
    var b = e.target.closest('[data-surah]');
    if (!b) return;
    var n = +b.getAttribute('data-surah');
    if (state().n !== n) play(n); // tapping the surah that is on just opens the player
    App.show('player');
  });
  $('plToggle').onclick = function () { command('toggle'); };
  $('plNext').onclick = function () { command('next'); };
  $('plPrev').onclick = function () { command('prev'); };
  $('plBack').onclick = function () { command('skip', -10); };
  $('plFwd').onclick = function () { command('skip', 10); };
  $('plStop').onclick = function () { command('stop'); App.show('quran'); };
  $('plShuffle').onclick = function () { N.quranShuffle(!App.S.quranShuffle); reload(); render(); };
  $('plRepeat').onclick = function () {
    N.quranRepeat({ off: 'all', all: 'one', one: 'off' }[App.S.quranRepeat || 'off']);
    reload(); render();
  };
  $('plSeek').addEventListener('input', function () {
    seeking = true;
    $('plPos').textContent = clock(+this.value);
    this.style.setProperty('--at', (100 * this.value / this.max) + '%');
  });
  $('plSeek').addEventListener('change', function () { seeking = false; command('seek', Math.round(+this.value)); });
  $('plVol').addEventListener('input', function () { this.style.setProperty('--at', ((this.value - 5) / 0.95) + '%'); });
  $('plVol').addEventListener('change', function () { N.quranVolume(+this.value); reload(); this.blur(); render(); });

  window.QuranView = {
    open: function () { buildList(); setSearchLang(searchLang); render(); },
    update: function () { reload(); if (App.view === 'quran') buildList(); render(); },
    /** "play:18", "toggle:0" ... from the phone remote */
    command: function (key) {
      var p = String(key).split(':');
      command(p[0], +p[1] || 0);
      if (p[0] === 'play') App.show('player'); // the video only plays where it can be seen
    },
    stopYoutube: function () { if (ytState.n) ytStop(); }
  };
  render();
})();
