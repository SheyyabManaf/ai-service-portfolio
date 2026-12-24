/* Hijri (Umm al-Qura) dates, Islamic occasions, and the month grid. */
var Hijri = (function () {
  var fmt = new Intl.DateTimeFormat('en-u-ca-islamic-umalqura-nu-latn', {
    day: 'numeric', month: 'numeric', year: 'numeric', timeZone: 'UTC'
  });
  var MONTHS = {
    ar: ['محرم', 'صفر', 'ربيع الأول', 'ربيع الآخر', 'جمادى الأولى', 'جمادى الآخرة', 'رجب', 'شعبان', 'رمضان', 'شوال', 'ذو القعدة', 'ذو الحجة'],
    en: ['Muharram', 'Safar', "Rabi' al-Awwal", "Rabi' al-Thani", 'Jumada al-Ula', 'Jumada al-Akhirah', 'Rajab', "Sha'ban", 'Ramadan', 'Shawwal', "Dhu al-Qa'dah", 'Dhu al-Hijjah']
  };
  var DAY = 86400000;

  /** Civil date (y, m 1-12, d) as a UTC-midnight timestamp. */
  function utc(y, m, d) { return Date.UTC(y, m - 1, d); }

  /** Hijri parts for a UTC-midnight timestamp. */
  function ofUtc(ms) {
    var p = fmt.formatToParts(new Date(ms)), o = {};
    p.forEach(function (x) { if (x.type === 'day' || x.type === 'month' || x.type === 'year') o[x.type] = parseInt(x.value, 10); });
    return { y: o.year, m: o.month, d: o.day };
  }

  /** Hijri parts for a local civil date string 'YYYY-MM-DD', shifted by offset days. */
  function ofIso(iso, offset) {
    var a = iso.split('-').map(Number);
    return ofUtc(utc(a[0], a[1], a[2]) + (offset || 0) * DAY);
  }

  /** UTC-midnight timestamp of the civil day whose Hijri date (with offset) is y/m/d. */
  function toUtc(y, m, d, offset, anchorMs) {
    var a = ofUtc(anchorMs);
    var est = anchorMs + Math.round(((y - a.y) * 12 + (m - a.m)) * 29.5306 + (d - a.d)) * DAY;
    for (var i = 0; i < 12; i++) {
      var h = ofUtc(est + (offset || 0) * DAY);
      var diff = ((h.y - y) * 12 + (h.m - m)) * 30 + (h.d - d);
      if (diff === 0) return est;
      est -= Math.max(-45, Math.min(45, diff)) * DAY;
    }
    return est;
  }

  function monthLength(y, m, offset, anchorMs) {
    var start = toUtc(y, m, 1, offset, anchorMs);
    var h = ofUtc(start + 29 * DAY + (offset || 0) * DAY);
    return h.d === 30 ? 30 : 29;
  }

  /** Occasions on a Hijri date: [{key, major}] */
  function events(h) {
    var out = [];
    var m = h.m, d = h.d;
    if (m === 1 && d === 1) out.push({ key: 'ev_newyear', major: true });
    if (m === 1 && d === 10) out.push({ key: 'ev_ashura', major: true });
    if (m === 9 && d === 1) out.push({ key: 'ev_ramadan', major: true });
    if (m === 9 && d >= 21) out.push({ key: 'ev_last10', major: false });
    if (m === 10 && d === 1) out.push({ key: 'ev_fitr', major: true });
    if (m === 12 && d >= 1 && d <= 8) out.push({ key: 'ev_dhul10', major: false });
    if (m === 12 && d === 9) out.push({ key: 'ev_arafah', major: true });
    if (m === 12 && d === 10) out.push({ key: 'ev_adha', major: true });
    if (m === 12 && d >= 11 && d <= 13) out.push({ key: 'ev_tashreeq', major: false });
    if (d >= 13 && d <= 15 && m !== 9 && m !== 12) out.push({ key: 'ev_white', major: false });
    return out;
  }

  /** Next occurrences of the major occasions from a UTC-midnight day, within ~13 months. */
  function upcoming(fromMs, offset, limit) {
    var seen = {}, out = [];
    for (var i = 0; i < 400 && out.length < (limit || 6); i++) {
      var ms = fromMs + i * DAY;
      var h = ofUtc(ms + (offset || 0) * DAY);
      events(h).forEach(function (e) {
        if (e.major && !seen[e.key]) { seen[e.key] = 1; out.push({ key: e.key, ms: ms, days: i, h: h }); }
      });
    }
    return out;
  }

  return { MONTHS: MONTHS, DAY: DAY, utc: utc, ofUtc: ofUtc, ofIso: ofIso, toUtc: toUtc, monthLength: monthLength, events: events, upcoming: upcoming };
})();
