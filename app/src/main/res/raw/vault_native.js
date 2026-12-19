/* VAULT CHAT — شيم الجسر الأصلي: يُحقن بالصفحة الرئيسية فقط (ليس بإطارات الألعاب) */
(function () {
  if (window.__vn) return;
  var N = window.VaultNative;
  if (!N) return;
  window.__vn = 1;

  /* ---------- Notification => إشعارات النظام ---------- */
  var live = {}, order = [];
  function track(n) { live[n.__id] = n; order.push(n.__id); while (order.length > 60) delete live[order.shift()]; }
  function VNotification(title, o) {
    o = o || {};
    this.title = String(title);
    this.body = o.body ? String(o.body) : '';
    this.tag = o.tag ? String(o.tag) : '';
    this.data = o.data;
    this.icon = o.icon || '';
    this.onclick = null; this.onclose = null; this.onshow = null; this.onerror = null;
    this.__id = Math.random().toString(36).slice(2);
    track(this);
    var peer = (o.data && o.data.peer != null) ? String(o.data.peer) : '';
    var ic = (typeof o.icon === 'string' && o.icon.indexOf('data:image') === 0) ? o.icon : '';
    try { N.showNotification(this.__id, this.title, this.body, this.tag, peer, ic); } catch (e) {}
  }
  VNotification.prototype.close = function () { try { N.notifCancel(this.tag || this.__id); } catch (e) {} };
  VNotification.prototype.addEventListener = function (t, f) { if (!this['on' + t]) this['on' + t] = f; };
  VNotification.prototype.removeEventListener = function (t, f) { if (this['on' + t] === f) this['on' + t] = null; };
  Object.defineProperty(VNotification, 'permission', {
    get: function () { try { return N.notifPerm(); } catch (e) { return 'denied'; } }
  });
  VNotification.maxActions = 0;
  VNotification.requestPermission = function (cb) {
    return new Promise(function (res) {
      var s = VNotification.permission;
      if (s !== 'default') { res(s); if (cb) try { cb(s); } catch (e) {} return; }
      window.__vnPerm = function (x) { res(x); if (cb) try { cb(x); } catch (e) {} };
      try { N.notifRequest(); } catch (e) { res('denied'); }
    });
  };
  window.Notification = VNotification;

  /* نقر الإشعار: ننفّذ onclick الأصلي للتطبيق، وإلا نرسل رسالة openChat كما كان يفعل الـ Service Worker */
  window.__vnOpen = function (tag, peer) {
    for (var i = order.length - 1; i >= 0; i--) {
      var n = live[order[i]];
      if (n && tag && n.tag === tag && typeof n.onclick === 'function') { try { n.onclick({ target: n }); } catch (e) {} return; }
    }
    if (peer) {
      try { navigator.serviceWorker && navigator.serviceWorker.dispatchEvent(new MessageEvent('message', { data: { openChat: peer } })); } catch (e) {}
    }
  };

  /* ---------- البصمة: WebAuthn => BiometricPrompt ---------- */
  var wait = {};
  window.__vnBio = function (id, ok, err) {
    var w = wait[id]; if (!w) return; delete wait[id];
    if (ok) w.res(); else w.rej(err || 'NotAllowedError');
  };
  function bio() {
    return new Promise(function (res, rej) {
      var id = 'b' + Math.random().toString(36).slice(2);
      wait[id] = { res: res, rej: rej };
      try { N.bioAuth(id); } catch (e) { delete wait[id]; rej('NotSupportedError'); }
    });
  }
  function dex(n) { try { return new DOMException(n, n); } catch (e) { var x = new Error(n); x.name = n; return x; } }
  var avail = false; try { avail = !!N.bioAvailable(); } catch (e) {}
  if (avail) {
    if (!window.PublicKeyCredential) window.PublicKeyCredential = function () {};
    window.PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable = function () { return Promise.resolve(true); };
    var oc = navigator.credentials, ocreate = oc && oc.create && oc.create.bind(oc), oget = oc && oc.get && oc.get.bind(oc);
    var shim = {
      create: function (o) {
        if (o && o.publicKey) return bio().then(function () {
          var raw = new Uint8Array(16); crypto.getRandomValues(raw);
          return { type: 'public-key', id: '', rawId: raw.buffer, response: {} };
        }, function (e) { throw dex(e); });
        return ocreate ? ocreate(o) : Promise.reject(dex('NotSupportedError'));
      },
      get: function (o) {
        if (o && o.publicKey) return bio().then(function () { return { type: 'public-key', id: '', response: {} }; }, function (e) { throw dex(e); });
        return oget ? oget(o) : Promise.reject(dex('NotSupportedError'));
      },
      store: function () { return Promise.resolve(); },
      preventSilentAccess: function () { return Promise.resolve(); }
    };
    try { Object.defineProperty(navigator, 'credentials', { value: shim, configurable: true }); } catch (e) {}
  }

  /* ---------- مشاركة النظام ---------- */
  if (!navigator.share) {
    navigator.share = function (d) {
      d = d || {};
      if (d.files && d.files.length) return Promise.reject(dex('NotSupportedError'));
      try { N.share(String(d.title || ''), String(d.text || ''), String(d.url || '')); return Promise.resolve(); }
      catch (e) { return Promise.reject(dex('NotAllowedError')); }
    };
    navigator.canShare = function (d) { return !(d && d.files && d.files.length); };
  }

  /* ---------- اسم الملف عند تنزيل a[download] ---------- */
  document.addEventListener('click', function (e) {
    var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
    if (a && a.download) try { N.dlHint(a.download); } catch (x) {}
  }, true);
  var ac = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    if (this.hasAttribute('download') && this.download) try { N.dlHint(this.download); } catch (x) {}
    return ac.apply(this, arguments);
  };

  /* ---------- لون شريط الحالة = theme-color ---------- */
  var last = '';
  function tc() {
    try {
      var m = document.querySelector('meta[name=theme-color]'), c = m && m.getAttribute('content');
      if (c && c !== last) { last = c; N.setThemeColor(c); }
    } catch (e) {}
  }
  tc(); setInterval(tc, 1000);
})();
