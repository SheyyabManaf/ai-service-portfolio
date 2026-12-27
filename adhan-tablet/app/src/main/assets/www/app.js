/* Home screen, calendar, adhan and azkar overlays. Talks to Android through window.Native. */
(function () {
  'use strict';
  var N = window.Native;
  var $ = function (id) { return document.getElementById(id); };
  var PRAYERS = ['fajr', 'sunrise', 'dhuhr', 'asr', 'maghrib', 'isha'];
  var ADHANS = ['fajr', 'dhuhr', 'asr', 'maghrib', 'isha'];
  var MIN = 60000, DAY = 86400000;

  var App = window.App = {
    S: JSON.parse(N.getSettings()),
    days: {},
    view: 'home'
  };

  // ---- formatting -------------------------------------------------------

  function lang() { return App.S.lang === 'ar' ? 'ar' : 'en'; }
  /** "both": English layout and digits, with the Arabic names shown as well. */
  function both() { return App.S.lang === 'both'; }
  function t(k) { return (I18N[lang()] || I18N.ar)[k] || I18N.ar[k] || k; }
  App.t = t;
  var nf = {};
  function num(n, pad) {
    var key = lang() + (pad || 1);
    if (!nf[key]) nf[key] = new Intl.NumberFormat(lang() === 'ar' ? 'ar-SA-u-nu-arab' : 'en-US', { minimumIntegerDigits: pad || 1, useGrouping: false });
    return nf[key].format(n);
  }
  App.num = num;
  function hm(ms) {
    var d = new Date(ms), h = d.getHours(), m = d.getMinutes();
    if (App.S.clock24) return { text: num(h, 2) + ':' + num(m, 2), suffix: '' };
    var h12 = h % 12 === 0 ? 12 : h % 12;
    return { text: num(h12) + ':' + num(m, 2), suffix: h < 12 ? t('am') : t('pm') };
  }
  function timeText(ms) { var x = hm(ms); return x.text + (x.suffix ? ' ' + x.suffix : ''); }
  App.timeText = timeText;
  function iso(d) {
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }
  App.iso = iso;
  function addDays(isoStr, n) {
    var a = isoStr.split('-').map(Number);
    return iso(new Date(a[0], a[1] - 1, a[2] + n));
  }
  function prayerName(k, isoStr) {
    if (k === 'dhuhr' && isoStr) {
      var a = isoStr.split('-').map(Number);
      if (new Date(a[0], a[1] - 1, a[2]).getDay() === 5) return t('jumuah');
    }
    return t(k);
  }
  function prayerNameAr(k, isoStr) {
    if (k === 'dhuhr' && isoStr) {
      var a = isoStr.split('-').map(Number);
      if (new Date(a[0], a[1] - 1, a[2]).getDay() === 5) return I18N.ar.jumuah;
    }
    return I18N.ar[k];
  }
  function daysText(n) {
    if (n === 0) return t('todayIs');
    if (n === 1) return t('tomorrow');
    if (lang() === 'ar') {
      if (n === 2) return t('day2');
      if (n >= 3 && n <= 10) return num(n) + ' أيام';
      return num(n) + ' ' + t('days');
    }
    return num(n) + ' ' + t('days');
  }
  function weekday(d) { return new Intl.DateTimeFormat(lang() === 'ar' ? 'ar-SA' : 'en-GB', { weekday: 'long' }).format(d); }
  function gregText(d) {
    return new Intl.DateTimeFormat(lang() === 'ar' ? 'ar-SA-u-ca-gregory-nu-arab' : 'en-GB', { day: 'numeric', month: 'long', year: 'numeric' }).format(d);
  }

  // ---- prayer data from the native side ----------------------------------

  function loadDays(startIso, count) {
    var arr = JSON.parse(N.getDays(startIso, count));
    arr.forEach(function (d) { App.days[d.date] = d; });
  }
  function day(isoStr) {
    if (!App.days[isoStr]) loadDays(addDays(isoStr, -1), 4);
    return App.days[isoStr];
  }
  App.reload = function () { App.days = {}; nf = {}; };

  /** The Hijri date for 'now', honouring the offset and the optional Maghrib rollover. */
  function hijriNow(now) {
    var todayIso = iso(now), off = App.S.hijriOffset || 0;
    if (App.S.hijriAtMaghrib && now.getTime() >= day(todayIso).times.maghrib) off += 1;
    return Hijri.ofIso(todayIso, off);
  }
  function hijriText(h) { return num(h.d) + ' ' + Hijri.MONTHS[lang()][h.m - 1] + ' ' + num(h.y) + ' ' + t('hijriSuffix'); }

  // ---- static text ---------------------------------------------------------

  function applyLang() {
    document.documentElement.lang = lang();
    document.documentElement.dir = lang() === 'ar' ? 'rtl' : 'ltr';
    document.querySelectorAll('[data-t]').forEach(function (el) { el.textContent = t(el.getAttribute('data-t')); });
    document.querySelectorAll('.back').forEach(function (el) { el.textContent = (lang() === 'ar' ? '→ ' : '← ') + t('back'); });
    // arrows point "backwards" in reading direction: right in Arabic, left in English
    $('calPrev').textContent = lang() === 'ar' ? '›' : '‹';
    $('calNext').textContent = lang() === 'ar' ? '‹' : '›';
    buildPrayerList();
  }

  function buildPrayerList() {
    var ol = $('prayers');
    ol.innerHTML = '';
    PRAYERS.forEach(function (k) {
      var li = document.createElement('li');
      li.id = 'p_' + k;
      li.innerHTML = '<span class="pName"></span>' + (both() ? '<span class="pAr"></span>' : '') + '<span class="pTime"></span><span class="pBell"></span>';
      ol.appendChild(li);
    });
  }

  // ---- home screen tick ------------------------------------------------------

  var lastMinute = -1, dhikrIdx = 0;

  function tick() {
    var now = new Date(), nowMs = now.getTime(), todayIso = iso(now);
    var today = day(todayIso), tomorrow = day(addDays(todayIso, 1)), yesterday = day(addDays(todayIso, -1));
    var c = hm(nowMs);
    $('hm').textContent = c.text;
    $('ampm').textContent = c.suffix;

    // next time in the list (sunrise included: it marks the end of Fajr)
    var next = null, list = [];
    [today, tomorrow].forEach(function (d) {
      PRAYERS.forEach(function (k) { list.push({ k: k, ms: d.times[k], iso: d.date }); });
    });
    for (var i = 0; i < list.length; i++) if (list[i].ms > nowMs) { next = list[i]; break; }

    var h = hijriNow(now);
    var inRamadan = h.m === 9;
    var label = prayerName(next.k, next.iso);
    if (inRamadan && next.k === 'maghrib') label = t('iftar');
    $('nextLabel').textContent = t('nextPrayer');
    $('nextName').textContent = label;
    $('nextAr').hidden = !both();
    if (both()) $('nextAr').textContent = inRamadan && next.k === 'maghrib' ? I18N.ar.iftar : prayerNameAr(next.k, next.iso);
    var left = Math.max(0, next.ms - nowMs), s = Math.floor(left / 1000);
    $('countdown').textContent = num(Math.floor(s / 3600), 2) + ':' + num(Math.floor(s / 60) % 60, 2) + ':' + num(s % 60, 2);
    $('nextAt').textContent = t('at') + ' ' + timeText(next.ms);

    // current period for highlight and the day line
    var cur = 'isha';
    PRAYERS.forEach(function (k) { if (today.times[k] <= nowMs) cur = k; });
    PRAYERS.forEach(function (k) {
      var li = $('p_' + k);
      li.querySelector('.pName').textContent = prayerName(k, todayIso);
      if (both()) li.querySelector('.pAr').textContent = prayerNameAr(k, todayIso);
      li.querySelector('.pTime').textContent = timeText(today.times[k]);
      var ai = ADHANS.indexOf(k);
      li.querySelector('.pBell').textContent = ai >= 0 ? (App.S.adhanOn[ai] ? '🔔' : '🔕') : '';
      li.className = (k === cur && !(nowMs < today.times.fajr) ? 'current' : '') +
        (next.k === k && next.iso === todayIso ? ' next' : '') + (today.times[k] < nowMs ? ' past' : '');
    });
    if (nowMs < today.times.fajr) $('p_isha').classList.add('current');
    // "now: Asr time" pill (between sunrise and Dhuhr it is Duha time)
    var nowKey = nowMs < today.times.fajr ? 'isha' : cur;
    $('nowPill').textContent = t('nowTime') + ' ' + (nowKey === 'sunrise' ? t('duha') : prayerName(nowKey, todayIso));
    if (both()) {
      var pa = document.createElement('bdi');
      pa.className = 'pillAr';
      pa.dir = 'rtl';
      pa.textContent = nowKey === 'sunrise' ? I18N.ar.duha : prayerNameAr(nowKey, todayIso);
      $('nowPill').appendChild(document.createTextNode(' · '));
      $('nowPill').appendChild(pa);
    }
    placeDayMark(today, yesterday, tomorrow, nowMs);

    if (now.getMinutes() !== lastMinute) {
      lastMinute = now.getMinutes();
      minuteTick(now, today, yesterday, h);
    }
  }

  /** Marker moves between prayer columns, piecewise by time. */
  function placeDayMark(today, yesterday, tomorrow, nowMs) {
    var tt = PRAYERS.map(function (k) { return today.times[k]; });
    var pos; // 0..5 in column units
    if (nowMs < tt[0]) {
      var start = yesterday.times.isha;
      pos = -0.5 + 0.5 * (nowMs - start) / (tt[0] - start);
    } else if (nowMs >= tt[5]) {
      pos = 5 + 0.5 * (nowMs - tt[5]) / (tomorrow.times.fajr - tt[5]);
    } else {
      for (var i = 0; i < 5; i++) if (nowMs < tt[i + 1]) { pos = i + (nowMs - tt[i]) / (tt[i + 1] - tt[i]); break; }
    }
    var pct = ((pos + 0.5) / 6) * 100;
    pct = Math.max(0, Math.min(100, pct));
    var side = lang() === 'ar' ? 'right' : 'left';
    $('dayMark').style.left = $('dayMark').style.right = '';
    $('dayMark').style[side] = 'calc(' + pct + '% - 9px)';
    $('dayFill').style.left = $('dayFill').style.right = '';
    $('dayFill').style[side] = '0';
    $('dayFill').style.width = pct + '%';
    var isNight = nowMs < tt[0] || nowMs >= tt[4];
    $('dayMark').classList.toggle('moon', isNight);
  }

  function minuteTick(now, today, yesterday, h) {
    var nowMs = now.getTime();
    $('weekday').textContent = weekday(now);
    $('greg').textContent = gregText(now);
    $('hijri').innerHTML = '';
    $('hijri').textContent = hijriText(h);
    if (both()) {
      $('hijri').appendChild(document.createTextNode(' · '));
      var hm2 = document.createElement('bdi');
      hm2.dir = 'rtl';
      hm2.className = 'arInline';
      hm2.textContent = Hijri.MONTHS.ar[h.m - 1];
      $('hijri').appendChild(hm2);
    }
    $('city').textContent = App.S.city || '';

    // occasion / Ramadan chip
    var chip = $('eventChip'), text = '';
    if (h.m === 9) text = t('ramadanDay') + ' ' + num(h.d);
    else {
      var todayEv = Hijri.events(h).filter(function (e) { return e.major || e.key === 'ev_white' || e.key === 'ev_dhul10' || e.key === 'ev_tashreeq'; });
      if (todayEv.length) text = t(todayEv[0].key);
      else {
        var a = iso(now).split('-').map(Number);
        var up = Hijri.upcoming(Hijri.utc(a[0], a[1], a[2]), App.S.hijriOffset || 0, 1)[0];
        if (up && up.days <= 60) text = t(up.key) + ' ' + (lang() === 'ar' ? 'بعد ' : 'in ') + daysText(up.days);
      }
    }
    chip.hidden = !text;
    chip.textContent = text;

    // setup reminder / adhan switched off
    var master = App.S.adhanMaster !== false;
    $('setupNote').hidden = master;
    $('setupNote').textContent = master ? t('chooseAdhan') : t('adhanOffNote');
    $('setupNote').classList.toggle('warn', !master);
    $('adhanSwIco').textContent = master ? '🔔' : '🔕';
    $('adhanSwText').textContent = master ? t('adhanOnShort') : t('adhanOffShort');
    $('adhanSwitch').classList.toggle('off', !master);
    document.querySelectorAll('#themeSeg [data-theme]').forEach(function (b) {
      b.classList.toggle('on', b.getAttribute('data-theme') === (App.S.themeMode || 'auto'));
    });
    Weather.tick(nowMs);

    // rotating dhikr (every 2 minutes)
    if (now.getMinutes() % 2 === 0 || !$('dhikr').textContent) {
      dhikrIdx = (dhikrIdx + 1) % DHIKR.length;
      $('dhikr').textContent = DHIKR[dhikrIdx];
    }

    wallpaper(now, today);
    nightDim(nowMs, today);

    // gentle drift against screen burn-in
    var step = Math.floor(nowMs / (10 * MIN)) % 8;
    var dx = [0, 4, 8, 4, 0, -4, -8, -4][step], dy = [0, 3, 0, -3, 0, 3, 0, -3][step];
    $('home').style.transform = 'translate(' + dx + 'px,' + dy + 'px)';

    // day changed: refresh data
    if (!App.days[addDays(iso(now), 2)]) loadDays(addDays(iso(now), -1), 5);
  }

  // ---- wallpaper ----------------------------------------------------------------

  // background colours for each part of the day: [top, middle, glow near the bottom]
  var PALETTES = {
    night: ['#06181b', '#0b2a33', '#123744'],     // late night: deep ink teal
    dawn: ['#1c2747', '#5a4468', '#b9817a'],      // Fajr: indigo turning rose
    sunrise: ['#3a3550', '#a0645a', '#e0a35c'],   // sunrise: warm gold
    morning: ['#0f3d5e', '#1d5f78', '#3f8b8c'],   // morning: lapis blue
    noon: ['#0d4652', '#1f6c6c', '#4f9585'],      // Dhuhr: bright teal
    asr: ['#3a2c45', '#7a5038', '#bb8442'],       // Asr: amber
    maghrib: ['#24193a', '#5a2f4c', '#b0564a'],   // Maghrib: copper and plum
    isha: ['#0f1733', '#1f2a55', '#3a3f73'],      // Isha: deep indigo
    day: ['#2a6f93', '#4b98ad', '#a9d3c8']        // "Day" theme: bright sky
  };
  var wallShown = { name: '', design: -1 }, wallFront = 'A';

  function period(nowMs, d) {
    var x = d.times;
    if (nowMs < x.fajr) return 'night';
    if (nowMs < x.sunrise - 10 * MIN) return 'dawn';
    if (nowMs < x.sunrise + 45 * MIN) return 'sunrise';
    if (nowMs < x.dhuhr - 60 * MIN) return 'morning';
    if (nowMs < x.asr) return 'noon';
    if (nowMs < x.maghrib) return 'asr';
    if (nowMs < x.isha) return 'maghrib';
    if (nowMs < x.isha + 60 * MIN) return 'isha';
    return 'night';
  }

  function rgba(hex, a) {
    var n = parseInt(hex.slice(1), 16);
    return 'rgba(' + (n >> 16) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + a + ')';
  }

  /** Which wallpaper to show: a mosque photo or a geometric pattern ("mix" alternates). */
  function wallChoice(slot) {
    var style = App.S.wallpaperStyle || 'photos';
    var photos = window.PHOTOS || [];
    if (!photos.length || style === 'patterns') return { kind: 'pattern', i: slot % Patterns.count };
    if (style === 'mix' && slot % 2 === 1) return { kind: 'pattern', i: Math.floor(slot / 2) % Patterns.count };
    var n = style === 'mix' ? Math.floor(slot / 2) : slot;
    return { kind: 'photo', i: n % photos.length };
  }

  function wallpaper(now, today) {
    var mode = App.S.themeMode || 'auto';
    var p = mode === 'day' ? 'day' : mode === 'night' ? 'night' : period(now.getTime(), today);
    var every = Math.max(1, App.S.wallpaperMinutes || 10);
    var slot = Math.floor(now.getTime() / (every * MIN));
    var ch = wallChoice(slot);
    var design = ch.kind + ch.i + (App.S.wallpaperStyle || '') + lang();
    if (p === wallShown.name && design === wallShown.design) return;
    wallShown = { name: p, design: design };
    var c = PALETTES[p];
    var back = wallFront === 'A' ? $('wallB') : $('wallA');
    var front = wallFront === 'A' ? $('wallA') : $('wallB');
    var size = Math.round(Math.min(window.innerWidth, window.innerHeight) / 4.2);
    var cap = $('wallCaption');
    if (ch.kind === 'photo') {
      var ph = window.PHOTOS[ch.i];
      var dark = p === 'night' || p === 'isha' ? 0.72 : 0.5;
      // tint the photo with the colour of this time of day, darker towards the bottom so text stays readable
      back.style.backgroundImage = 'linear-gradient(' + rgba(c[0], dark) + ', ' + rgba(c[1], dark - 0.1) + ' 55%, ' + rgba(c[0], dark + 0.15) + ')' +
        ', url("wallpapers/' + ph.file + '")';
      back.style.backgroundSize = 'cover, cover';
      back.style.backgroundRepeat = 'no-repeat, no-repeat';
      cap.textContent = ph[lang() === 'ar' ? 'ar' : 'en'];
      cap.hidden = false;
      document.body.classList.add('photo');
    } else {
      back.style.backgroundImage = Patterns.css(ch.i, size, '#e2c27c', p === 'night' ? 0.15 : 0.19) +
        ', radial-gradient(ellipse at 50% 115%, ' + c[2] + ' 0%, ' + c[1] + ' 45%, ' + c[0] + ' 100%)';
      back.style.backgroundSize = '';
      back.style.backgroundRepeat = '';
      cap.hidden = true;
      document.body.classList.remove('photo');
    }
    back.classList.add('show');
    front.classList.remove('show');
    wallFront = wallFront === 'A' ? 'B' : 'A';
  }

  // ---- night dimming ------------------------------------------------------------

  var dimmed = false, wakeUntil = 0;

  function nightDim(nowMs, today) {
    var on = false;
    if (App.S.nightDim && !App.overlayOpen) {
      var yIsha = day(addDays(today.date, -1)).times.isha;
      var after = (App.S.nightDimAfterIsha || 60) * MIN, before = (App.S.nightDimBeforeFajr || 30) * MIN;
      on = (nowMs >= today.times.isha + after) || (nowMs >= yIsha + after && nowMs < today.times.fajr - before);
    }
    if (nowMs < wakeUntil) on = false;
    if (on !== dimmed) {
      dimmed = on;
      document.body.classList.toggle('dim', on);
      N.setBrightness(on ? 0.03 : -1);
    }
  }
  document.addEventListener('pointerdown', function () {
    if (dimmed) {
      wakeUntil = Date.now() + 2 * MIN;
      var d = day(iso(new Date()));
      nightDim(Date.now(), d);
    }
  }, true);

  // ---- views ----------------------------------------------------------------------

  function show(view) {
    App.view = view;
    document.querySelectorAll('.view').forEach(function (v) { v.classList.toggle('active', v.id === view); });
    if (view === 'calendar') Calendar.open();
    if (view === 'settings') window.SettingsView.render();
    if ((view === 'quran' || view === 'player') && window.QuranView) window.QuranView.open();
  }

  // ---- home: adhan switch, day / night / auto ----------------------------------------

  $('adhanSwitch').onclick = function () {
    N.setAdhanMaster(App.S.adhanMaster === false);
    App.S = JSON.parse(N.getSettings());
    lastMinute = -1;
  };
  $('themeSeg').addEventListener('click', function (e) {
    var b = e.target.closest('[data-theme]');
    if (b) App.saveSettings({ themeMode: b.getAttribute('data-theme') });
  });

  // ---- weather (Open-Meteo: free, no account) -------------------------------------------

  var Weather = {
    at: 0, key: '',
    unit: function () {
      var u = App.S.tempUnit || 'auto';
      if (u !== 'auto') return u;
      var la = App.S.lat, lo = App.S.lng; // Fahrenheit in the US (mainland, Alaska, Hawaii)
      var us = (la > 24 && la < 50 && lo > -125 && lo < -66) || (la > 51 && lo < -130) || (la > 18 && la < 23 && lo < -154 && lo > -161);
      return us ? 'f' : 'c';
    },
    tick: function (nowMs) {
      var el = $('weather');
      if (!App.S.weatherOn || App.S.lat == null) { el.hidden = true; return; }
      var key = App.S.lat + ',' + App.S.lng + this.unit();
      if (key === this.key && nowMs - this.at < 20 * MIN) return;
      this.key = key; this.at = nowMs;
      var u = this.unit();
      fetch('https://api.open-meteo.com/v1/forecast?latitude=' + App.S.lat + '&longitude=' + App.S.lng +
        '&current=temperature_2m,relative_humidity_2m' + (u === 'f' ? '&temperature_unit=fahrenheit' : ''))
        .then(function (r) { return r.json(); })
        .then(function (j) {
          var c = j.current;
          if (!c) throw new Error('no data');
          el.innerHTML = '<span>🌡 ' + num(Math.round(c.temperature_2m)) + '°' + (u === 'f' ? 'F' : 'C') + '</span><span>💧 ' +
            num(Math.round(c.relative_humidity_2m)) + (lang() === 'ar' ? '٪' : '%') + '</span>';
          el.hidden = false;
        })
        .catch(function () { Weather.at = nowMs - 15 * MIN; }); // try again in 5 minutes
    }
  };
  App.show = show;

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-go]');
    if (!b) return;
    var go = b.getAttribute('data-go');
    if (go === 'morning' || go === 'evening') Azkar.open(go, false);
    else show(go);
  });

  // ---- calendar ----------------------------------------------------------------------

  var Calendar = {
    y: 0, m: 0,
    open: function () {
      var h = hijriNow(new Date());
      this.y = h.y; this.m = h.m;
      this.render();
    },
    move: function (dir) {
      this.m += dir;
      if (this.m < 1) { this.m = 12; this.y--; }
      if (this.m > 12) { this.m = 1; this.y++; }
      this.render();
    },
    render: function () {
      var off = App.S.hijriOffset || 0;
      var now = new Date(), a = iso(now).split('-').map(Number), todayUtc = Hijri.utc(a[0], a[1], a[2]);
      var start = Hijri.toUtc(this.y, this.m, 1, off, todayUtc);
      var len = Hijri.monthLength(this.y, this.m, off, todayUtc);
      $('calTitle').textContent = Hijri.MONTHS[lang()][this.m - 1] + ' ' + num(this.y) + ' ' + t('hijriSuffix');
      var weekStart = lang() === 'ar' ? 6 : 0; // Saturday / Sunday
      var wdFmt = new Intl.DateTimeFormat(lang() === 'ar' ? 'ar-SA' : 'en-GB', { weekday: 'short', timeZone: 'UTC' });
      var gFmt = new Intl.DateTimeFormat(lang() === 'ar' ? 'ar-SA-u-ca-gregory-nu-arab' : 'en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' });
      var gDay = new Intl.DateTimeFormat(lang() === 'ar' ? 'ar-SA-u-ca-gregory-nu-arab' : 'en-GB', { day: 'numeric', timeZone: 'UTC' });
      var html = '<div class="wk">';
      for (var i = 0; i < 7; i++) {
        var wd = (weekStart + i) % 7;
        html += '<div class="' + (wd === 5 ? 'fri' : '') + '">' + wdFmt.format(new Date(Date.UTC(2023, 0, 1 + wd))) + '</div>';
      }
      html += '</div><div class="grid">';
      var lead = (new Date(start).getUTCDay() - weekStart + 7) % 7;
      for (var j = 0; j < lead; j++) html += '<div class="cell empty"></div>';
      for (var d = 1; d <= len; d++) {
        var ms = start + (d - 1) * DAY, gd = new Date(ms);
        var ev = Hijri.events({ y: this.y, m: this.m, d: d });
        var cls = 'cell' + (ms === todayUtc ? ' today' : '') + (gd.getUTCDay() === 5 ? ' fri' : '') +
          (ev.some(function (e) { return e.major; }) ? ' major' : ev.length ? ' minor' : '');
        html += '<div class="' + cls + '"><span class="hd">' + num(d) + '</span><span class="gd">' +
          (d === 1 || gd.getUTCDate() === 1 ? gFmt.format(gd) : gDay.format(gd)) + '</span>' +
          (ev.length ? '<span class="ev">' + t(ev[0].key) + '</span>' : '') + '</div>';
      }
      html += '</div>';
      $('calGrid').innerHTML = html;

      var up = Hijri.upcoming(todayUtc, off, 6), lis = '';
      var longFmt = new Intl.DateTimeFormat(lang() === 'ar' ? 'ar-SA-u-ca-gregory-nu-arab' : 'en-GB', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' });
      up.forEach(function (u) {
        lis += '<li><b>' + t(u.key) + '</b><span>' + num(u.h.d) + ' ' + Hijri.MONTHS[lang()][u.h.m - 1] + '</span><span>' +
          longFmt.format(new Date(u.ms)) + '</span><em>' + (u.days === 0 ? t('todayIs') : (lang() === 'ar' ? 'بعد ' : 'in ') + daysText(u.days)) + '</em></li>';
      });
      $('upcoming').innerHTML = lis;
    }
  };
  $('calPrev').onclick = function () { Calendar.move(-1); };
  $('calNext').onclick = function () { Calendar.move(1); };
  $('calToday').onclick = function () { Calendar.open(); };

  // ---- adhan overlay ---------------------------------------------------------------

  var Adhan = {
    key: null, yt: null, timer: null,
    open: function (key, fromYoutube) {
      if (!key) return;
      if (Adhan.key === key && !$('adhanOverlay').hidden) { if (fromYoutube && !Adhan.yt) Adhan.playYoutube(key); return; } // already showing
      Azkar.close(true);
      if (window.QuranView) window.QuranView.stopYoutube();
      Adhan.key = key;
      $('adhanName').textContent = prayerName(key, iso(new Date()));
      $('adhanAr').hidden = !both();
      $('adhanAr').textContent = prayerNameAr(key, iso(new Date()));
      $('adhanTime').textContent = timeText(Date.now());
      $('adhanOverlay').hidden = false;
      App.overlayOpen = true;
      N.setBrightness(-1);
      document.body.classList.remove('dim');
      dimmed = false;
      if (fromYoutube) Adhan.playYoutube(key);
    },
    playYoutube: function (key) {
      var y = youtubeId(App.S.adhanUrl);
      if (!y || !y.id) { N.adhanFallback(key); return; }
      var i = ADHANS.indexOf(key);
      N.azkarStart((App.S.adhanVol && App.S.adhanVol[i]) || 70);
      $('adhanYt').hidden = false;
      $('adhanYt').innerHTML = '<div id="adhanYtBox"></div>';
      clearTimeout(Adhan.timer);
      Adhan.timer = setTimeout(function () { Adhan.close(); }, 8 * MIN);
      var failed = function () { if (Adhan.key === key) { Adhan.stopYoutube(); N.adhanFallback(key); } };
      loadYouTubeApi().then(function () {
        if (Adhan.key !== key) return;
        Adhan.yt = new YT.Player('adhanYtBox', {
          width: '100%', height: '100%', videoId: y.id,
          playerVars: { autoplay: 1, playsinline: 1, rel: 0, modestbranding: 1, controls: 0, origin: location.origin },
          events: {
            onReady: function (e) { e.target.unMute(); e.target.setVolume(100); e.target.playVideo(); },
            onStateChange: function (e) { if (e.data === YT.PlayerState.ENDED) Adhan.close(); },
            onError: failed
          }
        });
      }).catch(failed);
    },
    stopYoutube: function () {
      clearTimeout(Adhan.timer);
      if (Adhan.yt) {
        try { Adhan.yt.destroy(); } catch (e) { /* ignore */ }
        Adhan.yt = null;
        N.azkarEnd();
        N.adhanYtEnd();
      }
      $('adhanYt').innerHTML = '';
      $('adhanYt').hidden = true;
    },
    close: function () {
      Adhan.stopYoutube();
      Adhan.key = null;
      $('adhanOverlay').hidden = true;
      App.overlayOpen = !$('azkarOverlay').hidden;
    }
  };
  $('adhanStop').onclick = function () { N.stopAudio(); Adhan.close(); };

  // ---- azkar overlay (YouTube) ---------------------------------------------------------

  function youtubeId(url) {
    if (!url) return null;
    var m = url.match(/(?:youtu\.be\/|v=|\/embed\/|\/shorts\/|\/live\/)([A-Za-z0-9_-]{11})/);
    var list = url.match(/[?&]list=([A-Za-z0-9_-]+)/);
    if (!m && !list) return null;
    return { id: m ? m[1] : null, list: list ? list[1] : null };
  }

  var ytReady = null;
  function loadYouTubeApi() {
    if (ytReady) return ytReady;
    ytReady = new Promise(function (resolve, reject) {
      if (window.YT && window.YT.Player) return resolve();
      window.onYouTubeIframeAPIReady = resolve;
      var s = document.createElement('script');
      s.src = 'https://www.youtube.com/iframe_api';
      s.onerror = function () { ytReady = null; reject(new Error('offline')); };
      document.head.appendChild(s);
    });
    return ytReady;
  }

  App.loadYouTubeApi = loadYouTubeApi;
  App.youtubeId = youtubeId;

  var Azkar = {
    player: null, which: null, timer: null,
    open: function (which, scheduled) {
      if (!$('adhanOverlay').hidden) return; // never talk over the adhan
      Azkar.close(true);
      Azkar.which = which;
      var url = App.S[which + 'Url'];
      $('azkarTitle').textContent = t(which);
      $('azkarMsg').textContent = '';
      $('azkarYoutube').hidden = true;
      $('azkarFrame').innerHTML = '';
      $('azkarOverlay').hidden = false;
      App.overlayOpen = true;
      N.setBrightness(-1);
      if (App.S[which + 'Uri']) {
        // recording saved on the tablet: Android plays it, this screen only shows it
        Azkar.showPlaying(which);
        if (!scheduled) N.playAzkar(which);
        return;
      }
      var yt = youtubeId(url);
      if (!yt) {
        $('azkarFrame').innerHTML = '<div class="placeholder">' + t('noAzkarLink') + '</div>';
        Azkar.timer = setTimeout(function () { Azkar.close(); }, scheduled ? 2 * MIN : 10 * MIN);
        return;
      }
      $('azkarFrame').innerHTML = '<div id="ytBox"></div>';
      N.azkarStart(App.S.azkarVol || 60);
      loadYouTubeApi().then(function () {
        var vars = { autoplay: 1, playsinline: 1, rel: 0, modestbranding: 1, origin: location.origin };
        if (yt.list) { vars.listType = 'playlist'; vars.list = yt.list; }
        Azkar.player = new YT.Player('ytBox', {
          width: '100%', height: '100%', videoId: yt.id || undefined, playerVars: vars,
          events: {
            onReady: function (e) { e.target.unMute(); e.target.setVolume(100); e.target.playVideo(); },
            onStateChange: function (e) {
              if (e.data === YT.PlayerState.ENDED) {
                var pl = e.target.getPlaylist && e.target.getPlaylist();
                var last = !pl || e.target.getPlaylistIndex() >= pl.length - 1;
                if (last) Azkar.close();
              }
            },
            onError: function () { Azkar.fallback(url); }
          }
        });
      }).catch(function () { Azkar.fallback(url); });
      Azkar.timer = setTimeout(function () { Azkar.close(); }, 90 * MIN);
    },
    native: false,
    showPlaying: function (which) {
      clearTimeout(Azkar.timer);
      Azkar.which = which;
      Azkar.native = true;
      $('azkarTitle').textContent = t(which);
      $('azkarMsg').textContent = '';
      $('azkarYoutube').hidden = true;
      $('azkarFrame').innerHTML = '<div class="placeholder playing"><span class="pulse"></span>' + t('nowPlaying') +
        '<small>' + (App.S[which + 'Name'] || '') + '</small></div>';
      $('azkarOverlay').hidden = false;
      App.overlayOpen = true;
      N.setBrightness(-1);
    },
    fallback: function (url) {
      $('azkarMsg').textContent = t('azkarOffline');
      $('azkarYoutube').hidden = false;
      $('azkarYoutube').onclick = function () { N.openExternal(url); };
      setTimeout(function () { if (!$('azkarOverlay').hidden) N.openExternal(url); }, 3000);
    },
    close: function (silent) {
      clearTimeout(Azkar.timer);
      if (Azkar.player && Azkar.player.destroy) { try { Azkar.player.destroy(); } catch (e) { /* ignore */ } }
      Azkar.player = null;
      if (!$('azkarOverlay').hidden) {
        if (Azkar.native) { if (!silent) N.stopAudio(); } else N.azkarEnd();
      }
      Azkar.native = false;
      $('azkarFrame').innerHTML = '';
      $('azkarOverlay').hidden = true;
      App.overlayOpen = !$('adhanOverlay').hidden;
    }
  };
  $('azkarClose').onclick = function () { Azkar.close(); };

  // ---- phone app: address and QR code ------------------------------------------------------

  function qrSvg(text) {
    var q = window.qrcode(0, 'M');
    q.addData(text);
    q.make();
    return q.createSvgTag({ cellSize: 8, margin: 32, scalable: true });
  }
  var Phone = App.Phone = {
    qrSvg: qrSvg,
    open: function () {
      var url = JSON.parse(N.status()).remoteUrl;
      var on = App.S.remoteOn !== false && url;
      $('phoneQr').hidden = !on;
      $('phoneQr').innerHTML = on ? qrSvg(url) : '';
      $('phoneUrl').textContent = on ? url.replace('http://', '') : t(App.S.remoteOn === false ? 's_remoteOff' : 's_remoteNoWifi');
      $('phoneOverlay').hidden = false;
    },
    close: function () { $('phoneOverlay').hidden = true; }
  };
  $('phoneClose').onclick = Phone.close;
  $('plPhone').onclick = Phone.open;

  // ---- messages from Android -----------------------------------------------------------

  window.Bayt = {
    onNative: function (type, key) {
      if (type === 'adhan') Adhan.open(key);
      else if (type === 'adhan_yt') Adhan.open(key, true);
      else if (type === 'adhan_end') Adhan.close();
      else if (type === 'stop') { Adhan.close(); Azkar.close(); if (window.QuranView) window.QuranView.stopYoutube(); }
      else if (type === 'azkar') Azkar.open(key, true);
      else if (type === 'azkar_play') Azkar.showPlaying(key);
      else if (type === 'azkar_end') Azkar.close(true);
      else if (type === 'quran') { if (window.QuranView) window.QuranView.update(); }
      else if (type === 'quran_open') show('player');
      else if (type === 'quran_end') { if (App.view === 'player') show('home'); }
      else if (type === 'show') { Phone.close(); show(key === 'player' ? 'player' : 'home'); }
      else if (type === 'quran_cmd') { if (window.QuranView) window.QuranView.command(key); }
      else if (type === 'reciters') { window.dispatchEvent(new Event('bayt-reciters')); App.S = JSON.parse(N.getSettings()); if (App.view === 'settings') window.SettingsView.render(); }
      else if (type === 'settings') {
        App.S = JSON.parse(N.getSettings());
        App.reload(); applyLang(); lastMinute = -1;
        if (App.view === 'settings') window.SettingsView.render(key);
      } else if (type === 'location_error') {
        if (window.SettingsView) window.SettingsView.locationError(key);
      } else if (type === 'status' || type === 'resume') {
        if (App.view === 'settings') window.SettingsView.render();
        var playing = N.adhanPlaying();
        if (playing) Adhan.open(playing); else Adhan.close();
        var az = N.azkarPlaying();
        if (az) Azkar.showPlaying(az); else if (Azkar.native) Azkar.close(true);
      }
    },
    back: function () {
      if (!$('phoneOverlay').hidden) { Phone.close(); return true; }
      if (!$('azkarOverlay').hidden) { Azkar.close(); return true; }
      if (!$('adhanOverlay').hidden) { N.stopAudio(); Adhan.close(); return true; }
      if (App.view !== 'home') { show('home'); return true; }
      return false;
    }
  };

  App.saveSettings = function (patch) {
    App.S = JSON.parse(N.saveSettings(JSON.stringify(patch)));
    App.reload();
    lastMinute = -1;
    if ('lang' in patch || 'clock24' in patch) applyLang();
  };

  applyLang();
  tick();
  setInterval(tick, 1000);
  var playingNow = N.adhanPlaying();
  if (playingNow) Adhan.open(playingNow);
})();
