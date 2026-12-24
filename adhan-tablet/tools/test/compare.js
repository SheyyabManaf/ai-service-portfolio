// Compares PrayerCalc output (stdin CSV) with the adhan-js reference library.
const adhan = require(process.argv[2]);
const map = { umm_al_qura: 'UmmAlQura', mwl: 'MuslimWorldLeague', isna: 'NorthAmerica', egypt: 'Egyptian',
  karachi: 'Karachi', dubai: 'Dubai', kuwait: 'Kuwait', qatar: 'Qatar', singapore: 'Singapore', turkey: 'Turkey' };
const keys = ['fajr', 'sunrise', 'dhuhr', 'asr', 'maghrib', 'isha'];
let n = 0, worst = 0, over1 = 0; const lines = require('fs').readFileSync(0, 'utf8').trim().split('\n');
const worstBy = {};
for (const line of lines) {
  const [city, lat, lng, m, h, date, ...ts] = line.split(',');
  let params;
  if (m === 'uoif') { params = adhan.CalculationMethod.Other(); params.fajrAngle = 12; params.ishaAngle = 12; }
  else params = adhan.CalculationMethod[map[m]]();
  params.madhab = h === '1' ? adhan.Madhab.Hanafi : adhan.Madhab.Shafi;
  params.highLatitudeRule = adhan.HighLatitudeRule.MiddleOfTheNight;
  const [Y, M, D] = date.split('-').map(Number);
  const pt = new adhan.PrayerTimes(new adhan.Coordinates(+lat, +lng), new Date(Y, M - 1, D), params);
  keys.forEach((k, i) => {
    const diff = Math.abs(pt[k].getTime() - Number(ts[i])) / 60000;
    n++; if (diff > 1) { over1++; const key = city + ' ' + m + ' ' + k; worstBy[key] = Math.max(worstBy[key] || 0, diff); }
    worst = Math.max(worst, diff);
  });
}
console.log(`compared ${n} times; worst diff ${worst} min; ${over1} differ by more than 1 min`);
Object.entries(worstBy).sort((a, b) => b[1] - a[1]).slice(0, 25).forEach(e => console.log(' ', e[0], e[1]));
