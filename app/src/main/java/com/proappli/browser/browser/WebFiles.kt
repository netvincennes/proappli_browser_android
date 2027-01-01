package com.proappli.browser.browser

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.proappli.browser.data.UserFolder
import com.proappli.browser.data.t
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.Base64
import java.util.UUID

/** Fichiers des sites : choix d'un fichier à envoyer, et téléchargement des fichiers fabriqués par la page (blob:), comme ceux reçus avec PairDrop. */
class WebFiles(private val activity: ComponentActivity, private val keep: suspend (File, String, Boolean) -> String, private val toast: (String) -> Unit) {
    private var waiting: ValueCallback<Array<Uri>>? = null

    private val picker = activity.activityResultRegistry.register("site-files", ActivityResultContracts.StartActivityForResult()) { r ->
        val uris = WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)?.toList()
            ?: r.data?.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } } ?: emptyList()
        // Jamais un fichier privé de l'application, même proposé par une autre application.
        val ok = uris.filter { it.scheme == "content" && it.authority?.startsWith(activity.packageName) != true }
        waiting?.onReceiveValue(if (ok.isEmpty()) null else ok.toTypedArray())
        waiting = null
    }

    fun choose(callback: ValueCallback<Array<Uri>>, p: WebChromeClient.FileChooserParams): Boolean {
        waiting?.onReceiveValue(null)
        waiting = callback
        val types = p.acceptTypes.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
            .map { if (it.startsWith(".")) android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.drop(1).lowercase()) ?: "*/*" else it }.distinct()
        val i = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(types.singleOrNull() ?: "*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE)
        if (types.size > 1 && "*/*" !in types) i.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
        return try { picker.launch(i); true } catch (_: ActivityNotFoundException) {
            waiting = null
            toast(t("Aucune application pour choisir un fichier."))
            false
        }
    }

    private class Part(val file: File, val out: OutputStream, val name: String, val record: Boolean)

    private val parts = HashMap<String, Part>()

    /** La page donne le fichier par morceaux. Le jeton, tiré au hasard ici, est donné à la seule page qui a demandé ce téléchargement. */
    fun saveBlob(web: WebView, url: String, fallback: String, record: Boolean) {
        val token = UUID.randomUUID().toString()
        val u = JSONObject.quote(url)
        val js = "(async function(){var k='$token',n='';try{var s=window.__pbBlobs&&window.__pbBlobs[$u];n=s?s.n:'';var b=s?await s.b:await(await fetch($u)).blob();" +
            "if(!PBFiles.open(k,n,b.type))return;for(var i=0;i<b.size;i+=786432){var a=new Uint8Array(await b.slice(i,i+786432).arrayBuffer()),t='';" +
            "for(var j=0;j<a.length;j+=32768)t+=String.fromCharCode.apply(null,a.subarray(j,j+32768));if(!PBFiles.part(k,btoa(t)))return}PBFiles.close(k,true)}" +
            "catch(e){PBFiles.close(k,false)}finally{if(window.__pbBlobs)delete window.__pbBlobs[$u]}})()"
        synchronized(parts) { asked[token] = fallback to record }
        web.evaluateJavascript(js, null)
    }

    private val asked = HashMap<String, Pair<String, Boolean>>()

    inner class Bridge {
        @JavascriptInterface
        fun open(token: String, name: String, type: String): Boolean = synchronized(parts) {
            val (fallback, record) = asked.remove(token) ?: return false
            var n = UserFolder.cleanName(name.ifEmpty { fallback }.substringAfterLast('/').substringAfterLast('\\'), "fichier")
            if ('.' !in n) android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type.substringBefore(';'))?.let { n += ".$it" }
            return try {
                val f = File.createTempFile("site", ".part", activity.cacheDir)
                parts[token] = Part(f, f.outputStream().buffered(), n, record)
                true
            } catch (_: Exception) { say(t("Enregistrement impossible.")); false }
        }

        @JavascriptInterface
        fun part(token: String, data: String): Boolean {
            val p = synchronized(parts) { parts[token] } ?: return false
            return try { p.out.write(Base64.getDecoder().decode(data)); true } catch (_: Exception) { close(token, false); false }
        }

        @JavascriptInterface
        fun close(token: String, ok: Boolean) {
            val p = synchronized(parts) { asked.remove(token); parts.remove(token) }
            if (p == null) { if (!ok) say(t("Enregistrement impossible.")); return }
            try {
                p.out.close()
                if (!ok) throw java.io.IOException()
                val where = kotlinx.coroutines.runBlocking { keep(p.file, p.name, !p.record) }
                say(t("Enregistré dans {0} : {1}", where, p.name))
            } catch (_: Exception) {
                say(t("Enregistrement impossible."))
            } finally {
                p.file.delete()
            }
        }
    }

    private fun say(m: String) = activity.runOnUiThread { toast(m) }

    fun close() { waiting?.onReceiveValue(null); waiting = null; picker.unregister() }

    companion object {
        /** Retient le nom et le contenu d'un fichier fabriqué par la page dès le clic : le site peut effacer son adresse juste après. */
        const val KEEP_JS = "(function(){var U=window.URL,m=new Map(),o=U.createObjectURL,v=U.revokeObjectURL,c=HTMLAnchorElement.prototype.click;" +
            "U.createObjectURL=function(b){var u=o.apply(this,arguments);if(b instanceof Blob)m.set(u,b);return u};" +
            "U.revokeObjectURL=function(u){m.delete(String(u));return v.apply(this,arguments)};" +
            "function k(a){if(a&&a.hasAttribute&&a.hasAttribute('download')&&m.has(a.href)){(window.__pbBlobs=window.__pbBlobs||{})[a.href]={n:a.download,b:m.get(a.href)}}}" +
            "document.addEventListener('click',function(e){k(e.target&&e.target.closest&&e.target.closest('a[download]'))},true);" +
            "HTMLAnchorElement.prototype.click=function(){k(this);return c.apply(this,arguments)}})();"
    }
}
