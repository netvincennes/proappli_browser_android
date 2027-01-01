package com.proappli.browser.ui

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proappli.browser.browser.BrowserController
import com.proappli.browser.data.Weather
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WeatherScreen(controller: BrowserController) {
    var query by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { controller.openWeather() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(t("Météo"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        // Changer de ville en un geste
        if (controller.weatherSaved.size > 1) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                controller.weatherSaved.forEach { place ->
                    FilterChip(
                        selected = controller.isCurrentWeatherPlace(place),
                        onClick = { controller.chooseWeatherPlace(place) },
                        label = { Text(place.name.substringBefore(",")) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    controller.weatherCityLabel.ifEmpty { t("Aucune ville choisie") },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (controller.weatherLoading) {
                    Text(t("Chargement…"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(
                onClick = { controller.refreshWeather() },
                enabled = !controller.weatherLoading && controller.weatherCityLabel.isNotEmpty(),
            ) { Text(t("Actualiser")) }
        }
        controller.weatherError?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        val snap = controller.weatherSnapshot
        val forecast = snap?.optJSONObject("forecast")
        val current = forecast?.optJSONObject("current")
        if (forecast != null && current != null) {
            Spacer(Modifier.height(10.dp))
            val (desc, icon) = Weather.weatherLabel(current.optInt("weather_code", -1))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("$icon ${fmtTemp(current.optDouble("temperature_2m", Double.NaN))}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(desc, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        t("Ressenti {0} · Humidité {1} % · Vent {2} km/h", fmtTemp(current.optDouble("apparent_temperature", Double.NaN)), current.optInt("relative_humidity_2m", 0), current.optDouble("wind_speed_10m", 0.0).roundToInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val aqi = snap.optJSONObject("air")?.optJSONObject("current")?.optInt("european_aqi", -1)?.takeIf { it >= 0 }
                    if (aqi != null) {
                        Text(t("Qualité de l'air : {0} (EAQI {1})", Weather.aqiLabel(aqi), aqi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(t("Prochains jours"), style = MaterialTheme.typography.titleMedium)
            Weather.dailyRows(forecast).forEach { d ->
                val (label, ic) = Weather.weatherLabel(d.code)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(prettyDate(d.date), modifier = Modifier.weight(1f), fontSize = 13.sp)
                    Text("$ic $label", modifier = Modifier.weight(1.4f), fontSize = 12.sp, maxLines = 1)
                    Text(
                        "${fmtTemp(d.tMin)} / ${fmtTemp(d.tMax)}" + (d.precip?.let { " · $it %" } ?: ""),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }
            val hourly = Weather.hourlyRows(forecast, 8)
            if (hourly.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(t("Prochaines heures"), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    hourly.forEach { h ->
                        Column {
                            Text(h.time.substringAfter("T").take(5), style = MaterialTheme.typography.labelSmall)
                            Text(fmtTemp(h.temp), style = MaterialTheme.typography.bodyMedium)
                            h.precip?.let { Text("$it %", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            }
        } else if (controller.weatherCityLabel.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                t("Ajoutez une ville ci-dessous pour afficher sa météo."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(t("Ajouter une ville"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(t("Ville (ex. Paris)")) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    controller.searchWeather(query)
                }),
            )
            Spacer(Modifier.padding(horizontal = 3.dp))
            Button(onClick = { controller.searchWeather(query) }, enabled = query.isNotBlank() && !controller.weatherLoading) {
                Text(t("Chercher"))
            }
        }
        if (controller.weatherPlaces.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            controller.weatherPlaces.forEach { place ->
                Surface(
                    onClick = { controller.chooseWeatherPlace(place) },
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                ) { Text(place.label, modifier = Modifier.padding(10.dp)) }
            }
        }
        if (controller.weatherSaved.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(t("Mes villes"), style = MaterialTheme.typography.titleMedium)
            controller.weatherSaved.toList().forEach { place ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(place.name, modifier = Modifier.weight(1f), fontSize = 13.sp)
                    TextButton(
                        onClick = { controller.removeWeatherPlace(place) },
                        modifier = Modifier.semantics { contentDescription = t("Retirer {0}", place.name) },
                    ) { Text(t("Retirer")) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { controller.goHome() }, modifier = Modifier.fillMaxWidth()) {
            Text(t("Retour à l'accueil"))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            t("Votre choix reste sur l'appareil, dans weather.json (même format que sur le bureau)."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { controller.openInternal(controller.activeTabId, "pb://about?credits=1") }) { Text(t("Sources et crédits")) }
    }
}

private fun fmtTemp(v: Double?): String = if (v == null || v.isNaN()) "—" else "${v.roundToInt()} °C"

private fun prettyDate(iso: String): String = try {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("EEE dd/MM", I18n.locale))
} catch (_: Exception) {
    iso
}
