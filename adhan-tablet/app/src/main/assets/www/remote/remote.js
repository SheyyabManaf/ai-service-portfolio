/* Phone app: shows what the tablet is playing and sends it commands over the home Wi-Fi. */
(function () {
  'use strict';
  var $ = function (id) { return document.getElementById(id); };
  var TEXT = {
    en: {
      tabPlayer: 'Player', tabSurahs: 'Surahs', tabTablet: 'Tablet', surah: 'Surah ',
      playing: 'Playing on the tablet', paused: 'Paused', loading: 'Loading…', idle: 'Nothing is playing', failed: 'The tablet could not play it. Check its internet.',
      adhanNow: 'The adhan is playing', azkarNow: 'The azkar are playing',
      play: 'Play', pause: 'Pause', prev: 'Previous surah', next: 'Next surah', back10: 'Back 10 seconds', fwd10: 'Forward 10 seconds',
      shuffle: 'Shuffle', repeat_off: 'Repeat is off', repeat_all: 'Repeating every surah', repeat_one: 'Repeating this surah', vol: 'Volume', seek: 'Position in the surah',
      search: 'Search a surah', none: 'No surah matches that.',
      screen: 'Tablet screen', showHome: 'Main screen', showPlayer: 'Quran player', azkar: 'Azkar', morning: 'Morning azkar', evening: 'Evening azkar',
      adhan: 'Adhan', adhanAll: 'Play the adhan', test: 'Test the adhan now', stopAll: 'Stop all sound',
      offline: 'Can’t reach the tablet. Check that this phone is on the home Wi-Fi.',
      installIos: 'To open this like an app: tap Share in Safari, then “Add to Home Screen”.',
      installAndroid: 'To open this like an app: open the browser menu, then “Add to Home screen”.', ok: 'Got it'
    },
    ar: {
      tabPlayer: 'المشغّل', tabSurahs: 'السور', tabTablet: 'الجهاز', surah: 'سورة ',
      playing: 'يُتلى على الجهاز', paused: 'متوقف مؤقتاً', loading: 'جارٍ التحميل…', idle: 'لا شيء يعمل الآن', failed: 'تعذر التشغيل على الجهاز. تأكد من اتصاله بالإنترنت.',
      adhanNow: 'الأذان يعمل الآن', azkarNow: 'الأذكار تعمل الآن',
      play: 'تشغيل', pause: 'إيقاف مؤقت', prev: 'السورة السابقة', next: 'السورة التالية', back10: 'رجوع ١٠ ثوانٍ', fwd10: 'تقديم ١٠ ثوانٍ',
      shuffle: 'ترتيب عشوائي', repeat_off: 'التكرار متوقف', repeat_all: 'تكرار كل السور', repeat_one: 'تكرار هذه السورة', vol: 'مستوى الصوت', seek: 'موضع التلاوة',
      search: 'ابحث عن سورة', none: 'لا توجد سورة بهذا الاسم.',
      screen: 'شاشة الجهاز', showHome: 'الشاشة الرئيسية', showPlayer: 'مشغّل القرآن', azkar: 'الأذكار', morning: 'أذكار الصباح', evening: 'أذكار المساء',
      adhan: 'الأذان', adhanAll: 'تشغيل الأذان', test: 'تجربة الأذان الآن', stopAll: 'إيقاف كل الأصوات',
      offline: 'تعذر الوصول إلى الجهاز. تأكد أن الجوال على شبكة واي فاي المنزل.',
      installIos: 'لفتحه كتطبيق: اضغط زر المشاركة في سفاري ثم «إضافة إلى الشاشة الرئيسية».',
      installAndroid: 'لفتحه كتطبيق: افتح قائمة المتصفح ثم «إضافة إلى الشاشة الرئيسية».', ok: 'حسناً'
    }
  };
  var st = { quran: {}, last: 1, lang: document.documentElement.lang === 'ar' ? 'ar' : 'both', list: '' };
  var heardAt = Date.now();   // when st.quran.pos was true
  var seeking = false, volHeld = false, listFor = null, artFor = 0, misses = 0, sent = 0;

  function ar() { return st.lang === 'ar'; }
  function t(k) { return TEXT[ar() ? 'ar' : 'en'][k]; }
  function num(n, pad) { return Number(n).toLocaleString(ar() ? 'ar-SA-u-nu-arab' : 'en-US', { minimumIntegerDigits: pad || 1, useGrouping: false }); }
  function title(n) { return t('surah') + window.SURAHS[n - 1][ar() ? 0 : 1]; }
  function clock(sec) {
    sec = Math.max(0, Math.floor(sec || 0));
    var h = Math.floor(sec / 3600), m = Math.floor(sec / 60) % 60;
    return (h ? num(h) + ':' : '') + num(m, h ? 2 : 1) + ':' + num(sec % 60, 2);
  }
  function label(el, text) { if (el.getAttribute('aria-label') !== text) el.setAttribute('aria-label', text); }

  // ---- drawing -----------------------------------------------------------------------

  function position() {
    var q = st.quran;
    if (!q.n) return 0;
    var p = (q.pos || 0) + (q.playing && !q.loading ? (Date.now() - heardAt) / 1000 : 0);
    return q.dur ? Math.min(p, q.dur) : p;
  }
  function drawPosition() {
    if (seeking) return;
    var q = st.quran, dur = q.n ? q.dur || 0 : 0, p = position(), s = $('seek');
    s.max = Math.max(1, Math.floor(dur));
    s.value = p;
    s.disabled = !dur;
    s.style.setProperty('--at', (dur ? 100 * p / dur : 0) + '%');
    $('pos').textContent = clock(p);
    $('dur').textContent = dur ? clock(dur) : '–:––';
  }

  function draw() {
    var q = st.quran, n = q.n || st.last || 1, going = !!q.n && !q.paused;
    var state = st.playing === 'morning' || st.playing === 'evening' ? t('azkarNow') : st.playing ? t('adhanNow')
      : q.error ? t('failed') : !q.n ? t('idle') : q.loading ? t('loading') : q.paused ? t('paused') : t('playing');
    document.documentElement.lang = ar() ? 'ar' : 'en';
    document.documentElement.dir = ar() ? 'rtl' : 'ltr';
    document.querySelectorAll('[data-s]').forEach(function (el) { el.textContent = t(el.getAttribute('data-s')); });
    $('state').textContent = $('miniState').textContent = state;
    $('name').textContent = $('miniName').textContent = title(n);
    $('reciter').textContent = q.reciter || '';
    if (artFor !== n) {
      artFor = n;
      var hue = (168 + n * 47) % 360;
      $('art').style.background = window.Patterns.css(n % window.Patterns.count, 110, '#e2c27c', 0.3) +
        ', linear-gradient(150deg, hsl(' + hue + ', 42%, 27%), hsl(' + ((hue + 40) % 360) + ', 48%, 13%))';
      $('artName').textContent = window.SURAHS[n - 1][0];
    }
    [$('toggle'), $('miniToggle')].forEach(function (b) { window.setIcon(b, going ? 'pause' : 'play'); label(b, t(going ? 'pause' : 'play')); });
    ['prev', 'next', 'back10', 'fwd10'].forEach(function (id) { $(id).disabled = !q.n; label($(id), t(id)); });
    $('shuffle').classList.toggle('on', !!q.shuffle);
    $('shuffle').setAttribute('aria-pressed', !!q.shuffle);
    label($('shuffle'), t('shuffle'));
    var rep = q.repeat || 'off';
    window.setIcon($('repeat'), rep === 'one' ? 'repeat1' : 'repeat');
    $('repeat').classList.toggle('on', rep !== 'off');
    label($('repeat'), t('repeat_' + rep));
    if (!volHeld && q.vol != null) $('vol').value = q.vol;
    $('vol').style.setProperty('--at', (($('vol').value - 5) / 0.95) + '%');
    label($('vol'), t('vol'));
    label($('seek'), t('seek'));
    $('adhan').setAttribute('aria-checked', st.adhanOn !== false);
    $('mini').hidden = tab === 'player' || !q.n;
    $('search').placeholder = t('search');
    $('none').textContent = t('none');
    $('installClose').textContent = t('ok');
    $('installText').textContent = t(/android/i.test(navigator.userAgent) ? 'installAndroid' : 'installIos');
    drawPosition();
    drawList(q.n);
  }

  function drawList(on) {
    var key = st.lang + '|' + st.list;
    if (listFor !== key) {
      listFor = key;
      var only = String(st.list || '').split(',').filter(Boolean).map(Number);
      $('list').innerHTML = window.SURAHS.map(function (x, i) {
        if (only.length && only.indexOf(i + 1) < 0) return ''; // this reciter has not recorded it
        return '<li><button data-n="' + (i + 1) + '"><span class="no">' + num(i + 1) + '</span><span>' + x[ar() ? 0 : 1] + '</span>' +
          (ar() ? '' : '<span class="ar" lang="ar" dir="rtl">' + x[0] + '</span>') + '</button></li>';
      }).join('');
      filter();
    }
    $('list').querySelectorAll('button').forEach(function (b) { b.classList.toggle('on', +b.getAttribute('data-n') === on); });
  }

  // ---- search: number, English or Arabic ------------------------------------------------

  function plainAr(s) {
    return s.replace(/[\u064B-\u0652\u0670\u0640]/g, '').replace(/[أإآٱ]/g, 'ا').replace(/ة/g, 'ه').replace(/ى/g, 'ي').replace(/^سوره\s*/, '').replace(/\s+/g, '');
  }
  function plainEn(s) { return s.toLowerCase().replace(/^surah?\s+/, '').replace(/[^a-z0-9]/g, ''); }
  function filter() {
    var q = $('search').value.trim().replace(/[٠-٩]/g, function (d) { return '٠١٢٣٤٥٦٧٨٩'.indexOf(d); }), shown = 0;
    $('list').querySelectorAll('button').forEach(function (b) {
      var n = b.getAttribute('data-n'), x = window.SURAHS[n - 1];
      var ok = !q || (/^\d+$/.test(q) ? n.indexOf(q) === 0
        : /[\u0600-\u06FF]/.test(q) ? plainAr(x[0]).indexOf(plainAr(q)) >= 0 : plainEn(x[1]).indexOf(plainEn(q)) >= 0);
      b.parentNode.hidden = !ok;
      if (ok) shown++;
    });
    $('none').hidden = shown > 0;
  }
  $('search').addEventListener('input', filter);

  // ---- talking to the tablet ----------------------------------------------------------------

  function request(path, method) {
    var stop = new AbortController(), timer = setTimeout(function () { stop.abort(); }, 5000);
    return fetch(path, { method: method, cache: 'no-store', signal: stop.signal }).then(function (r) {
      clearTimeout(timer);
      if (!r.ok) throw new Error(r.status);
      return r.json();
    });
  }
  function reached(ok) {
    misses = ok ? 0 : misses + 1;
    $('offline').hidden = misses < 2; // one lost request is normal on Wi-Fi
    $('offline').textContent = t('offline');
  }
  function refresh() {
    var asked = sent;
    return request('status', 'GET').then(function (j) {
      reached(true);
      if (asked !== sent) return; // a button was pressed meanwhile: this answer is already old
      st = j;
      heardAt = Date.now();
      draw();
    }).catch(function () { reached(false); });
  }
  function send(cmd) {
    sent++;
    request(cmd, 'POST').then(function () {
      setTimeout(refresh, 250);
      setTimeout(refresh, 1200);
    }).catch(function () { misses++; reached(false); refresh(); });
  }
  /** Shows the expected result at once; the next answer from the tablet corrects it. */
  function assume(change) {
    st.quran.pos = position();
    heardAt = Date.now();
    change(st.quran);
    draw();
  }

  // ---- buttons ---------------------------------------------------------------------------------

  function toggle() {
    assume(function (q) {
      if (!q.n) { q.n = st.last; q.playing = q.loading = true; q.paused = false; q.pos = q.dur = 0; }
      else { q.paused = !q.paused; q.playing = !q.paused; }
    });
    send('quran_toggle');
  }
  function skip(sec) {
    assume(function (q) { q.pos = Math.max(0, Math.min(q.pos + sec, q.dur || Infinity)); });
    send('quran_skip?n=' + sec);
  }
  $('toggle').onclick = $('miniToggle').onclick = toggle;
  $('prev').onclick = function () { send('quran_prev'); };
  $('next').onclick = function () { send('quran_next'); };
  $('back10').onclick = function () { skip(-10); };
  $('fwd10').onclick = function () { skip(10); };
  $('shuffle').onclick = function () {
    assume(function (q) { q.shuffle = !q.shuffle; });
    send('quran_shuffle?n=' + (st.quran.shuffle ? 1 : 0));
  };
  $('repeat').onclick = function () {
    var order = ['off', 'all', 'one'], i = (order.indexOf(st.quran.repeat || 'off') + 1) % 3;
    assume(function (q) { q.repeat = order[i]; });
    send('quran_repeat?n=' + i);
  };
  $('seek').addEventListener('input', function () {
    seeking = true;
    $('pos').textContent = clock(+this.value);
    this.style.setProperty('--at', (100 * this.value / this.max) + '%');
  });
  $('seek').addEventListener('change', function () {
    var to = Math.round(+this.value);
    seeking = false;
    assume(function (q) { q.pos = to; });
    send('quran_seek?n=' + to);
  });
  $('vol').addEventListener('input', function () {
    volHeld = true;
    this.style.setProperty('--at', ((this.value - 5) / 0.95) + '%');
  });
  $('vol').addEventListener('change', function () {
    var v = +this.value;
    volHeld = false;
    assume(function (q) { q.vol = v; });
    send('quran_volume?n=' + v);
  });
  $('list').addEventListener('click', function (e) {
    var b = e.target.closest('[data-n]');
    if (!b) return;
    var n = +b.getAttribute('data-n');
    if (st.quran.n !== n) {
      assume(function (q) { q.n = n; q.playing = q.loading = true; q.paused = q.error = false; q.pos = q.dur = 0; });
      send('quran?n=' + n);
    }
    show('player');
  });
  $('adhan').onclick = function () {
    st.adhanOn = st.adhanOn === false;
    draw();
    send(st.adhanOn ? 'adhan_on' : 'adhan_off');
  };
  document.querySelectorAll('[data-cmd]').forEach(function (b) {
    b.onclick = function () { send(b.getAttribute('data-cmd')); };
  });

  // ---- tabs ---------------------------------------------------------------------------------------

  var tab = 'player';
  function show(name) {
    tab = name;
    document.querySelectorAll('.tab').forEach(function (s) { s.hidden = s.id !== name; });
    document.querySelectorAll('[data-tab]').forEach(function (b) {
      b.classList.toggle('on', b.getAttribute('data-tab') === name);
      b.setAttribute('aria-current', b.getAttribute('data-tab') === name ? 'page' : 'false');
    });
    draw();
  }
  document.querySelectorAll('[data-tab]').forEach(function (b) { b.onclick = function () { show(b.getAttribute('data-tab')); }; });
  $('miniOpen').onclick = function () { show('player'); };

  // ---- opening it like an app ------------------------------------------------------------------------

  var installed = navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;
  function remember(k, v) { try { if (v) localStorage.setItem(k, v); return localStorage.getItem(k); } catch (e) { return null; } }
  $('install').hidden = installed || !!remember('installSeen');
  $('installClose').onclick = function () { remember('installSeen', '1'); $('install').hidden = true; };
  // Opened by number (from the QR code): move to the name, which stays right when the number changes.
  if (!installed && /^\d+\.\d+\.\d+\.\d+$/.test(location.hostname)) {
    var named = 'http://bayt.local:' + location.port + '/';
    fetch(named + 'ping', { cache: 'no-store' }).then(function (r) { return r.text(); }).then(function (x) {
      if (x === 'bayt') location.replace(named);
    }).catch(function () { /* this phone cannot look up names on the Wi-Fi: the number works too */ });
  }

  show('player');
  refresh();
  setInterval(function () { if (!document.hidden) refresh(); }, 2000);
  setInterval(function () { if (!document.hidden) drawPosition(); }, 500);
  document.addEventListener('visibilitychange', function () { if (!document.hidden) refresh(); });
})();
