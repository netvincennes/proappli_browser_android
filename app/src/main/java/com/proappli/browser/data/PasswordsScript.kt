package com.proappli.browser.data

/**
 * Script injecté au démarrage de chaque document (même logique que PASSWORDS_JS du bureau) :
 *  - détecte les champs mot de passe visibles ;
 *  - demande au navigateur les identifiants du site (message {t:'query'}) ;
 *  - remplit les champs vides via window.__pbPwFill(origin, [{u,p}…]) ;
 *  - à l'envoi du formulaire, signale {t:'save', u, p, o, a} pour proposer l'enregistrement.
 * Le navigateur ne répond que pour https:// (ou localhost/127.0.0.1) et si l'option est activée.
 */
object PasswordsScript {
    val JS: String = """
(function(){
  if (window.__pbPwInit || !/^https?:$/.test(location.protocol)) return;
  window.__pbPwInit = true;
  function post(m){ try { if (window.PBAndroid) window.PBAndroid.postMessage(JSON.stringify(m)); } catch(e) {} }
  function visible(el){ const r = el.getBoundingClientRect(); return r.width > 0 && r.height > 0 && getComputedStyle(el).visibility !== 'hidden'; }
  function pwFields(root){ return Array.from((root || document).querySelectorAll('input[type=password]')).filter(visible); }
  function userFieldFor(pw){
    const scope = pw.form || document;
    const inputs = Array.from(scope.querySelectorAll('input')).filter(i => visible(i) && /^(text|email|tel|)$/i.test(i.type || ''));
    const tagged = inputs.find(i => /username|email/i.test(i.autocomplete || ''));
    if (tagged) return tagged;
    let best = null;
    for (const i of inputs) { if (i.compareDocumentPosition(pw) & Node.DOCUMENT_POSITION_FOLLOWING) best = i; }
    return best;
  }
  let last = '';
  function capture(root){
    const pws = pwFields(root).filter(p => p.value);
    if (!pws.length) return;
    const tag = p => p.autocomplete || '';
    const other = pws.filter(p => !/current-password/i.test(tag(p)));
    const pw = pws.find(p => /new-password/i.test(tag(p))) || other[other.length - 1] || pws[0];
    const old = pws.find(p => p !== pw && p.value !== pw.value);
    const uf = userFieldFor(pws[0]);
    const msg = { t: 'save', u: uf ? uf.value.trim() : '', p: pw.value, o: old ? old.value : '', a: (pw.form && pw.form.action) || '' };
    const key = msg.u + '\n' + msg.p;
    if (key === last) return;
    last = key;
    post(msg);
  }
  document.addEventListener('submit', e => capture(e.target), true);
  document.addEventListener('keydown', e => { if (e.key === 'Enter' && e.target && e.target.type === 'password') setTimeout(() => capture(e.target.form || document), 0); }, true);
  document.addEventListener('click', e => {
    const b = e.target && e.target.closest && e.target.closest('button,input[type=submit],[role=button]');
    if (b && pwFields(b.form || document).some(p => p.value)) setTimeout(() => capture(b.form || document), 0);
  }, true);

  let logins = [];
  function setVal(el, v){
    const proto = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
    proto.set.call(el, v);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  function fill(){
    if (!logins.length) return;
    const all = pwFields();
    for (const pw of all) {
      const group = all.filter(p => p.form === pw.form);
      if (group.length > 1 && !/current-password/i.test(pw.autocomplete || '') && !(group.length > 2 && pw === group[0])) continue;
      if (pw.value || /new-password/i.test(pw.autocomplete || '')) continue;
      const uf = userFieldFor(pw);
      let l = logins[0];
      if (uf && uf.value) { l = logins.find(x => x.u === uf.value.trim()); if (!l) continue; }
      else if (uf && l.u) setVal(uf, l.u);
      setVal(pw, l.p);
      if (uf && !uf.__pbPw) {
        uf.__pbPw = true;
        uf.addEventListener('change', () => { const m = logins.find(x => x.u === uf.value.trim()); if (m) setVal(pw, m.p); });
      }
    }
  }
  const origin = location.origin;
  Object.defineProperty(window, '__pbPwFill', { value: function(o, list){ if (o !== origin) return; logins = list || []; fill(); } });
  let asked = false, tries = 0;
  function ask(){ if (!asked && pwFields().length) { asked = true; post({ t: 'query' }); } }
  document.addEventListener('DOMContentLoaded', ask);
  const iv = setInterval(() => { ask(); if (asked) fill(); if (++tries > 20) clearInterval(iv); }, 500);
})();
""".trimIndent()
}
