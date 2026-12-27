// Browser stand-in for the Android bridge, used only by the preview script.
(function () {
  var S = JSON.parse(localStorage.getItem('S') || 'null') || {
    city: 'الرياض', lat: 24.7136, lng: 46.6753, elevation: 0, method: 'umm_al_qura', hanafi: false, highLat: 'middle',
    adj: [0, 0, 0, 0, 0, 0], adhanOn: [true, true, true, true, true], adhanVol: [55, 70, 70, 70, 70],
    adhanSound: 'builtin', adhanUrl: 'https://youtu.be/iu35ZxDm5xo', adhanUri: '', adhanName: '', fajrUri: '', fajrName: '', morningOn: true, morningUrl: '', morningOffset: -30,
    eveningOn: true, eveningUrl: '', eveningOffset: -45, azkarVol: 60, lang: 'ar', clock24: false, hijriOffset: 0,
    hijriAtMaghrib: false, wallpaperMinutes: 10, nightDim: true, nightDimAfterIsha: 60, nightDimBeforeFajr: 30,
    keepScreenOn: true, remoteOn: true, remoteToken: 'k7m2qa', adhanMaster: true, themeMode: 'auto', weatherOn: true, tempUnit: 'auto',
    quranServer: 'https://server14.mp3quran.net/islam/', quranReciter: 'إسلام صبحي', quranReciterId: '1-1', quranList: '', quranVol: 50, quranContinue: true, quranShuffle: false, quranRepeat: 'off', quranLast: 18, quranSource: 'folder', quranFolder: 'https://surahquran.com/mp3/yaseen/', quranFolderName: 'Yassin Al-Jazairi · ياسين الجزائري', quranPlaylist: 'https://www.youtube.com/playlist?list=PLoZl8nLsCNQLs58_Ly9AmnFL93ucHit03'
  };
  if (window.__S) Object.assign(S, window.__S);
  var realFetch = window.fetch;
  window.fetch = function (u) { // fake weather in previews
    if (String(u).indexOf('open-meteo') >= 0) return Promise.resolve({ json: function () { return { current: { temperature_2m: 21.4, relative_humidity_2m: 38 } }; } });
    return realFetch.apply(this, arguments);
  };
  var Q = { n: 0, paused: false, pos: 0 };
  window.Native = {
    getSettings: function () { return JSON.stringify(S); },
    saveSettings: function (j) { Object.assign(S, JSON.parse(j)); localStorage.setItem('S', JSON.stringify(S)); return JSON.stringify(S); },
    getDays: function (start, n) {
      var out = [], d = new Date(start + 'T00:00:00');
      for (var i = 0; i < n; i++) {
        var k = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
        if (window.__DAYS[k]) out.push(window.__DAYS[k]);
        d.setDate(d.getDate() + 1);
      }
      return JSON.stringify(out);
    },
    getNext: function () { return 'null'; }, testAdhan: function () {}, stopAudio: function () {}, adhanPlaying: function () { return ''; }, azkarPlaying: function () { return ''; }, playAzkar: function () {},
    pickAudio: function () {}, clearAudio: function () {}, requestLocation: function () {}, setBrightness: function () {},
    openExternal: function () {}, azkarStart: function () {}, azkarEnd: function () {}, zone: function () { return 'Asia/Riyadh'; },
    status: function () { return JSON.stringify({ notifications: true, exactAlarm: true, fullScreen: false, overlay: false, battery: false, home: false, remoteUrl: 'http://192.168.1.42:8765', remoteName: 'http://bayt.local:8765', version: '1.0', android: '14' }); },
    openSetting: function () {}, setHomeApp: function () {},
    quran: function (a, n) {
      window.__CMDS = (window.__CMDS || []).concat(a + ':' + n);
      if (a === 'play') { Q.n = n; Q.pos = 754; Q.paused = false; }
      else if (a === 'toggle') Q.paused = !Q.paused;
      else if (a === 'next') Q.n++;
      else if (a === 'prev') Q.n--;
      else if (a === 'skip') Q.pos += n;
      else if (a === 'seek') Q.pos = n;
      else if (a === 'stop') Q.n = 0;
    },
    quranState: function () { return JSON.stringify({ n: Q.n, playing: Q.n > 0 && !Q.paused, paused: Q.n > 0 && Q.paused, loading: false, pos: Q.pos, dur: 1986, reciter: S.quranReciter }); },
    quranStep: function (n, dir) { return n + dir; },
    quranVolume: function (v) { S.quranVol = v; }, quranShuffle: function (on) { S.quranShuffle = on; }, quranRepeat: function (m) { S.quranRepeat = m; },
    reciters: function () { return JSON.stringify([{ id: '1-1', name: 'إسلام صبحي', kind: 'حفص عن عاصم - مرتل', server: '', list: '' }, { id: '2-1', name: 'مشاري العفاسي', kind: 'حفص عن عاصم - مرتل', server: '', list: '' }]); },
    quranReport: function () {}, adhanYtEnd: function () {}, adhanFallback: function () {},
    recitersCached: function () { return this.reciters(); }, chooseReciter: function () {},
    setAdhanMaster: function (on) { S.adhanMaster = on; }
  };
})();
