/* Class Fund prototype behaviour. Mock data only, nothing is saved. */
(function () {
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  function toast(text) {
    var t = document.createElement('div');
    t.className = 'toast';
    t.textContent = text;
    document.body.appendChild(t);
    setTimeout(function () { t.remove(); }, 2200);
  }

  /* Bottom sheets: any [data-open="id"] opens #id, any [data-close] closes the open sheet */
  function openSheet(id) {
    var s = document.getElementById(id);
    if (!s) return;
    $('#overlay').hidden = false;
    s.hidden = false;
  }
  function closeSheets() {
    $$('.sheet').forEach(function (s) { s.hidden = true; });
    var o = $('#overlay');
    if (o) o.hidden = true;
  }
  document.addEventListener('click', function (e) {
    var opener = e.target.closest('[data-open]');
    if (opener) {
      if (opener.dataset.who) {
        $('#who').textContent = opener.dataset.who + ' owes GHS ' + opener.dataset.owed;
        $('#amount').value = '';
        $('#amount').dataset.balance = opener.dataset.owed;
      }
      openSheet(opener.dataset.open);
      return;
    }
    if (e.target.closest('[data-close]') || e.target.id === 'overlay') closeSheets();
  });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') closeSheets(); });

  /* Pay balance shortcut */
  var pay = $('#pay-balance');
  if (pay) pay.addEventListener('click', function () {
    var a = $('#amount');
    a.value = a.dataset.balance || '';
  });

  /* Forms that only show a confirmation in the prototype */
  $$('form[data-toast]').forEach(function (f) {
    f.addEventListener('submit', function (e) {
      e.preventDefault();
      closeSheets();
      toast(f.dataset.toast);
      if (f.dataset.redirect) setTimeout(function () { location.href = f.dataset.redirect; }, 900);
    });
  });

  /* Tabs */
  $$('.tab').forEach(function (tab) {
    tab.addEventListener('click', function () {
      $$('.tab').forEach(function (t) { t.classList.toggle('active', t === tab); });
      $$('.panel').forEach(function (p) { p.hidden = p.id !== tab.dataset.tab; });
    });
  });

  /* Search + chip filter on any [data-list] */
  function setupFilter(list) {
    var search = $('[data-search="' + list.id + '"]');
    var chips = $$('[data-chips="' + list.id + '"] .chip');
    var empty = $('[data-empty="' + list.id + '"]');
    var key = list.dataset.filterKey || 'status';
    var current = 'all';

    function apply() {
      var q = search ? search.value.trim().toLowerCase() : '';
      var shown = 0;
      $$('[data-row]', list).forEach(function (row) {
        var nameOk = !q || (row.dataset.name || '').toLowerCase().indexOf(q) !== -1;
        var chipOk = current === 'all' || row.dataset[key] === current;
        var ok = nameOk && chipOk;
        row.style.display = ok ? '' : 'none';
        if (ok) shown++;
      });
      if (empty) empty.hidden = shown !== 0;
    }
    if (search) search.addEventListener('input', apply);
    chips.forEach(function (chip) {
      chip.addEventListener('click', function () {
        chips.forEach(function (c) { c.classList.toggle('active', c === chip); });
        current = chip.dataset.value;
        apply();
      });
    });
  }
  $$('[data-list]').forEach(setupFilter);

  /* Chat: append the message locally */
  var chat = $('#chat-form');
  if (chat) chat.addEventListener('submit', function (e) {
    e.preventDefault();
    var input = $('#chat-input');
    var text = input.value.trim();
    if (!text) return;
    var wrap = document.createElement('div');
    wrap.className = 'msg me';
    var b = document.createElement('div');
    b.className = 'bubble';
    b.textContent = text;
    wrap.appendChild(b);
    $('#chat-list').appendChild(wrap);
    input.value = '';
    wrap.scrollIntoView({ block: 'nearest' });
  });

  /* New contribution form: show or hide fields by type */
  var typeRadios = $$('input[name="type"]');
  if (typeRadios.length) {
    var sync = function () {
      var type = $('input[name="type"]:checked').value;
      $('#fixed-fields').hidden = type !== 'fixed';
      $('#target-label').textContent = type === 'fixed' ? 'Target (calculated from amount and participants)' : 'Target (optional)';
      $('#target').disabled = type === 'fixed';
      var vis = $('input[name="visibility"][value="' + (type === 'fixed' ? 'full' : 'totals') + '"]');
      if (vis) vis.checked = true;
    };
    typeRadios.forEach(function (r) { r.addEventListener('change', sync); });
    sync();
  }

  /* Participants: select or clear all */
  var all = $('#select-all');
  if (all) all.addEventListener('change', function () {
    $$('.participant').forEach(function (c) { c.checked = all.checked; });
  });
})();