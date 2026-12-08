/*
  Live counter for our anniversary.
  26 October 2026, 5:46 pm (local time).

  It shows days, hours, minutes and seconds and updates every second.
  It counts up once when the page opens. To go back to minutes only,
  set SHOW_SECONDS to false.
*/
(function () {
  var SHOW_SECONDS = true;
  var START = new Date(2026, 9, 26, 17, 46, 0); // month is 0-based: 9 = October
  var targets = document.querySelectorAll('[data-together]');
  if (!targets.length) return;

  function pad(value) {
    return value < 10 ? '0' + value : String(value);
  }

  function values() {
    var diff = Math.max(0, Date.now() - START.getTime());
    return [
      { key: 'days', value: Math.floor(diff / 86400000), pad: false },
      { key: 'hours', value: Math.floor(diff / 3600000) % 24, pad: true },
      { key: 'minutes', value: Math.floor(diff / 60000) % 60, pad: true },
      { key: 'seconds', value: Math.floor(diff / 1000) % 60, pad: true }
    ].slice(0, SHOW_SECONDS ? 4 : 3);
  }

  function labelFor(item) {
    return item.key === 'days' && item.value === 1 ? 'day' : item.key;
  }

  function show(item, number) {
    return item.pad ? pad(number) : String(number);
  }

  function build() {
    // Render the real values straight away: the old count-up from zero
    // took 1.4s to settle on the true number, so the first thing the
    // user read was wrong. The seconds still tick every second below.
    var html = values().map(function (item) {
      return '<span class="unit" data-unit="' + item.key + '"><span class="num">' + show(item, item.value) +
        '</span><span class="label">' + labelFor(item) + '</span></span>';
    }).join('');
    targets.forEach(function (target) { target.classList.remove('is-loading'); target.innerHTML = html; });
  }

  function update(progress) {
    var items = values();
    targets.forEach(function (target) {
      items.forEach(function (item) {
        var unit = target.querySelector('[data-unit="' + item.key + '"]');
        if (!unit) return;
        unit.querySelector('.num').textContent = show(item, Math.round(item.value * progress));
        unit.querySelector('.label').textContent = labelFor(item);
      });
    });
  }

  build();


  setInterval(function () { update(1); }, SHOW_SECONDS ? 1000 : 30000);
})();
