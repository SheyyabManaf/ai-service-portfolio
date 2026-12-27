/* Settings screen: location, calculation, adhan, azkar, display, phone remote, tablet setup. */
window.SettingsView = (function () {
  'use strict';
  var N = window.Native;
  var CITIES = [
    ['الرياض', 'Riyadh', 24.7136, 46.6753, 'umm_al_qura'], ['جدة', 'Jeddah', 21.5433, 39.1728, 'umm_al_qura'],
    ['مكة المكرمة', 'Makkah', 21.4225, 39.8262, 'umm_al_qura'], ['المدينة المنورة', 'Madinah', 24.4672, 39.6024, 'umm_al_qura'],
    ['الدمام', 'Dammam', 26.4207, 50.0888, 'umm_al_qura'], ['الخبر', 'Khobar', 26.2172, 50.1971, 'umm_al_qura'],
    ['الطائف', 'Taif', 21.2703, 40.4158, 'umm_al_qura'], ['أبها', 'Abha', 18.2164, 42.5053, 'umm_al_qura'],
    ['تبوك', 'Tabuk', 28.3835, 36.5662, 'umm_al_qura'], ['بريدة', 'Buraidah', 26.326, 43.975, 'umm_al_qura'],
    ['حائل', 'Hail', 27.5114, 41.7208, 'umm_al_qura'], ['جازان', 'Jazan', 16.8892, 42.5511, 'umm_al_qura'],
    ['دبي', 'Dubai', 25.2048, 55.2708, 'dubai'], ['أبوظبي', 'Abu Dhabi', 24.4539, 54.3773, 'dubai'],
    ['الشارقة', 'Sharjah', 25.3463, 55.4209, 'dubai'], ['الدوحة', 'Doha', 25.2854, 51.531, 'qatar'],
    ['الكويت', 'Kuwait City', 29.3759, 47.9774, 'kuwait'], ['المنامة', 'Manama', 26.2285, 50.586, 'umm_al_qura'],
    ['مسقط', 'Muscat', 23.588, 58.3829, 'umm_al_qura'], ['عمّان', 'Amman', 31.9454, 35.9284, 'mwl'],
    ['القدس', 'Jerusalem', 31.7683, 35.2137, 'mwl'], ['بيروت', 'Beirut', 33.8938, 35.5018, 'mwl'],
    ['دمشق', 'Damascus', 33.5138, 36.2765, 'mwl'], ['بغداد', 'Baghdad', 33.3152, 44.3661, 'mwl'],
    ['صنعاء', "Sana'a", 15.3694, 44.191, 'umm_al_qura'], ['القاهرة', 'Cairo', 30.0444, 31.2357, 'egypt'],
    ['الإسكندرية', 'Alexandria', 31.2001, 29.9187, 'egypt'], ['الخرطوم', 'Khartoum', 15.5007, 32.5599, 'egypt'],
    ['الدار البيضاء', 'Casablanca', 33.5731, -7.5898, 'mwl'], ['تونس', 'Tunis', 36.8065, 10.1815, 'mwl'],
    ['الجزائر', 'Algiers', 36.7538, 3.0588, 'mwl'], ['إسطنبول', 'Istanbul', 41.0082, 28.9784, 'turkey'],
    ['كراتشي', 'Karachi', 24.8607, 67.0011, 'karachi'], ['لندن', 'London', 51.5072, -0.1276, 'mwl'],
    ['نيويورك', 'New York', 40.7128, -74.006, 'isna'], ['تورنتو', 'Toronto', 43.6532, -79.3832, 'isna']
  ];
  var METHODS = ['umm_al_qura', 'mwl', 'isna', 'egypt', 'karachi', 'dubai', 'kuwait', 'qatar', 'singapore', 'turkey', 'uoif'];
  var ADHANS = ['fajr', 'dhuhr', 'asr', 'maghrib', 'isha'];
  var ADJ_KEYS = ['fajr', 'sunrise', 'dhuhr', 'asr', 'maghrib', 'isha'];
  var locMsg = '';

  function t(k) { return App.t(k); }
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
  function ar() { return App.S.lang === 'ar'; }
  function pct(v) { return App.num(+v) + (ar() ? '٪' : '%'); }

  var reciters = [], recRequested = false;
  window.addEventListener('bayt-reciters', function () { reciters = JSON.parse(N.recitersCached()); });

  function sel(id, options, value) {
    return '<select id="' + id + '">' + options.map(function (o) {
      return '<option value="' + esc(o[0]) + '"' + (String(o[0]) === String(value) ? ' selected' : '') + '>' + esc(o[1]) + '</option>';
    }).join('') + '</select>';
  }
  function toggle(id, on) { return '<label class="switch"><input type="checkbox" id="' + id + '"' + (on ? ' checked' : '') + '><span></span></label>'; }
  function stepper(id, value, min, max, step) {
    return '<span class="stepper"><button data-step="' + id + '" data-d="-' + (step || 1) + '">−</button>' +
      '<input type="number" id="' + id + '" value="' + value + '" min="' + min + '" max="' + max + '" step="' + (step || 1) + '">' +
      '<button data-step="' + id + '" data-d="' + (step || 1) + '">+</button></span>';
  }
  function row(label, control, hint) {
    return '<div class="row"><div class="rl"><span>' + label + '</span>' + (hint ? '<small>' + hint + '</small>' : '') + '</div><div class="rc">' + control + '</div></div>';
  }
  function section(title, body) { return '<section class="card"><h3>' + title + '</h3>' + body + '</section>'; }

  function cityValue() {
    var S = App.S;
    for (var i = 0; i < CITIES.length; i++) {
      if (Math.abs(CITIES[i][2] - S.lat) < 0.001 && Math.abs(CITIES[i][3] - S.lng) < 0.001) return String(i);
    }
    return 'custom';
  }

  function todayTimes() {
    var d = JSON.parse(N.getDays(App.iso(new Date()), 1))[0];
    return d;
  }

  function render(focus) {
    var S = App.S, st = JSON.parse(N.status()), today = todayTimes();
    var html = '';

    // tablet setup checklist first while anything is missing
    var perms = ['notifications', 'exactAlarm', 'fullScreen', 'overlay', 'battery'];
    var missing = perms.filter(function (p) { return st[p] === false; });
    var setup = '<p class="help">' + t('s_setupHelp') + '</p>';
    perms.concat(['home']).forEach(function (p) {
      var ok = !!st[p];
      setup += row(t('s_p_' + p), ok ? '<span class="ok">✓ ' + t('s_ok') + '</span>'
        : '<button class="act" data-perm="' + p + '">' + t('s_fix') + '</button>');
    });
    var setupCard = section(t('s_setup'), setup);
    if (missing.length) html += setupCard;

    // location
    var cityOpts = CITIES.map(function (c, i) { return [String(i), ar() ? c[0] : c[1]]; });
    cityOpts.push(['custom', t('s_custom') + (cityValue() === 'custom' && S.city ? ' (' + S.city + ')' : '')]);
    html += section(t('s_location'),
      row(t('s_city'), sel('city', cityOpts, cityValue())) +
      row(t('s_useDevice'), '<button class="act" id="useDevice">📍 ' + t('s_useDevice') + '</button>', locMsg) +
      row(t('s_lat') + ' / ' + t('s_lng'), '<input type="number" step="0.0001" id="lat" value="' + S.lat + '"> <input type="number" step="0.0001" id="lng" value="' + S.lng + '">') +
      row(t('s_zone'), '<span class="mono">' + esc(N.zone()) + '</span>'));

    // calculation
    var adj = ADJ_KEYS.map(function (k, i) {
      return '<span class="adj"><small>' + t(k) + '</small>' + stepper('adj' + i, S.adj[i] || 0, -30, 30) + '</span>';
    }).join('');
    html += section(t('s_calc'),
      row(t('s_method'), sel('method', METHODS.map(function (m) { return [m, t('m_' + m)]; }), S.method)) +
      row(t('s_asr'), sel('hanafi', [['false', t('s_shafi')], ['true', t('s_hanafi')]], String(!!S.hanafi))) +
      row(t('s_highLat'), sel('highLat', ['middle', 'seventh', 'angle', 'none'].map(function (h) { return [h, t('s_hl_' + h)]; }), S.highLat)) +
      '<div class="row col"><div class="rl"><span>' + t('s_adjust') + '</span></div><div class="adjGrid">' + adj + '</div></div>');

    // adhan
    var ad = '';
    ADHANS.forEach(function (k, i) {
      ad += '<div class="row prayerRow"><div class="rl"><span>' + t(k) + '</span><small>' + App.timeText(today.times[k]) + '</small></div><div class="rc">' +
        toggle('on' + i, S.adhanOn[i]) +
        '<input type="range" min="5" max="100" step="5" id="vol' + i + '" value="' + S.adhanVol[i] + '"><output>' + pct(S.adhanVol[i]) + '</output>' +
        '<button class="act" data-test="' + k + '">▶ ' + t('s_test') + '</button></div></div>';
    });
    var yt = S.adhanSound === 'youtube';
    ad += row(t('s_adhanVoice'), '<select id="adhanSound">' +
      '<option value="builtin"' + (yt ? '' : ' selected') + '>Najee Qazaz, Al-Aqsa · ناجي قزاز، الأقصى</option>' +
      '<option value="youtube"' + (yt ? ' selected' : '') + '>' + t('s_adhanYt') + '</option></select>', S.adhanUri ? t('s_adhanFileWins') : '');
    if (yt) ad += row(t('s_adhanYt'), '<input type="url" id="adhanUrl" dir="ltr" placeholder="' + t('s_ytPlaceholder') + '" value="' + esc(S.adhanUrl || '') + '">', t('s_adhanYtHint'));
    ad += row(t('s_sound'), '<span class="file">' + esc(S.adhanName || t('s_defaultSound')) + '</span>' +
      '<button class="act" data-pick="adhan">' + t('s_choose') + '</button>' + (S.adhanUri ? '<button class="act ghost" data-clear="adhan">' + t('s_clear') + '</button>' : ''));
    ad += row(t('s_fajrSound'), '<span class="file">' + esc(S.fajrName || t('s_sameAsAll')) + '</span>' +
      '<button class="act" data-pick="fajr">' + t('s_choose') + '</button>' + (S.fajrUri ? '<button class="act ghost" data-clear="fajr">' + t('s_clear') + '</button>' : ''));
    ad += '<div class="row"><button class="act stopNow" id="stopNow">■ ' + t('stop') + '</button></div>';
    html += section(t('s_adhan'), ad);

    // azkar
    function azk(which, base) {
      var when = App.timeText(today[which]);
      return '<div class="sub"><h4>' + t(which) + ' ' + toggle(which + 'On', S[which + 'On']) + '</h4>' +
        row(t('s_azkarFile'), '<span class="file">' + esc(S[which + 'Name'] || t('s_noFile')) + '</span>' +
          '<button class="act" data-pick="' + which + '">' + t('s_choose') + '</button>' +
          (S[which + 'Uri'] ? '<button class="act ghost" data-clear="' + which + '">' + t('s_clear') + '</button>' : '')) +
        row(t('s_ytLink'), '<input type="url" id="' + which + 'Url" dir="ltr" placeholder="' + t('s_ytPlaceholder') + '" value="' + esc(S[which + 'Url']) + '">' +
          '<button class="act" data-play="' + which + '">▶</button>') +
        row(t(base), stepper(which + 'Offset', S[which + 'Offset'], -180, 180, 5), t('s_offsetHint') + ' — ' + t('s_todayAt') + ' ' + when) + '</div>';
    }
    html += section(t('s_azkar'), azk('morning', 's_morningWhen') + azk('evening', 's_eveningWhen') +
      row(t('s_azkarVol'), '<input type="range" min="5" max="100" step="5" id="azkarVol" value="' + S.azkarVol + '"><output>' + pct(S.azkarVol) + '</output>'));

    // Quran
    if (!recRequested) { recRequested = true; reciters = JSON.parse(N.reciters()); }
    var recOpts = reciters.map(function (r) { return [r.id, r.name + (r.kind ? ' — ' + r.kind : '')]; });
    if (S.quranReciterId && !reciters.some(function (r) { return r.id === S.quranReciterId; })) recOpts.unshift([S.quranReciterId, S.quranReciter]);
    html += section(t('s_quran'),
      row(t('s_quranSource'), sel('quranSource', [['folder', t('s_qs_folder')], ['youtube', t('s_qs_youtube')], ['mp3', t('s_qs_mp3')]], S.quranSource || 'folder')) +
      (S.quranSource !== 'mp3' && S.quranSource !== 'youtube'
        ? '<p class="help">' + t('s_qsFolderHelp') + '</p>' + row(t('s_folder'), '<input type="url" id="quranFolder" dir="ltr" value="' + esc(S.quranFolder || '') + '">')
        : S.quranSource === 'mp3'
        ? '<p class="help">' + t('s_reciterHelp') + '</p>' +
          row(t('s_reciter'), recOpts.length ? sel('quranReciterId', recOpts, S.quranReciterId) : '<span class="help">' + t('s_reciterLoading') + '</span>')
        : '<p class="help">' + t('s_qsYtHelp') + '</p>' +
          row(t('s_playlist'), '<input type="url" id="quranPlaylist" dir="ltr" value="' + esc(S.quranPlaylist || '') + '">')) +
      row(t('s_quranVol'), '<input type="range" min="5" max="100" step="5" id="quranVol" value="' + S.quranVol + '"><output>' + pct(S.quranVol) + '</output>') +
      row(t('s_quranContinue'), toggle('quranContinue', S.quranContinue)));

    // display
    html += section(t('s_display'),
      row(t('s_lang'), sel('lang', [['both', 'English + العربية'], ['ar', 'العربية'], ['en', 'English']], S.lang)) +
      row(t('s_clock24'), toggle('clock24', S.clock24)) +
      row(t('s_hijriOffset'), stepper('hijriOffset', S.hijriOffset, -2, 2)) +
      row(t('s_hijriMaghrib'), toggle('hijriAtMaghrib', S.hijriAtMaghrib)) +
      row(t('s_wallStyle'), sel('wallpaperStyle', ['photos', 'patterns', 'mix'].map(function (w) { return [w, t('s_ws_' + w)]; }), S.wallpaperStyle || 'photos')) +
      row(t('s_wallMinutes'), stepper('wallpaperMinutes', S.wallpaperMinutes, 1, 120)) +
      row(t('s_weatherOn'), toggle('weatherOn', S.weatherOn)) +
      row(t('s_tempUnit'), sel('tempUnit', ['auto', 'c', 'f'].map(function (u) { return [u, t('s_tu_' + u)]; }), S.tempUnit || 'auto')) +
      row(t('s_keepOn'), toggle('keepScreenOn', S.keepScreenOn)) +
      row(t('s_nightDim'), toggle('nightDim', S.nightDim)) +
      row(t('s_dimAfter'), stepper('nightDimAfterIsha', S.nightDimAfterIsha, 0, 300, 15)) +
      row(t('s_dimBefore'), stepper('nightDimBeforeFajr', S.nightDimBeforeFajr, 0, 180, 15)));

    // remote
    html += section(t('s_remote'),
      row(t('s_remoteOn'), toggle('remoteOn', S.remoteOn)) +
      (S.remoteOn ? '<p class="help">' + t('s_remoteHelp') + '</p>' + (st.remoteUrl
        ? '<div class="remoteQr">' + App.Phone.qrSvg(st.remoteUrl) + '</div><p class="remoteUrl" dir="ltr">' + esc(st.remoteName) + '<br>' + esc(st.remoteUrl) + '</p>'
        : '<p class="remoteUrl">' + t('s_remoteNoWifi') + '</p>') : ''));

    if (!missing.length) html += setupCard;
    var photos = window.PHOTOS || [];
    if (photos.length) {
      html += section(t('s_credits'), '<p class="help">' + t('s_creditsHelp') + '</p><ul class="credits">' + photos.map(function (p) {
        return '<li><b>' + esc(p[ar() ? 'ar' : 'en']) + '</b><span dir="ltr">' + esc(p.author) + ' — ' + esc(p.license) + ' — ' + esc(p.source) + '</span></li>';
      }).join('') + '</ul>');
    }
    html += section(t('s_about'), row(t('s_version'), '<span class="mono">' + esc(st.version || '') + ' — Android ' + esc(st.android || '') + '</span>'));

    var body = document.getElementById('settingsBody');
    var scroll = body.scrollTop;
    body.innerHTML = html;
    body.scrollTop = scroll;
    wire(body);
  }

  var savedTimer;
  function save(patch) {
    App.saveSettings(patch);
    var el = document.getElementById('saved');
    el.hidden = false;
    clearTimeout(savedTimer);
    savedTimer = setTimeout(function () { el.hidden = true; }, 1500);
  }

  function intOf(id) { return parseInt(document.getElementById(id).value, 10) || 0; }

  function wire(body) {
    var S = App.S;
    function on(id, ev, fn) { var el = document.getElementById(id); if (el) el.addEventListener(ev, fn); }

    on('city', 'change', function (e) {
      var v = e.target.value;
      if (v === 'custom') return;
      var c = CITIES[+v];
      save({ city: ar() ? c[0] : c[1], lat: c[2], lng: c[3], method: c[4] });
      render();
    });
    on('useDevice', 'click', function () { locMsg = t('s_locating'); render(); N.requestLocation(); });
    ['lat', 'lng'].forEach(function (id) {
      on(id, 'change', function () {
        var lat = parseFloat(document.getElementById('lat').value), lng = parseFloat(document.getElementById('lng').value);
        if (isFinite(lat) && isFinite(lng) && Math.abs(lat) <= 90 && Math.abs(lng) <= 180) {
          save({ lat: lat, lng: lng, city: lat.toFixed(3) + ', ' + lng.toFixed(3) });
          render();
        }
      });
    });
    on('method', 'change', function (e) { save({ method: e.target.value }); render(); });
    on('hanafi', 'change', function (e) { save({ hanafi: e.target.value === 'true' }); render(); });
    on('highLat', 'change', function (e) { save({ highLat: e.target.value }); render(); });

    ADHANS.forEach(function (k, i) {
      on('on' + i, 'change', function (e) { var a = S.adhanOn.slice(); a[i] = e.target.checked; save({ adhanOn: a }); });
      on('vol' + i, 'input', function (e) { e.target.nextElementSibling.textContent = pct(e.target.value); });
      on('vol' + i, 'change', function (e) { var a = S.adhanVol.slice(); a[i] = +e.target.value; save({ adhanVol: a }); });
    });
    on('azkarVol', 'input', function (e) { e.target.nextElementSibling.textContent = pct(e.target.value); });
    on('azkarVol', 'change', function (e) { save({ azkarVol: +e.target.value }); });
    on('quranVol', 'input', function (e) { e.target.nextElementSibling.textContent = pct(e.target.value); });
    on('quranVol', 'change', function (e) { save({ quranVol: +e.target.value }); });
    on('quranReciterId', 'change', function (e) {
      var r = reciters.filter(function (x) { return x.id === e.target.value; })[0];
      if (r) { N.chooseReciter(JSON.stringify(r)); App.S = JSON.parse(N.getSettings()); }
    });
    on('quranSource', 'change', function (e) { save({ quranSource: e.target.value }); render(); });
    on('adhanSound', 'change', function (e) { save({ adhanSound: e.target.value }); render(); });
    on('adhanUrl', 'change', function (e) { save({ adhanUrl: e.target.value.trim() }); });
    on('quranFolder', 'change', function (e) { save({ quranFolder: e.target.value.trim(), quranPattern: '' }); });
    on('quranPlaylist', 'change', function (e) { save({ quranPlaylist: e.target.value.trim() }); });
    on('tempUnit', 'change', function (e) { save({ tempUnit: e.target.value }); });
    on('stopNow', 'click', function () { N.stopAudio(); });

    ['morning', 'evening'].forEach(function (w) {
      on(w + 'On', 'change', function (e) { var p = {}; p[w + 'On'] = e.target.checked; save(p); });
      on(w + 'Url', 'change', function (e) { var p = {}; p[w + 'Url'] = e.target.value.trim(); save(p); });
    });

    var steppers = ['adj0', 'adj1', 'adj2', 'adj3', 'adj4', 'adj5', 'morningOffset', 'eveningOffset', 'hijriOffset',
      'wallpaperMinutes', 'nightDimAfterIsha', 'nightDimBeforeFajr'];
    function saveStepper(id) {
      var v = intOf(id), el = document.getElementById(id);
      v = Math.max(+el.min, Math.min(+el.max, v));
      el.value = v;
      if (id.indexOf('adj') === 0) { var a = S.adj.slice(); a[+id.slice(3)] = v; save({ adj: a }); }
      else { var p = {}; p[id] = v; save(p); }
      render();
    }
    steppers.forEach(function (id) { on(id, 'change', function () { saveStepper(id); }); });

    ['clock24', 'hijriAtMaghrib', 'keepScreenOn', 'nightDim', 'remoteOn', 'quranContinue', 'weatherOn'].forEach(function (id) {
      on(id, 'change', function (e) { var p = {}; p[id] = e.target.checked; save(p); render(); });
    });
    on('lang', 'change', function (e) { save({ lang: e.target.value }); render(); });
    on('wallpaperStyle', 'change', function (e) { save({ wallpaperStyle: e.target.value }); });

    body.querySelectorAll('[data-step]').forEach(function (b) {
      b.addEventListener('click', function () {
        var id = b.getAttribute('data-step'), el = document.getElementById(id);
        el.value = (parseInt(el.value, 10) || 0) + parseInt(b.getAttribute('data-d'), 10);
        saveStepper(id);
      });
    });
    body.querySelectorAll('[data-test]').forEach(function (b) { b.addEventListener('click', function () { N.testAdhan(b.getAttribute('data-test')); }); });
    body.querySelectorAll('[data-pick]').forEach(function (b) { b.addEventListener('click', function () { N.pickAudio(b.getAttribute('data-pick')); }); });
    body.querySelectorAll('[data-clear]').forEach(function (b) {
      b.addEventListener('click', function () { N.clearAudio(b.getAttribute('data-clear')); App.S = JSON.parse(N.getSettings()); render(); });
    });
    body.querySelectorAll('[data-play]').forEach(function (b) {
      b.addEventListener('click', function () {
        var w = b.getAttribute('data-play'), p = {};
        p[w + 'Url'] = document.getElementById(w + 'Url').value.trim();
        save(p);
        App.show('home');
        window.Bayt.onNative('azkar', w);
      });
    });
    body.querySelectorAll('[data-perm]').forEach(function (b) {
      b.addEventListener('click', function () {
        var p = b.getAttribute('data-perm');
        if (p === 'home') N.setHomeApp(true); else N.openSetting(p);
      });
    });
  }

  function locationError(code) {
    locMsg = code === 'denied' ? t('s_locDenied') : t('s_locOff');
    if (App.view === 'settings') render();
  }

  return {
    render: function (focus) { if (focus === 'location') locMsg = ''; render(focus); },
    locationError: locationError
  };
})();
