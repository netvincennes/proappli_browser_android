package com.proappli.browser.nostr

import com.proappli.browser.data.t

/**
 * Script injecté au démarrage de chaque document (équivalent de NIP07_STUB_JS côté bureau).
 *
 * - window.nostr : getPublicKey, signEvent, getRelays, nip04.encrypt/decrypt.
 *   Les appels passent par l'interface Android PBAndroid.postMessage(JSON) et sont résolus
 *   par window.__pb_nostr_resolve(id, payload) / window.__pb_nostr_reject(id, err).
 * - Variables globales attendues par le SDK PB Games (__pb_nostr_pubkey_hex, __pb_nostr_can_sign,
 *   __pb_identity_name, __pb_profile) : renseignées uniquement sur les pages de jeux proappli.com/_play/
 *   via l'interface PBIdentity (lecture seule, aucune clé privée).
 */
object Nip07Script {
    val STUB_JS: String = """
(function() {
  window.__pb_nostr_pubkey_hex = "";
  window.__pb_nostr_can_sign = true;
  window.__pb_identity_name = "";
  window.__pb_profile = null;
  try {
    var h = String(location.hostname || "").toLowerCase();
    var p = String(location.pathname || "");
    if ((h === "proappli.com" || h === "www.proappli.com") && p.indexOf("/_play/") === 0 && window.PBIdentity) {
      window.__pb_nostr_pubkey_hex = String(PBIdentity.pubkeyHex() || "");
      window.__pb_nostr_can_sign = !!PBIdentity.canSign();
      window.__pb_identity_name = String(PBIdentity.identityName() || "");
      try { window.__pb_profile = JSON.parse(String(PBIdentity.profileJson() || "null")); } catch (e) { window.__pb_profile = null; }
    }
  } catch (e) {}
  if (window.nostr && !window.nostr._isPrivateBrowserStub) return;
  var pubkey = window.__pb_nostr_pubkey_hex || null;
  var canSign = !!window.__pb_nostr_can_sign;
  var pending = new Map();
  window.__pb_nostr_resolve = function(id, payload) {
    var p = pending.get(id); if (!p) return; pending.delete(id);
    try { p.resolve(typeof payload === "string" ? JSON.parse(payload) : payload); }
    catch (e) { p.resolve(payload); }
  };
  window.__pb_nostr_reject = function(id, err) {
    var p = pending.get(id); if (!p) return; pending.delete(id);
    p.reject(new Error(String(err || "Nostr signing failed")));
  };
  function callNative(method, params) {
    return new Promise(function(resolve, reject) {
      try {
        if (!window.PBAndroid) { reject(new Error("Private Browser bridge indisponible")); return; }
        var id = Math.random().toString(36).slice(2) + Date.now().toString(36);
        pending.set(id, {resolve: resolve, reject: reject});
        window.PBAndroid.postMessage(JSON.stringify({id: id, method: method, params: params || {}}));
      } catch (e) { reject(e); }
    });
  }
  window.nostr = {
    _isPrivateBrowser: true,
    _isPrivateBrowserStub: true,
    getPublicKey: async function() {
      if (pubkey) return pubkey;
      return await callNative("getPublicKey", {});
    },
    signEvent: async function(event) {
      if (!canSign) throw new Error("Nostr private key not available in Private Browser");
      var ev = Object.assign({}, event || {});
      ev.pubkey = pubkey || "";
      if (!ev.created_at) ev.created_at = Math.floor(Date.now() / 1000);
      if (!ev.tags) ev.tags = [];
      if (typeof ev.content !== "string") ev.content = String(ev.content == null ? "" : ev.content);
      return await callNative("signEvent", {event: ev});
    },
    getRelays: async function() { return {}; },
    nip04: {
      encrypt: async function(pubkey, plaintext) { return await callNative("nip04.encrypt", {pubkey: pubkey, plaintext: plaintext}); },
      decrypt: async function(pubkey, ciphertext) { return await callNative("nip04.decrypt", {pubkey: pubkey, ciphertext: ciphertext}); }
    }
  };
})();
""".trimIndent()

    /** Types toujours confirmés (comme NIP07_ALWAYS_CONFIRM_KINDS côté bureau). */
    val ALWAYS_CONFIRM_KINDS: Set<Int> = setOf(0, 3, 4, 5, 14, 1059, 10002, 13194)

    /** Hôtes partagés avec des sites de clients : « Toujours » limité aux scores/identifications de jeux. */
    val SHARED_HOSTS: Set<String> = setOf("proappli.com", "www.proappli.com")

    val KIND_LABELS: Map<Int, String> = mapOf(
        0 to t("modifier votre profil Nostr"),
        1 to t("publier une note en votre nom"),
        3 to t("remplacer votre liste d’abonnements"),
        4 to t("envoyer un message privé"),
        5 to t("supprimer des publications"),
        7 to t("réagir à une publication"),
        10002 to t("modifier votre liste de relais"),
        9734 to t("préparer un zap (paiement)"),
        22242 to "vous connecter (authentification relais)",
    )

    /** Même règle que _nip07_can_remember : « Toujours » possible sauf sur les hôtes partagés. */
    fun canRemember(site: String, kind: Int?, content: String, tags: List<List<String>>): Boolean {
        if (site !in SHARED_HOSTS) return true
        if (kind == 22242 && content == "pbgames-auth") return true
        return kind == 30078 && tags.any { it.firstOrNull() == "game" }
    }
}
