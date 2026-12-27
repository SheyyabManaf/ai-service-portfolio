/* Player icons, shared by the tablet screen and the phone app. <i data-icon="play"></i> */
(function () {
  'use strict';
  function line(d) { return '<path d="' + d + '" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>'; }
  function solid(d) { return '<path d="' + d + '" fill="currentColor"/>'; }
  function ten(d) {
    return line(d) + '<text x="12" y="16.4" text-anchor="middle" font-size="7.6" font-weight="700" font-family="Cairo, system-ui, sans-serif" fill="currentColor">10</text>';
  }
  var repeat = 'M17 2.5l3.5 3.5L17 9.500M3.500 11.500V10a4 4 0 0 1 4-4h13M7 21.500L3.500 18 7 14.500M20.500 12.500V14a4 4 0 0 1-4 4h-13';
  var ICONS = window.ICONS = {
    play: solid('M7.500 4.200c0-.9 1-1.400 1.700-.9l11 7.800c.6.4.6 1.400 0 1.800l-11 7.800c-.7.5-1.700 0-1.700-.9z'),
    pause: solid('M7 4h2.500a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM14.500 4H17a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-2.500a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z'),
    prev: solid('M19 5.300v13.400c0 .8-.9 1.300-1.600.8L8 13v5.500a1.200 1.200 0 0 1-2.400 0v-13a1.200 1.200 0 0 1 2.400 0V11l9.400-6.500c.7-.5 1.600 0 1.600.8z'),
    next: solid('M5 5.300v13.400c0 .8.9 1.300 1.600.8L16 13v5.500a1.200 1.200 0 0 0 2.400 0v-13a1.200 1.200 0 0 0-2.400 0V11L6.600 4.500C5.900 4 5 4.500 5 5.300z'),
    back10: ten('M7.500 1.500L4 5l3.500 3.500M4 5h8.500a8.500 8.500 0 1 1-8.500 8.500'),
    fwd10: ten('M16.500 1.500L20 5l-3.500 3.500M20 5h-8.500a8.500 8.500 0 1 0 8.500 8.500'),
    shuffle: line('M2.500 18h2.300c1.300 0 2.500-.6 3.300-1.700l6.200-8.600C15 6.600 16.300 6 17.600 6h3.900M18.500 3l3 3-3 3M2.500 6h2.300c1.300 0 2.500.6 3.300 1.700l.6.8M21.500 18h-3.900c-1.300 0-2.600-.6-3.300-1.700l-.6-.8M18.500 15l3 3-3 3'),
    repeat: line(repeat),
    repeat1: line(repeat) + line('M11 10.500l1.300-.7v4.700'),
    stop: solid('M7 5h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z'),
    home: line('M3.500 10.800L12 3.500l8.500 7.300M5.500 9.500V20h13V9.500M10 20v-5.500h4V20'),
    list: line('M8.500 6h12M8.500 12h12M8.500 18h12M4 6h.01M4 12h.01M4 18h.01'),
    volume: solid('M11 5.200v13.600c0 .6-.7.900-1.100.5L6 16H3.500a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1H6l3.900-3.300c.4-.4 1.100-.1 1.100.5z') + line('M15 9a4.200 4.200 0 0 1 0 6M18 6a8.500 8.500 0 0 1 0 12'),
    phone: line('M8 2.500h8a2 2 0 0 1 2 2v15a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2v-15a2 2 0 0 1 2-2zM11 18.500h2'),
    tablet: line('M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM11 17h2')
  };
  window.icon = function (name) { return '<svg viewBox="0 0 24 24" aria-hidden="true">' + ICONS[name] + '</svg>'; };
  /** Puts an icon in an element, leaving it alone when it already shows that one. */
  window.setIcon = function (el, name) {
    if (el.getAttribute('data-shown') === name) return;
    el.setAttribute('data-shown', name);
    el.innerHTML = window.icon(name);
  };
  document.querySelectorAll('[data-icon]').forEach(function (el) { window.setIcon(el, el.getAttribute('data-icon')); });
})();
