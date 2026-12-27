// Renders the UI with mock data and saves screenshots: node shoot.js <www dir> <fixture.json> <out dir>
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const [www, fixture, out, only] = process.argv.slice(2);
const days = fs.readFileSync(fixture, 'utf8');
const mock = fs.readFileSync(path.join(__dirname, 'mock-native.js'), 'utf8');
const shots = [
  { name: 'home-asr', time: '2026-12-24T15:05:00+03:00' },
  { name: 'home-night', time: '2026-12-24T21:40:00+03:00', S: { nightDim: false } },
  { name: 'home-dawn', time: '2026-12-25T06:30:00+03:00' },
  { name: 'home-fajr', time: '2026-12-25T05:40:00+03:00' },
  { name: 'home-morning', time: '2026-12-24T09:30:00+03:00' },
  { name: 'home-maghrib', time: '2026-12-24T17:30:00+03:00' },
  { name: 'home-isha', time: '2026-12-24T19:10:00+03:00' },
  { name: 'home-en', time: '2026-12-24T12:10:00+03:00', S: { lang: 'en' } },
  { name: 'home-portrait', time: '2026-12-24T17:20:00+03:00', w: 800, h: 1280 },
  { name: 'home-ramadan', time: '2027-02-20T17:30:00+03:00' },
  { name: 'calendar', time: '2026-12-24T10:00:00+03:00', act: "App.show('calendar')" },
  { name: 'calendar-ramadan', time: '2027-03-05T10:00:00+03:00', act: "App.show('calendar')" },
  { name: 'settings', time: '2026-12-24T10:00:00+03:00', act: "App.show('settings')" },
  { name: 'settings-azkar', time: '2026-12-24T10:00:00+03:00', act: "App.show('settings'); document.querySelectorAll('.card h3')[4].scrollIntoView()" },
  { name: 'adhan', time: '2026-12-24T15:10:00+03:00', act: "Bayt.onNative('adhan','asr')" },
  { name: 'azkar-file', time: '2026-12-24T06:05:00+03:00', S: { morningUri: 'content://demo', morningName: 'azkar-sabah.mp3' }, act: "Bayt.onNative('azkar_play','morning')" },
  { name: 'settings-azkar-file', time: '2026-12-24T10:00:00+03:00', S: { morningUri: 'content://demo', morningName: 'azkar-sabah.mp3' }, act: "App.show('settings'); document.querySelectorAll('.card h3')[4].scrollIntoView()" },
  { name: 'quran', time: '2026-12-24T10:00:00+03:00', act: "Native.quran('play',18); App.show('quran')" },
  { name: 'quran-list-playing', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both' }, act: "Native.quran('play',18); App.show('quran')" },
  { name: 'player', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both', quranRepeat: 'all' }, act: "App.show('quran'); document.querySelector('[data-surah=\"18\"]').click()" },
  { name: 'player-ar', time: '2026-12-24T10:00:00+03:00', S: { lang: 'ar' }, act: "Native.quran('play',36); App.show('player')" },
  { name: 'player-portrait', time: '2026-12-24T10:00:00+03:00', w: 800, h: 1280, S: { lang: 'both' }, act: "Native.quran('play',55); App.show('player')" },
  { name: 'home-playing', time: '2026-12-24T15:05:00+03:00', S: { lang: 'both' }, act: "Native.quran('play',18); Bayt.onNative('quran','')" },
  { name: 'home-playing-portrait', time: '2026-12-24T15:05:00+03:00', w: 800, h: 1280, S: { lang: 'both' }, act: "Native.quran('play',18); Bayt.onNative('quran','')" },
  { name: 'phone-code', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both' }, act: "App.show('player'); App.Phone.open()" },
  { name: 'settings-remote', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both' }, act: "App.show('settings'); document.querySelector('.remoteQr').scrollIntoView({ block: 'center' })" },
  { name: 'home-dayTheme', time: '2026-12-24T21:00:00+03:00', S: { themeMode: 'day', adhanMaster: false, nightDim: false } },
  { name: 'settings-quran', time: '2026-12-24T10:00:00+03:00', act: "App.show('settings'); document.querySelectorAll('.card h3')[5].scrollIntoView()" },
  { name: 'home-both', time: '2026-12-24T15:05:00+03:00', S: { lang: 'both' } },
  { name: 'quran-both', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both' }, act: "Native.quran('play',18); App.show('quran')" },
  { name: 'adhan-both', time: '2026-12-24T15:10:00+03:00', S: { lang: 'both' }, act: "Bayt.onNative('adhan','asr')" },
  { name: 'settings-quran-yt', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both', quranSource: 'youtube' }, act: "App.show('settings'); document.querySelectorAll('.card h3')[5].scrollIntoView()" },
  { name: 'quran-search-en', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both' }, act: "App.show('quran'); var i=document.getElementById('qSearch'); i.value='ka'; i.dispatchEvent(new Event('input'))" },
  { name: 'quran-search-ar', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both' }, act: "App.show('quran'); var i=document.getElementById('qSearch'); i.value='النا'; i.dispatchEvent(new Event('input'))" },
  { name: 'settings-adhan', time: '2026-12-24T10:00:00+03:00', S: { lang: 'both' }, act: "App.show('settings'); setTimeout(function(){document.getElementById('adhanSound').scrollIntoView({block:'center'})},50)" },
  { name: 'azkar', time: '2026-12-24T06:00:00+03:00', act: "Bayt.onNative('azkar','morning')" },
];
(async () => {
  const browser = await chromium.launch();
  const errors = [];
  for (const s of shots) {
    if (only && !only.split(',').includes(s.name)) continue;
    const ctx = await browser.newContext({ viewport: { width: s.w || 1280, height: s.h || 800 }, timezoneId: 'Asia/Riyadh', locale: 'ar-SA' });
    const page = await ctx.newPage();
    page.on('pageerror', e => errors.push(s.name + ': ' + e.message));
    page.on('console', m => { if (m.type() === 'error') errors.push(s.name + ' console: ' + m.text()); });
    await page.clock.install({ time: new Date(s.time) });
    await page.addInitScript(`window.__DAYS=${days};window.__S=${JSON.stringify(s.S || {})};` + mock);
    await page.goto('file://' + path.resolve(www, 'index.html'));
    await page.clock.runFor(1500);
    if (s.act) { await page.evaluate(s.act); await page.clock.runFor(500); }
    await page.clock.runFor(1000);
    await page.waitForTimeout(4600); // let the wallpaper crossfade finish (CSS runs on real time)
    await page.screenshot({ path: path.join(out, s.name + '.png') });
    await ctx.close();
  }
  await browser.close();
  console.log(errors.length ? 'ERRORS:\n' + errors.join('\n') : 'no page errors');
})();
