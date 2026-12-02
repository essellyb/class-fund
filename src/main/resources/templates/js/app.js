/* Class Fund page behaviour: sheets, tabs, filters and form helpers. The chat part is still mock-only. */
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
      var target = opener.dataset.open;

      /* Record payment: the Record button carries data-member, data-name and data-balance */
      if (target === 'pay-sheet') {
        var balance = opener.dataset.balance || '';
        $('#pay-member').value = opener.dataset.member || '';
        $('#pay-who').textContent = opener.dataset.name + (balance ? ' owes GHS ' + balance : '');
        var amount = $('#pay-amount');
        amount.value = '';
        amount.dataset.balance = balance;
        $('#pay-balance').hidden = !balance;
        $('#pay-ref').value = '';
        $('#pay-note').value = '';
        syncReference();
      }

      /* Void payment: the Void button carries data-action (the form URL) and data-summary */
      if (target === 'void-sheet') {
        $('#void-form').action = opener.dataset.action;
        $('#void-summary').textContent = opener.dataset.summary || '';
        $('#void-reason').value = '';
      }

      openSheet(target);
      return;
    }
    if (e.target.closest('[data-close]') || e.target.id === 'overlay') closeSheets();
  });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') closeSheets(); });

  /* "Use full balance" fills the amount with what the member still owes */
  var pay = $('#pay-balance');
  if (pay) pay.addEventListener('click', function () {
    var a = $('#pay-amount');
    a.value = a.dataset.balance || '';
  });

  /* The reference box follows the payment method: MoMo reference, bank statement reference, or none for cash */
  function syncReference() {
    var method = $('#pay-method');
    var field = $('#pay-ref-field');
    var input = $('#pay-ref');
    var label = $('#pay-ref-label');
    if (!method || !field || !input || !label) return;
    if (method.value === 'CASH') {
      field.hidden = true;
      input.value = '';
    } else {
      field.hidden = false;
      label.textContent = method.value === 'BANK' ? 'Bank statement reference (optional)' : 'MoMo reference (optional)';
    }
  }
  var payMethod = $('#pay-method');
  if (payMethod) payMethod.addEventListener('change', syncReference);

  /* Forms marked data-once can only be submitted once, so a double tap cannot record a payment twice */
  document.addEventListener('submit', function (e) {
    var f = e.target;
    if (!f.matches || !f.matches('form[data-once]')) return;
    if (f.dataset.submitting === 'true') { e.preventDefault(); return; }
    f.dataset.submitting = 'true';
    $$('button:not([type="button"])', f).forEach(function (b) { b.disabled = true; });
  });
  /* Coming back with the browser's back button should not leave the buttons disabled */
  window.addEventListener('pageshow', function (e) {
    if (!e.persisted) return;
    $$('form[data-once]').forEach(function (f) {
      f.dataset.submitting = 'false';
      $$('button:not([type="button"])', f).forEach(function (b) { b.disabled = false; });
    });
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
    var sync = function (fromChange) {
      var type = $('input[name="type"]:checked').value;
      $('#fixed-fields').hidden = type !== 'fixed';
      $('#target-label').textContent = type === 'fixed' ? 'Target (calculated from amount and participants)' : 'Target (optional)';
      $('#target').disabled = type === 'fixed';
      if (fromChange === true) {
        var vis = $('input[name="visibility"][value="' + (type === 'fixed' ? 'full' : 'totals') + '"]');
        if (vis) vis.checked = true;
      }
    };
    typeRadios.forEach(function (r) { r.addEventListener('change', function () { sync(true); }); });
    sync(false);
  }

  /* Participants: select or clear all */
  var all = $('#select-all');
  if (all) all.addEventListener('change', function () {
    $$('.participant').forEach(function (c) { c.checked = all.checked; });
  });
})();

/* Copy-to-clipboard buttons: <button data-copy="#some-input"> */
(function () {
  function toast(text) {
    var t = document.createElement('div');
    t.className = 'toast';
    t.textContent = text;
    document.body.appendChild(t);
    setTimeout(function () { t.remove(); }, 2200);
  }
  document.addEventListener('click', function (e) {
    var btn = e.target.closest('[data-copy]');
    if (!btn) return;
    var input = document.querySelector(btn.dataset.copy);
    if (!input) return;
    input.select();
    var done = function () { toast('Link copied'); };
    if (navigator.clipboard && window.isSecureContext) {
      navigator.clipboard.writeText(input.value).then(done);
    } else {
      document.execCommand('copy');
      done();
    }
  });
})();