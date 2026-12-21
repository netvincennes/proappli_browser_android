package com.proappli.browser.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.proappli.browser.browser.BrowserController

/**
 * Assistant de premier lancement : création d'un compte Nostr ou import
 * (clé collée ou QR code scanné par la caméra). Obligatoire avant d'utiliser le navigateur.
 */
@Composable
fun OnboardingScreen(controller: BrowserController) {
    var name by remember { mutableStateOf("") }
    var importValue by remember { mutableStateOf("") }
    var importName by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Private Browser", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Bienvenue. Pour utiliser le navigateur, créez votre compte Nostr ou importez un compte existant. " +
                "Votre clé privée reste sur cet appareil, chiffrée par Android Keystore.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Créer un compte Nostr", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Une nouvelle identité (npub / nsec) est générée localement. Vous pourrez " +
                        "sauvegarder la clé plus tard dans ⋮ › Identité Nostr.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom (facultatif)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { controller.createIdentity(name) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Créer mon compte Nostr") }
            }
        }

        Spacer(Modifier.height(16.dp))

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Importer un compte existant", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Collez une clé nsec, npub, nprofile ou hex, ou scannez un QR code " +
                        "(nsec / npub / nprofile).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                NostrImportControls(
                    importValue = importValue,
                    onImportValueChange = { importValue = it },
                    importName = importName,
                    onImportNameChange = { importName = it },
                    onImport = {
                        if (controller.importIdentity(importValue, importName)) {
                            importValue = ""
                            importName = ""
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            "Le compte Nostr sert à vous identifier sur les sites compatibles NIP-07 " +
                "(proappli.com, jeux ProAppli…). Votre clé privée ne quitte jamais le navigateur : " +
                "chaque demande est confirmée.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Champ d'import partagé (onboarding et page Identité Nostr) : collage ou scan QR. */
@Composable
fun NostrImportControls(
    importValue: String,
    onImportValueChange: (String) -> Unit,
    importName: String,
    onImportNameChange: (String) -> Unit,
    onImport: () -> Unit,
) {
    val context = LocalContext.current
    val scanQr = rememberQrScanner { contents -> onImportValueChange(contents) }

    OutlinedTextField(
        value = importValue,
        onValueChange = onImportValueChange,
        label = { Text("nsec1… / npub1… / nprofile1… / clé hex") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    Row(Modifier.fillMaxWidth()) {
        TextButton(onClick = {
            val text = readClipboard(context)
            if (text.isNullOrBlank()) {
                Toast.makeText(context, "Presse-papiers vide", Toast.LENGTH_SHORT).show()
            } else {
                onImportValueChange(text.trim())
            }
        }) { Text("Coller") }
        OutlinedButton(
            onClick = { scanQr() },
            modifier = Modifier.weight(1f).padding(start = 6.dp),
        ) { Text("Scanner un QR code") }
    }
    OutlinedTextField(
        value = importName,
        onValueChange = onImportNameChange,
        label = { Text("Nom (facultatif)") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    Spacer(Modifier.height(4.dp))
    Button(
        onClick = onImport,
        enabled = importValue.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Importer") }
}

private fun readClipboard(context: Context): String? {
    return try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    } catch (_: Exception) {
        null
    }
}

/**
 * Lance le scanner QR (ZXing, sans Google Play Services) après avoir demandé la permission caméra.
 * Accepte les QR contenant nsec, npub, nprofile, hex ou une URI nostr:.
 */
@Composable
fun rememberQrScanner(onResult: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scanOptions = remember {
        ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("Scannez un QR code Nostr (npub, nsec, nprofile)")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
    }
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val contents = try {
            ScanContract().parseResult(result.resultCode, result.data).contents
        } catch (_: Exception) {
            null
        }
        if (!contents.isNullOrBlank()) onResult(contents.trim())
    }
    val startScan = {
        try {
            scanLauncher.launch(ScanContract().createIntent(context, scanOptions))
        } catch (_: Exception) {
            Toast.makeText(context, "Scanner QR indisponible sur cet appareil", Toast.LENGTH_SHORT).show()
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startScan()
        else Toast.makeText(context, "Permission caméra refusée", Toast.LENGTH_SHORT).show()
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startScan()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
}

/** Affiche un QR code (npub, nsec…) généré localement avec ZXing core. */
@Composable
fun QrImage(content: String, modifier: Modifier = Modifier) {
    val bitmap = remember(content) { generateQrBitmap(content) }
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = "QR code", modifier = modifier)
    }
}

private fun generateQrBitmap(content: String): Bitmap? {
    return try {
        val size = 640
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                pixels[row + x] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    } catch (_: Exception) {
        null
    }
}
