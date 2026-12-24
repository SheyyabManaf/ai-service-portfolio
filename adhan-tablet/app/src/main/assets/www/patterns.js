/* Islamic geometric wallpapers, drawn as tiling SVG star patterns (no image files needed). */
var Patterns = (function () {
  var SQ3 = Math.sqrt(3);

  function gcd(a, b) { return b ? gcd(b, a % b) : a; }

  /** Path for star polygon {n/k} centred at cx,cy. */
  function star(cx, cy, r, n, k, rot) {
    var g = gcd(n, k), d = '';
    for (var s = 0; s < g; s++) {
      var i = s, first = true;
      do {
        var a = rot + (2 * Math.PI * i) / n;
        d += (first ? 'M' : 'L') + (cx + r * Math.cos(a)).toFixed(2) + ',' + (cy + r * Math.sin(a)).toFixed(2);
        first = false;
        i = (i + k) % n;
      } while (i !== s);
      d += 'Z';
    }
    return d;
  }

  function polygon(cx, cy, r, n, rot) { return star(cx, cy, r, n, 1, rot); }

  function circle(cx, cy, r) {
    return 'M' + (cx - r) + ',' + cy + 'a' + r + ',' + r + ' 0 1,0 ' + 2 * r + ',0a' + r + ',' + r + ' 0 1,0 ' + -2 * r + ',0Z';
  }

  /** Lattice points that cover one tile (corners + optional centre). */
  function points(w, h, centre) {
    var p = [[0, 0], [w, 0], [0, h], [w, h]];
    if (centre) p.push([w / 2, h / 2]);
    return p;
  }

  var DESIGNS = [
    { // eight-pointed khatam stars on a square grid
      name: 'khatam', tile: function (S) {
        var d = '';
        points(S, S, true).forEach(function (p) {
          d += star(p[0], p[1], S * 0.36, 8, 3, Math.PI / 8);
          d += polygon(p[0], p[1], S * 0.17, 8, Math.PI / 8);
        });
        return { w: S, h: S, d: d };
      }
    },
    { // six-pointed stars on a hexagonal grid
      name: 'hexagram', tile: function (S) {
        var h = S * SQ3, d = '';
        points(S, h, true).forEach(function (p) {
          d += star(p[0], p[1], S * 0.58, 6, 2, Math.PI / 2);
          d += polygon(p[0], p[1], S * 0.29, 6, 0);
        });
        return { w: S, h: h, d: d };
      }
    },
    { // twelve-fold rosettes
      name: 'rosette', tile: function (S) {
        var h = S * SQ3, d = '';
        points(S, h, true).forEach(function (p) {
          d += star(p[0], p[1], S * 0.5, 12, 5, 0);
          d += circle(p[0], p[1], S * 0.2);
        });
        return { w: S, h: h, d: d };
      }
    },
    { // interlaced circles
      name: 'circles', tile: function (S) {
        var d = '';
        points(S, S, true).forEach(function (p) {
          d += circle(p[0], p[1], S * 0.5);
          d += star(p[0], p[1], S * 0.22, 8, 2, 0);
        });
        return { w: S, h: S, d: d };
      }
    },
    { // ten-pointed stars
      name: 'ten', tile: function (S) {
        var d = '';
        points(S, S, true).forEach(function (p) {
          d += star(p[0], p[1], S * 0.4, 10, 4, Math.PI / 10);
          d += polygon(p[0], p[1], S * 0.15, 10, 0);
        });
        return { w: S, h: S, d: d };
      }
    }
  ];

  /** CSS background-image value for design i. */
  function css(i, size, color, opacity) {
    var des = DESIGNS[((i % DESIGNS.length) + DESIGNS.length) % DESIGNS.length];
    var t = des.tile(size);
    var svg = '<svg xmlns="http://www.w3.org/2000/svg" width="' + t.w.toFixed(1) + '" height="' + t.h.toFixed(1) + '" viewBox="0 0 ' +
      t.w.toFixed(1) + ' ' + t.h.toFixed(1) + '"><path d="' + t.d + '" fill="none" stroke="' + color + '" stroke-opacity="' + opacity +
      '" stroke-width="1.3" stroke-linejoin="round"/></svg>';
    return 'url("data:image/svg+xml,' + encodeURIComponent(svg) + '")';
  }

  return { count: DESIGNS.length, css: css };
})();
