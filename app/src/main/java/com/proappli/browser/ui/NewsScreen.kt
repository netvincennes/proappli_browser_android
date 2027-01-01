package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController

/** Actualités RSS/Atom (pb://news) : flux choisis par l'utilisateur (profiles/default/feeds.json). */
@Composable
fun NewsScreen(controller: BrowserController) {
    var catalogQuery by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    var customUrl by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (controller.newsFeeds.isEmpty()) controller.openNews()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Actualités"), style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text(
            t("Flux RSS/Atom choisis par vous (feeds.json compatible bureau). Rien n'est chargé sans ouvrir la page ou Actualiser."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        NewsSearchPanel(controller)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { controller.refreshNews() },
                enabled = !controller.newsLoading,
                modifier = Modifier.weight(1f),
            ) { Text(if (controller.newsLoading) t("Chargement…") else t("Actualiser")) }
            OutlinedButton(
                onClick = { controller.openInternal(controller.activeTabId, "pb://settings") },
                modifier = Modifier.weight(1f),
            ) { Text(t("Réglages")) }
        }
        controller.newsStatus?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Text(t("Articles"), style = MaterialTheme.typography.titleMedium)
        if (controller.newsArticles.isEmpty()) {
            Text(
                if (controller.newsLoading) t("Chargement des articles…") else t("Aucun article pour l'instant."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            controller.newsArticles.forEach { article ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { controller.navigate(controller.activeTabId, article.url) }
                        .padding(vertical = 6.dp)
                ) {
                    Text(article.title, style = MaterialTheme.typography.bodyMedium)
                    Text(article.source, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider()
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(t("Mes flux ({0})", controller.newsFeeds.size), style = MaterialTheme.typography.titleMedium)
        controller.newsFeeds.forEach { f ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, fontSize = 13.sp)
                    Text(f.url, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                TextButton(onClick = { controller.removeNewsFeed(f.url) }) { Text(t("Retirer")) }
            }
            HorizontalDivider()
        }

        Spacer(Modifier.height(12.dp))
        Text(t("Ajouter un flux du catalogue"), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = catalogQuery,
            onValueChange = { catalogQuery = it },
            placeholder = { Text(t("Rechercher (Le Monde, Korben, BBC…)")) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        val q = catalogQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) emptyList() else controller.newsCatalog.filter {
            it.name.lowercase().contains(q) || it.url.lowercase().contains(q) || it.category.lowercase().contains(q)
        }.take(20)
        if (q.isNotEmpty() && filtered.isEmpty()) {
            Text(t("Aucun flux du catalogue ne correspond."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        filtered.forEach { f ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, fontSize = 13.sp)
                    Text(I18n.text(f.category), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { controller.addNewsFeed(f.name, f.url) }) { Text(t("Ajouter")) }
            }
            HorizontalDivider()
        }

        Spacer(Modifier.height(12.dp))
        Text(t("Ajouter un flux personnalisé"), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = customName, onValueChange = { customName = it },
            label = { Text(t("Nom (facultatif)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        OutlinedTextField(
            value = customUrl, onValueChange = { customUrl = it },
            label = { Text(t("URL du flux RSS/Atom (https://…)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = { if (controller.addNewsFeed(customName, customUrl)) { customName = ""; customUrl = "" } },
            enabled = customUrl.isNotBlank(),
        ) { Text(t("Ajouter le flux")) }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }
}
