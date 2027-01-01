package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BooksController
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.BookItem
import com.proappli.browser.data.BookSearch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Livres (pb://books) : recherche de livres libres, bibliothèque, lecture et écoute. */
@Composable
fun BooksScreen(controller: BrowserController) {
    val books = controller.books
    LaunchedEffect(Unit) { books.load() }
    if (books.reading != null && books.content != null) BookReaderScreen(controller, books) else if (controller.ai.book != null) BookAiScreen(controller)
    else BooksHome(controller, books)
}

@Composable
private fun Heading(text: String, large: Boolean = false) {
    Text(
        text,
        style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.semantics { heading() },
    )
}

/** Libellé court à l'écran, complet pour TalkBack (« Lire : Candide »). */
private fun Modifier.named(label: String) = this.semantics { contentDescription = label }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BooksHome(controller: BrowserController, books: BooksController) {
    var q by rememberSaveable { mutableStateOf(books.query) }
    var lang by rememberSaveable { mutableStateOf("fr") }
    var langOpen by remember { mutableStateOf(false) }
    var onlyFav by rememberSaveable { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<BookItem?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) books.import(uri) }
    val gap = Arrangement.spacedBy(8.dp)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading(t("Livres"), large = true)
        Text(
            books.status,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        OutlinedTextField(
            value = q, onValueChange = { q = it }, label = { Text(t("Titre ou auteur")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { books.search(q, lang) }),
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = gap) {
            Button(onClick = { books.search(q, lang) }, enabled = q.isNotBlank() && !books.searching) { Text(t("Chercher")) }
            OutlinedButton(onClick = { langOpen = true }) {
                Text(t("Langue : {0}", I18n.text(BookSearch.LANGS[lang]?.first ?: "")))
                DropdownMenu(expanded = langOpen, onDismissRequest = { langOpen = false }) {
                    BookSearch.LANGS.forEach { (k, v) -> DropdownMenuItem(text = { Text(I18n.text(v.first)) }, onClick = { lang = k; langOpen = false }) }
                }
            }
        }
        Text(t("Livres libres et gratuits : Projet Gutenberg, Wikisource, Internet Archive."), style = MaterialTheme.typography.bodySmall)

        if (books.query.isNotEmpty() && !books.searching) {
            Spacer(Modifier.height(14.dp))
            Heading(t("Résultats pour « {0} »", books.query))
            books.results.forEach { r ->
                val mine = books.inLibrary(r)
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(r.title, fontWeight = FontWeight.Medium)
                    Text(listOf(r.author, r.source).filter { it.isNotEmpty() }.joinToString(" — "), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = gap) {
                        when {
                            mine != null && mine.file.isNotEmpty() -> Button(onClick = { books.open(mine) }, modifier = Modifier.named(t("Lire : {0}", r.title))) { Text(t("Lire")) }
                            books.busyRef == r.ref -> Text(t("Téléchargement…"), Modifier.padding(12.dp))
                            r.direct -> Button(
                                onClick = { books.download(r) }, enabled = books.busyRef.isEmpty(), modifier = Modifier.named(t("Télécharger et lire : {0}", r.title)),
                            ) { Text(t("Télécharger et lire")) }
                            r.epubUrl.isNotEmpty() -> OutlinedButton(
                                onClick = { controller.newTab(url = r.epubUrl) }, modifier = Modifier.named(t("Télécharger l’EPUB dans un nouvel onglet : {0}", r.title)),
                            ) { Text(t("Télécharger l’EPUB")) }
                        }
                        val fav = mine?.favorite == true
                        OutlinedButton(
                            onClick = { books.toggleFavorite(r) }, modifier = Modifier.named((if (fav) t("Retirer des favoris : ") else t("Ajouter aux favoris : ")) + r.title),
                        ) { Text(if (fav) t("★ Favori") else t("☆ Favori")) }
                        TextButton(onClick = { controller.newTab(url = r.page) }, modifier = Modifier.named(t("Voir la page dans un nouvel onglet : {0}", r.title))) { Text(t("Voir la page")) }
                    }
                }
                HorizontalDivider()
            }
            Spacer(Modifier.height(10.dp))
            Heading(t("Acheter ou chercher ailleurs"))
            Text(t("Rien n’est envoyé à ces sites avant de toucher un bouton."), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = gap) {
                BookSearch.shops(books.query).forEach { (name, url) -> OutlinedButton(onClick = { controller.newTab(url = url) }) { Text(name) } }
            }
        }

        Spacer(Modifier.height(18.dp))
        Heading(t("Mes livres"))
        FlowRow(horizontalArrangement = gap) {
            Button(onClick = { picker.launch(arrayOf("application/epub+zip", "text/plain", "application/octet-stream")) }) { Text(t("Ajouter un fichier")) }
            OutlinedButton(onClick = { onlyFav = !onlyFav }) { Text(if (onlyFav) t("Voir tous les livres") else t("Voir les favoris")) }
        }
        Text(
            t("Pour lire vos fichiers .epub ici : touchez le fichier dans une autre application, choisissez Private Browser, puis « Toujours » si vous le souhaitez."),
            style = MaterialTheme.typography.bodySmall,
        )
        val shown = books.library.filter { !onlyFav || it.favorite }
        if (shown.isEmpty()) Text(t("Aucun livre ici pour le moment."), Modifier.padding(vertical = 8.dp))
        shown.forEach { b ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(b.title, fontWeight = FontWeight.Medium)
                val info = listOf(b.author, b.source, if (b.chapter > 0) t("partie {0} sur {1}", b.chapter + 1, b.chapters) else "").filter { it.isNotEmpty() }
                if (info.isNotEmpty()) Text(info.joinToString(" — "), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = gap) {
                    when {
                        b.file.isNotEmpty() -> Button(onClick = { books.open(b) }, modifier = Modifier.named(t("Lire : {0}", b.title))) { Text(t("Lire")) }
                        books.canFetch(b) -> Button(
                            onClick = { books.fetch(b) }, enabled = books.busyRef.isEmpty(), modifier = Modifier.named(t("Télécharger et lire : {0}", b.title)),
                        ) { Text(t("Télécharger et lire")) }
                        b.page.startsWith("https://") -> OutlinedButton(
                            onClick = { controller.newTab(url = b.page) }, modifier = Modifier.named(t("Voir la page dans un nouvel onglet : {0}", b.title)),
                        ) { Text(t("Voir la page")) }
                    }
                    if (b.file.isNotEmpty()) {
                        OutlinedButton(onClick = { controller.analyseBook(b) }, modifier = Modifier.named(t("Analyser avec l’IA : {0}", b.title))) { Text(t("Analyser avec l’IA")) }
                    }
                    OutlinedButton(
                        onClick = { books.toggleFavorite(b) }, modifier = Modifier.named((if (b.favorite) t("Retirer des favoris : ") else t("Ajouter aux favoris : ")) + b.title),
                    ) { Text(if (b.favorite) t("★ Favori") else t("☆ Favori")) }
                    TextButton(onClick = { toDelete = b }, modifier = Modifier.named(t("Supprimer : {0}", b.title))) { Text(t("Supprimer")) }
                }
            }
            HorizontalDivider()
        }
        Spacer(Modifier.height(12.dp))
        Text(
            (if (books.folder != null) t("Vos livres sont aussi dans votre dossier proappli. ") else t("Vos livres restent sur cet appareil. ")) +
                t("Un fichier protégé par un verrou numérique (DRM) ne peut pas être lu ici."),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            t("Sans lien avec Sci-Hub, Library Genesis, Anna’s Archive, UbuWeb ou The Pirate Bay."),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp),
        )
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) { Text(t("Retour à l'accueil")) }
    }
    toDelete?.let { b ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(t("Supprimer ce livre ?")) },
            text = { Text(t("« {0} » sera retiré de vos livres et son fichier effacé", b.title) + (if (books.folder != null) t(", aussi dans votre dossier proappli") else "") + ".") },
            confirmButton = { TextButton(onClick = { books.remove(b); toDelete = null }) { Text(t("Supprimer")) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(t("Annuler")) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookReaderScreen(controller: BrowserController, books: BooksController) {
    val item = books.reading ?: return
    val content = books.content ?: return
    val chapter = content.chapters[books.chapter]
    val list = rememberLazyListState(books.target)
    var toc by remember { mutableStateOf(false) }

    LaunchedEffect(books.jump) { list.scrollToItem(books.target) }
    LaunchedEffect(books.spoken) {      // suit la voix, sauf si le paragraphe est déjà bien visible
        val n = books.spoken
        if (n >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == n && it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }) {
            list.animateScrollToItem(n)
        }
    }
    LaunchedEffect(books.chapter) {
        snapshotFlow { list.firstVisibleItemIndex }.collectLatest {
            delay(1200)
            if (!books.speaking) books.savePos(it)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(item.title, maxLines = 2, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { books.toggleSpeech(list.firstVisibleItemIndex) }) { Text(if (books.speaking) t("Pause") else t("Écouter")) }
                OutlinedButton(onClick = { toc = true }, modifier = Modifier.named(t("Sommaire, partie {0} sur {1}", books.chapter + 1, content.chapters.size))) {
                    Text(t("Partie {0}/{1}", books.chapter + 1, content.chapters.size))
                }
                TextButton(onClick = { books.resize(-2) }, modifier = Modifier.named(t("Texte plus petit"))) { Text("A−") }
                TextButton(onClick = { books.resize(2) }, modifier = Modifier.named(t("Texte plus grand"))) { Text("A+") }
                OutlinedButton(onClick = { controller.analyseBook(item) }) { Text(t("Analyser avec l’IA")) }
                TextButton(onClick = { books.close() }) { Text(if (controller.ai.book != null) t("Retour à l’IA") else t("Mes livres")) }
            }
        }
        HorizontalDivider()
        LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
            itemsIndexed(chapter.paras) { i, p ->
                Text(
                    p.text,
                    fontSize = (books.textSize + if (p.heading) 4 else 0).sp,
                    lineHeight = (books.textSize * 1.6f).sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = if (p.heading) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (i == books.spoken) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .padding(vertical = 7.dp)
                        .then(if (p.heading) Modifier.semantics { heading() } else Modifier),
                )
            }
            item {
                FlowRow(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (books.chapter > 0) OutlinedButton(onClick = { books.showChapter(books.chapter - 1) }) { Text(t("Partie précédente")) }
                    if (books.chapter + 1 < content.chapters.size) Button(onClick = { books.showChapter(books.chapter + 1) }) { Text(t("Partie suivante")) }
                }
            }
        }
    }
    if (toc) {
        AlertDialog(
            onDismissRequest = { toc = false },
            title = { Text(t("Sommaire")) },
            text = {
                LazyColumn(state = rememberLazyListState(books.chapter)) {
                    itemsIndexed(content.chapters) { i, c ->
                        TextButton(onClick = { toc = false; books.showChapter(i) }) {
                            Text(c.title, fontWeight = if (i == books.chapter) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { toc = false }) { Text(t("Fermer")) } },
        )
    }
}
