package com.proappli.browser.data

/** Sources et bibliothèques citées à la fin de pb://about. */
data class Credit(val name: String, val url: String, val fr: String, val en: String, val license: String = "")

object Credits {
    val SERVICES = listOf(
        Credit("Open-Meteo", "https://open-meteo.com/", "météo, qualité de l'air et recherche de villes", "weather, air quality and city search", "CC BY 4.0"),
        Credit("Project Gutenberg", "https://www.gutenberg.org/", "livres libres", "free books"),
        Credit("Internet Archive", "https://archive.org/", "livres libres", "free books"),
        Credit("Wikisource", "https://wikisource.org/", "livres libres", "free books"),
        Credit("Openverse", "https://openverse.org/", "images libres", "free images"),
        Credit("PairDrop", "https://pairdrop.net/", "envoi direct de fichiers", "direct file sending", "GPL-3.0"),
        Credit("iptv-org", "https://github.com/iptv-org/iptv", "listes publiques de chaînes de télévision", "public TV channel lists"),
        Credit("Free-TV", "https://github.com/Free-TV/IPTV", "liste de chaînes gratuites", "free channel list"),
        Credit("XMLTV Fr", "https://xmltvfr.fr/", "programme de télévision", "TV programme"),
        Credit("StevenBlack hosts", "https://github.com/StevenBlack/hosts", "liste de blocage", "blocklist"),
        Credit("AdAway", "https://adaway.org/", "liste de blocage", "blocklist"),
        Credit("Phishing Army", "https://phishing.army/", "liste de sites d'hameçonnage", "phishing site list"),
    )
    val LIBRARIES = listOf(
        Credit("Android System WebView (Chromium)", "https://www.chromium.org/", "moteur web", "web engine"),
        Credit("Kotlin, coroutines", "https://kotlinlang.org/", "langage", "language", "Apache-2.0"),
        Credit("AndroidX, Jetpack Compose", "https://developer.android.com/jetpack", "interface", "interface", "Apache-2.0"),
        Credit("Media3 ExoPlayer", "https://github.com/androidx/media", "TV en direct, audio et vidéo", "live TV, audio and video", "Apache-2.0"),
        Credit("OkHttp", "https://github.com/square/okhttp", "connexions réseau", "network connections", "Apache-2.0"),
        Credit("Bouncy Castle", "https://www.bouncycastle.org/", "chiffrement", "encryption", "MIT"),
        Credit("Office Portraits (ProAppli)", "https://github.com/netvincennes/proappli-avatars", "visages des profils Nostr, conçus par David J. Chemla avec l'aide d'une IA", "faces of Nostr profiles, designed by David J. Chemla with the help of an AI", "CC0 1.0"),
        Credit("DiceBear", "https://www.dicebear.com/", "méthode de calcul des visages", "method used to compute the faces", "MIT"),
        Credit("mumuy/pacman", "https://github.com/mumuy/pacman", "labyrinthes du jeu Glouton", "mazes of the Glouton game", "MIT"),
        Credit("sherpa-onnx", "https://github.com/k2-fsa/sherpa-onnx", "transcription des sons et vidéos", "audio and video transcription", "Apache-2.0"),
        Credit("NVIDIA NeMo FastConformer", "https://catalog.ngc.nvidia.com/orgs/nvidia/teams/nemo/models/stt_multilingual_fastconformer_hybrid_large_pc_blend_eu", "modèle de transcription, téléchargé à la demande", "transcription model, downloaded on demand", "NVIDIA NGC Terms of Use"),
        Credit("yt-dlp", "https://github.com/yt-dlp/yt-dlp", "enregistrement des vidéos et musiques", "saving videos and music", "Unlicense"),
        Credit("youtubedl-android", "https://github.com/yausername/youtubedl-android", "yt-dlp, Python et QuickJS sur Android", "yt-dlp, Python and QuickJS on Android", "GPL-3.0"),
        Credit("jbzip2", "https://code.google.com/archive/p/jbzip2/", "décompression", "decompression", "MIT"),
        Credit("ZXing Android Embedded", "https://github.com/journeyapps/zxing-android-embedded", "QR codes", "QR codes", "Apache-2.0"),
    )
}
