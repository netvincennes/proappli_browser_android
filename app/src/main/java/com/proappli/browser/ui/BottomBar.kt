package com.proappli.browser.ui

import com.proappli.browser.data.t
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.TabState

/** Barre du bas, à portée du pouce : Retour, Accueil, Nouvel onglet, Onglets, Menu. */
@Composable
fun BottomBar(
    canBack: Boolean,
    tabCount: Int,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onNewTab: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    menu: @Composable () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            BarButton(t("Retour"), t("Précédent"), canBack, onBack) { Icon(Icons.Default.ArrowBack, null) }
            BarButton(t("Accueil"), t("Accueil"), true, onHome) { Icon(Icons.Default.Home, null) }
            BarButton(t("Nouveau"), t("Nouvel onglet"), true, onNewTab) { Icon(Icons.Default.Add, null) }
            BarButton(t("Onglets"), if (tabCount > 1) t("Onglets, {0} ouverts", tabCount) else t("Onglets, 1 ouvert"), true, onTabs) {
                Box(
                    Modifier.defaultMinSize(22.dp, 22.dp).border(2.dp, LocalContentColor.current, RoundedCornerShape(5.dp)).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(if (tabCount > 99) "99+" else "$tabCount", fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.weight(1f)) {
                Row { BarButton(t("Menu"), t("Menu"), true, onMenu) { Icon(Icons.Default.MoreVert, null) } }
                menu()
            }
        }
    }
}

@Composable
private fun RowScope.BarButton(label: String, spoken: String, enabled: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    // Le texte suit la taille choisie dans le téléphone, jusqu'à la largeur d'un bouton : cinq mots entiers sur la ligne.
    val density = LocalDensity.current
    val size = with(density) { (11 * density.fontScale.coerceAtMost(1.4f)).dp.toSp() }
    val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(vertical = 5.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CompositionLocalProvider(LocalContentColor provides color) {
            Box(Modifier.heightIn(min = 24.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) { icon() }
            Text(label, fontSize = size, lineHeight = size * 1.3f, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        }
    }
}

/** Onglets ouverts, dans un volet en bas de l'écran. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabsSheet(tabs: List<TabState>, activeId: Long, onSelect: (Long) -> Unit, onClose: (Long) -> Unit, onNew: (Boolean) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        TabsList(tabs, activeId, onSelect, onClose, onNew)
    }
}

@Composable
fun TabsList(tabs: List<TabState>, activeId: Long, onSelect: (Long) -> Unit, onClose: (Long) -> Unit, onNew: (Boolean) -> Unit) {
    val state = rememberLazyListState(tabs.indexOfFirst { it.id == activeId }.coerceAtLeast(0))
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).navigationBarsPadding().padding(bottom = 12.dp)) {
        Text(t("Onglets ouverts : {0}", tabs.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        LazyColumn(Modifier.weight(1f, fill = false), state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(tabs, key = { it.id }) { tab ->
                val current = tab.id == activeId
                val title = tab.title.ifBlank { t("Onglet") }
                Surface(
                    color = if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = if (current) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                ) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = 56.dp).clickable(role = Role.Tab) { onSelect(tab.id) }.semantics { selected = current }.padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (tab.isPrivate) Icon(Icons.Default.Lock, t("Onglet privé"), Modifier.padding(end = 8.dp).size(20.dp))
                            Column {
                                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                                Text(if (tab.url == "pb://home") t("Accueil") else tab.url.removePrefix("https://").removePrefix("www."), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        IconButton(onClick = { onClose(tab.id) }) { Icon(Icons.Default.Close, t("Fermer l’onglet {0}", title)) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ onNew(false) }, Modifier.weight(1f).heightIn(min = 50.dp)) { Icon(Icons.Default.Add, null, Modifier.padding(end = 6.dp).size(18.dp)); Text(t("Nouvel onglet")) }
            OutlinedButton({ onNew(true) }, Modifier.weight(1f).heightIn(min = 50.dp)) { Icon(Icons.Default.Lock, null, Modifier.padding(end = 6.dp).size(18.dp)); Text(t("Onglet privé")) }
        }
    }
}
