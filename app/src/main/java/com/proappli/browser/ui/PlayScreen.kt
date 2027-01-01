package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController

data class PlayGame(val name: String, val url: String, val desc: String, val icon: String)

/**
 * Catalogue de pb://play : mêmes jeux web que la page pb://play du bureau (render_play_page).
 * Les jeux sont chargés depuis proappli.com ; le SDK PB Games y détecte Private Browser
 * et l'identité Nostr active (window.__pb_profile / window.nostr).
 */
val PLAY_GAMES: List<PlayGame> = listOf(
    PlayGame("Taxi Gaga", "https://proappli.com/_play/taxigaga/", "Taxi déjanté dans les vraies rues de Paris et de Vincennes : tremplins, défis, police gaffeuse.", "🚕"),
    PlayGame("Échecs", "https://proappli.com/_play/chess/", "Jeu en ligne · identité Nostr, classement", "♟️"),
    PlayGame("Glouton", "https://proappli.com/_play/pacman/", "Labyrinthe dans l'esprit de Pac-Man, au doigt ou à la manette.", "👻"),
    PlayGame("JetDave", "https://proappli.com/_play/jetdave/", "Plateforme et jet pack : 32 niveaux, 8 boss, au doigt ou à la manette.", "🧑‍🚀"),
    PlayGame("Heal Battle", "https://proappli.com/healbattle/webpages/", "Jeu de cartes : remèdes contre problèmes.", "🌿"),
    PlayGame("Jeu de cartes", "https://proappli.com/play-cards.html", "Jeu de cartes en ligne.", "🃏"),
    PlayGame("Quiz", "https://proappli.com/_play/quiz/", "Quiz multijoueur Nostr : chrono, bonus, classement", "🧠"),
    PlayGame("1942", "https://proappli.com/_play/1942/", "Shoot'em up vertical 1 ou 2 joueurs, 4 missions, 4 boss.", "✈️"),
    PlayGame("H-Shoot", "https://proappli.com/_play/hshoot/index.php", "Shoot'em up horizontal : tir chargé, bombes, boss.", "🚀"),
    PlayGame("Casse-briques", "https://proappli.com/_play/bricks.html", "Détruisez tous les blocs.", "🧱"),
    PlayGame("Mini-Bridge", "https://proappli.com/play-bridge.html", "Apprendre le bridge, identité Nostr et classement", "♥"),
    PlayGame("Mini Tanks", "https://proappli.com/_play/minitanks/", "Multijoueur, identité Nostr, classement", "💥"),
    PlayGame("Mini Tanks Campagne", "https://proappli.com/_play/minitanks/campaign.html", "Solo, 12 niveaux, explosions", "🎮"),
    PlayGame("Pingouins", "https://proappli.com/_play/pingouins.html", "Puzzle arcade sur la banquise.", "🐧"),
    PlayGame("Classic Game Zone", "https://classicgamezone.com/games", "Collection de jeux classiques.", "🕹️"),
    PlayGame("Sudoku", "https://baresudoku.com/fr/", "Grilles de sudoku en ligne.", "🔢"),
    PlayGame("Super Mario", "https://mario.game/fr/games/adventure", "Aventure de plates-formes.", "🍄"),
    PlayGame("Turbo Tails", "https://turbo-tails.vercel.app/", "Course de karting.", "🏎️"),
    PlayGame("Smash Karts", "https://smashkarts.io/", "Course de karting multijoueur.", "🚗"),
    PlayGame("Flipper", "https://playboardgames.org/fr/play/pinball", "S'ouvre directement en plein écran.", "🎱"),
    PlayGame("Jeu bébé (2 ans)", "https://proappli.com/_play/babydrag/", "Glisser-déposer pour les tout-petits.", "🧸"),
    PlayGame("Scratch", "https://scratch.mit.edu/", "Créer et explorer des projets Scratch.", "🐱"),
    PlayGame("Blockyard", "https://blockyard.gg/", "Jeu de construction en ligne.", "🏗️"),
    PlayGame("Marble Descent", "https://1beebe.github.io/marble-descent/", "Guidez la bille dans la descente.", "🔮"),
)

@Composable
fun PlayScreen(controller: BrowserController) {
    val ident = controller.identities.firstOrNull { it.id == controller.activeIdentityId }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Jeux ProAppli"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            t("Les jeux se chargent depuis proappli.com. Sur les jeux ProAppli, votre pseudo, votre npub et votre avatar sont reconnus via votre identité Nostr") +
                (ident?.let { " (${it.label})" } ?: "") + ".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        PLAY_GAMES.forEach { game ->
            Surface(
                onClick = { controller.navigate(controller.activeTabId, game.url) },
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(game.icon, fontSize = 24.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(I18n.text(game.name), fontWeight = FontWeight.Medium)
                        Text(
                            I18n.text(game.desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 1.dp))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = { controller.navigate(controller.activeTabId, "https://proappli.com/_play/") },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(t("Tous les jeux (proappli.com/_play/)")) }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
    }
}
