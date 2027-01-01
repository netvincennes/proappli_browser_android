package com.proappli.browser.browser

import com.proappli.browser.data.t
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.SpeechModel
import com.proappli.browser.data.SpeechToText
import com.proappli.browser.data.Transcript
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Transcrire un son ou une vidéo en texte, sur le téléphone. Appelé sur le fil principal. save(nom, texte) : chemin du fichier écrit, ou null. */
class TranscribeController(
    private val context: Context, private val scope: CoroutineScope, private val toast: (String) -> Unit, private val save: suspend (String, String) -> String?,
) {
    private val model = SpeechModel(File(context.noBackupFilesDir, "transcription"))
    private val http by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build() }
    @Volatile private var stopped = false

    val supported = SpeechToText.supported(context)
    /** Ce qui se passe, affiché en haut de Mes fichiers ; vide : rien. */
    var status by mutableStateOf("")
        private set
    var percent by mutableStateOf(-1)
        private set
    var running by mutableStateOf(false)
        private set
    /** Dernière transcription écrite. */
    var done by mutableStateOf<String?>(null)
        private set
    var installed by mutableStateOf(model.ready)
        private set

    val installedMb get() = (model.installedBytes / 1_000_000).toInt()

    fun start(uri: Uri, name: String) {
        if (running) { toast(t("Une transcription est déjà en cours.")); return }
        if (!supported) { toast(t("La transcription demande un téléphone 64 bits.")); return }
        running = true
        stopped = false
        done = null
        last = ""
        step(t("Préparation…"), -1)
        TranscribeService.cancel = { stop() }
        TranscribeService.begin(context)
        val title = name.substringBeforeLast('.').ifBlank { t("Son") }
        scope.launch {
            try {
                val rows = withContext(Dispatchers.Default) {
                    if (!model.ready) model.install(http, { p -> later(if (p < 100) t("Installation : {0} %", p) else t("Préparation du modèle…"), if (p < 100) p else -1) }) { stopped }
                    later(t("Transcription de « {0} »", title), -1)
                    SpeechToText(context, model).run(uri, { p -> later(t("Transcription de « {0} » : {1} %", title, p), p) }) { stopped }
                }
                if (rows.isEmpty()) throw IOException(t("Aucune parole reconnue dans ce fichier."))
                val path = save("$title - transcription.md", Transcript.document(title, name, rows)) ?: throw IOException(t("Votre dossier est introuvable : le texte n’a pas pu être écrit."))
                done = path
                step(t("Transcription terminée."), -1)
            } catch (_: InterruptedException) {
                step(t("Transcription arrêtée. Rien n’a été enregistré."), -1)
            } catch (e: IOException) {
                step(e.message ?: t("Transcription impossible."), -1)
            } catch (e: kotlinx.coroutines.CancellationException) {
                stopped = true
                throw e
            } catch (e: Throwable) {        // moteur absent ou mémoire insuffisante
                android.util.Log.w("transcription", e)
                step(t("Le moteur de transcription s’est arrêté. Rien n’a été enregistré."), -1)
            } finally {
                running = false
                installed = model.ready
                TranscribeService.end(context)
            }
        }
    }

    fun stop() { stopped = true }

    fun close() { if (!running) { status = ""; done = null } }

    fun remove() {
        if (running) return
        scope.launch { withContext(Dispatchers.IO) { model.remove() }; installed = false; toast(t("Modèle de transcription effacé.")) }
    }

    private fun step(text: String, p: Int) { status = text; percent = p }

    @Volatile private var last = ""

    /** Avancement donné par le calcul : seulement quand il change. */
    private fun later(text: String, p: Int) {
        if (text == last) return
        last = text
        scope.launch { if (running && !stopped) { step(text, p); TranscribeService.show(context, text, p) } }
    }
}
