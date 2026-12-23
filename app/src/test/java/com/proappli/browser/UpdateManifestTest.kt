package com.proappli.browser

import com.proappli.browser.data.UpdateException
import com.proappli.browser.data.UpdateInfo
import com.proappli.browser.data.UpdateManifest
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64

class UpdateManifestTest {

    private fun keyPair(): Pair<Ed25519PrivateKeyParameters, String> {
        val gen = Ed25519KeyPairGenerator()
        gen.init(Ed25519KeyGenerationParameters(SecureRandom()))
        val kp = gen.generateKeyPair()
        val pub = (kp.public as Ed25519PublicKeyParameters).encoded
        return (kp.private as Ed25519PrivateKeyParameters) to Base64.getEncoder().encodeToString(pub)
    }

    private fun sign(payload: JSONObject, priv: Ed25519PrivateKeyParameters): ByteArray {
        val body = payload.toString().toByteArray(Charsets.UTF_8)
        val signer = Ed25519Signer()
        signer.init(true, priv)
        signer.update(body, 0, body.size)
        val sig = signer.generateSignature()
        val enc = Base64.getEncoder()
        return JSONObject()
            .put("payload", enc.encodeToString(body))
            .put("sig", enc.encodeToString(sig))
            .toString().toByteArray(Charsets.UTF_8)
    }

    private fun payload(version: String = "0.2.0", product: String = UpdateManifest.PRODUCT): JSONObject {
        return JSONObject()
            .put("product", product)
            .put("version", version)
            .put("version_code", 4)
            .put("date", "2026-12-23")
            .put("notes_fr", "Notes")
            .put("notes_en", "Notes EN")
            .put(
                "files",
                JSONObject().put(
                    "apk",
                    JSONObject()
                        .put("url", UpdateManifest.ALLOWED_PREFIX + "private-browser_0.2.0_android.apk")
                        .put("sha256", "a".repeat(64))
                        .put("size", 1234)
                )
            )
    }

    @Test
    fun embeddedPublicKeyMatchesDesktop() {
        // Même clé publique Ed25519 que core/updates.py (PUBLIC_KEYS) côté bureau.
        assertEquals("RyNbUf9K3FFk8Yhe9Vd8xLBfz5fgZPuuxLpY2zUP5eY=", UpdateManifest.PUBLIC_KEYS.first())
    }

    @Test
    fun signedManifestIsAccepted() {
        val (priv, pubB64) = keyPair()
        val raw = sign(payload(), priv)
        val info = UpdateManifest.verifyManifest(raw, listOf(pubB64))
        assertEquals("0.2.0", info.version)
        assertEquals(4, info.versionCode)
        assertEquals("Notes", info.notes("fr"))
        assertEquals("Notes EN", info.notes("en"))
        assertEquals("a".repeat(64), info.apk?.sha256)
        // Aller-retour JSON (état enregistré)
        val roundTrip = UpdateInfo.fromJson(info.toJson())
        assertEquals(info, roundTrip)
    }

    @Test
    fun tamperedPayloadIsRejected() {
        val (priv, pubB64) = keyPair()
        val raw = sign(payload(), priv)
        val outer = JSONObject(String(raw))
        val body = JSONObject(String(Base64.getDecoder().decode(outer.getString("payload"))))
        body.put("version", "9.9.9")
        outer.put("payload", Base64.getEncoder().encodeToString(body.toString().toByteArray()))
        try {
            UpdateManifest.verifyManifest(outer.toString().toByteArray(), listOf(pubB64))
            fail("signature invalide acceptée")
        } catch (e: UpdateException) {
            assertTrue(e.message!!.contains("Signature"))
        }
    }

    @Test
    fun wrongProductOrUnsignedIsRejected() {
        val (priv, pubB64) = keyPair()
        val raw = sign(payload(product = "private-browser"), priv)
        try {
            UpdateManifest.verifyManifest(raw, listOf(pubB64))
            fail("autre produit accepté")
        } catch (e: UpdateException) {
            assertTrue(e.message!!.contains("concerne pas"))
        }
        // Manifeste réel non signé → refusé
        try {
            UpdateManifest.verifyManifest("{\"version\":\"9.9.9\"}".toByteArray())
            fail("manifeste non signé accepté")
        } catch (_: UpdateException) {
        }
    }

    @Test
    fun badFileUrlIsRejected() {
        val (priv, pubB64) = keyPair()
        val p = payload()
        p.getJSONObject("files").getJSONObject("apk").put("url", "https://evil.example/app.apk")
        try {
            UpdateManifest.verifyManifest(sign(p, priv), listOf(pubB64))
            fail("URL externe acceptée")
        } catch (e: UpdateException) {
            assertTrue(e.message!!.contains("invalide"))
        }
    }

    @Test
    fun versionComparison() {
        val newer = UpdateInfo(version = "0.2.0", versionCode = 4)
        val same = UpdateInfo(version = "0.2.0", versionCode = 3)
        assertTrue(UpdateManifest.isNewer(newer, 3, "0.2.0"))
        assertFalse(UpdateManifest.isNewer(same, 3, "0.2.0"))
        // sans version_code : comparaison des numéros
        assertTrue(UpdateManifest.isNewer(UpdateInfo(version = "0.2.1"), 0, "0.2.0"))
        assertFalse(UpdateManifest.isNewer(UpdateInfo(version = "0.1.9"), 0, "0.2.0"))
    }
}
