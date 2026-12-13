package org.rtklora.app

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.json.JSONObject

// ---------------- theme ----------------

private val Good = Color(0xFF2E9D5B)
private val Warn = Color(0xFFE0A100)
private val Bad = Color(0xFFD64545)

// Fixed brand palette (deep blue + teal) so the app looks the same on every phone.
private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CC2FF),
    onPrimary = Color(0xFF00305F),
    primaryContainer = Color(0xFF1B4A85),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFF7DD8C8),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF14504A),
    onSecondaryContainer = Color(0xFFA6F2E4),
    tertiary = Color(0xFFFFB870),
    tertiaryContainer = Color(0xFF6A3C00),
    onTertiaryContainer = Color(0xFFFFDCBE),
    background = Color(0xFF0F141B),
    onBackground = Color(0xFFE1E6EF),
    surface = Color(0xFF0F141B),
    onSurface = Color(0xFFE1E6EF),
    surfaceVariant = Color(0xFF263040),
    onSurfaceVariant = Color(0xFFB9C3D3),
    surfaceContainerLow = Color(0xFF161D27),
    surfaceContainer = Color(0xFF1A222D),
    surfaceContainerHigh = Color(0xFF212A36),
    outline = Color(0xFF8590A0),
    outlineVariant = Color(0xFF3A4555),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1E5AA8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFF00897B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC6F1E8),
    onSecondaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFF9A5A00),
    tertiaryContainer = Color(0xFFFFDCBE),
    onTertiaryContainer = Color(0xFF2E1500),
    background = Color(0xFFF7F9FD),
    surface = Color(0xFFF7F9FD),
    surfaceVariant = Color(0xFFE0E6F0),
    onSurfaceVariant = Color(0xFF424B59),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0F3F9),
    surfaceContainerHigh = Color(0xFFE9EEF6),
    outline = Color(0xFF727C8B),
    outlineVariant = Color(0xFFC2CAD6),
)

@Composable
fun RtkTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) {
        DarkColors
    } else {
        LightColors
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

// ---------------- root ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RtkApp(st: AppState, act: Actions) {
    RtkTheme {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(stringResource(R.string.app_name), fontWeight = FontWeight.SemiBold)
                    },
                    actions = {
                        LanguageButton(st.lang, act)
                        if (st.connected) {
                            IconButton(onClick = act::disconnect) {
                                Icon(Icons.Filled.Close, stringResource(R.string.disconnect))
                            }
                        }
                    },
                )
            },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                if (st.connected) {
                    DeviceScreen(st, act)
                } else {
                    ScanScreen(st, act)
                }
            }
        }
    }
}

@Composable
private fun LanguageButton(lang: String, act: Actions) {
    // Two languages: the button shows the other one and switches to it.
    val other = if (lang == "bg") {
        "en"
    } else {
        "bg"
    }
    TextButton(onClick = { act.setLanguage(other) }) {
        Text(other.uppercase(), fontWeight = FontWeight.SemiBold)
    }
}

// ---------------- scan screen ----------------

@Composable
private fun ScanScreen(st: AppState, act: Actions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScanHero(st, act)
        }

        items(st.found, key = { it.dev.address }) { f ->
            FoundCard(f, act)
        }

        if (st.scannedOnce && !st.scanning && st.found.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.scan_none_found),
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            InfoNote(stringResource(R.string.scan_pin_note))
        }
    }
}

@Composable
private fun ScanHero(st: AppState, act: Actions) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                modifier = Modifier.size(52.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.scan_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.scan_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = act::scan,
            enabled = !st.scanning,
            modifier = Modifier.height(52.dp).widthIn(min = 220.dp),
        ) {
            if (st.scanning) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.scan_searching))
            } else {
                Icon(Icons.Filled.Search, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.scan_button))
            }
        }
    }
}

@Composable
private fun FoundCard(f: Found, act: Actions) {
    val role = roleFromName(f.name)
    ElevatedCard(Modifier.fillMaxWidth().clickable { act.connect(f) }) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoleIcon(role)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(roleName(role).ifEmpty { f.name }, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = f.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SignalBars(f.rssi.toDouble(), -90.0, -50.0)
        }
    }
}

/** Role id ("base" / "rover") from the advertised name, "" if unknown. */
private fun roleFromName(name: String): String {
    return when {
        "-base-" in name -> "base"
        "-rover-" in name -> "rover"
        else -> ""
    }
}

@Composable
private fun roleName(role: String?): String {
    return when (role) {
        "base" -> stringResource(R.string.role_base)
        "rover" -> stringResource(R.string.role_rover)
        else -> ""
    }
}

@Composable
private fun RoleIcon(role: String) {
    val (icon, bg) = when (role) {
        "base" -> Icons.Filled.Home to MaterialTheme.colorScheme.tertiaryContainer
        "rover" -> Icons.Filled.Place to MaterialTheme.colorScheme.secondaryContainer
        else -> Icons.Filled.Info to MaterialTheme.colorScheme.surfaceVariant
    }
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null)
    }
}

// ---------------- device screen ----------------

@Composable
private fun DeviceScreen(st: AppState, act: Actions) {
    val js = st.status
    val role = js?.optString("role")
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HeaderCard(st, role)
        }

        if (js == null) {
            item {
                WaitingForStatus(connText(LocalContext.current, st.conn, st.mtu))
            }
        }

        if (js != null && role == "base") {
            item {
                BaseTiles(js)
            }
            item {
                PositionCard(js, act)
            }
        }

        if (js != null && role == "rover") {
            item {
                RoverTiles(js)
            }
            item {
                StreamCard(st, act)
            }
            item {
                RejectCard(js)
            }
        }

        if (js != null) {
            item {
                RoleCard(role ?: "", act)
            }
            item {
                LinkCard(st, js, act)
            }
        }

        item {
            LogCard(st, act)
        }

        item {
            OutlinedButton(onClick = { act.send("bleclear") }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.clear_bonds), maxLines = 1)
            }
        }
    }
}

@Composable
private fun WaitingForStatus(conn: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text(conn, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HeaderCard(st: AppState, role: String?) {
    val label = roleName(role)
    val ready = st.conn.ready
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoleIcon(role ?: "")
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = label.ifEmpty { stringResource(R.string.board) },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = st.deviceName ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            if (ready) {
                StatusPill(stringResource(R.string.connected), Good)
            } else {
                StatusPill(connText(LocalContext.current, st.conn, st.mtu), Warn)
            }
        }
    }
}

// ---------------- base ----------------

@Composable
private fun fixText(fix: Int): String {
    return when {
        fix >= 3 -> "3D fix"
        fix == 2 -> "2D fix"
        else -> stringResource(R.string.fix_none)
    }
}

private fun fixColor(fix: Int): Color {
    return when {
        fix >= 3 -> Good
        fix == 2 -> Warn
        else -> Bad
    }
}

private fun accuracyColor(pacc: Double): Color {
    return when {
        pacc < 3 -> Good
        pacc < 10 -> Warn
        else -> Bad
    }
}

private fun airtimeColor(air: Double): Color {
    return when {
        air < 8 -> Good
        air < 9.9 -> Warn
        else -> Bad
    }
}

@Composable
private fun BaseTiles(j: JSONObject) {
    val fix = j.optInt("fix")
    val pacc = j.optDouble("pacc")
    val air = j.optDouble("air")
    val skipped = j.optLong("skip")
    val skippedColor = if (skipped == 0L) {
        Good
    } else {
        Warn
    }

    TileGrid(
        listOf(
            TileData(
                label = stringResource(R.string.tile_gps),
                value = fixText(fix),
                sub = pluralStringResource(R.plurals.tile_sats, j.optInt("sv"), j.optInt("sv")),
                color = fixColor(fix),
                icon = Icons.Filled.LocationOn,
            ),
            TileData(
                label = stringResource(R.string.tile_accuracy),
                value = "%.1f m".format(pacc),
                sub = stringResource(R.string.tile_single),
                color = accuracyColor(pacc),
                icon = Icons.Filled.Star,
            ),
            TileData(
                label = stringResource(R.string.tile_sent),
                value = "${j.optLong("tx")}",
                sub = stringResource(R.string.tile_skipped, skipped),
                color = skippedColor,
                icon = Icons.AutoMirrored.Filled.Send,
            ),
            TileData(
                label = stringResource(R.string.tile_airtime),
                value = "%.1f %%".format(air),
                sub = stringResource(R.string.tile_airtime_limit),
                color = airtimeColor(air),
                icon = Icons.Filled.Refresh,
                progress = (air / 10.0).toFloat(),
            ),
        ),
    )
}

@Composable
private fun PositionCard(j: JSONObject, act: Actions) {
    var manualOpen by remember { mutableStateOf(false) }
    Section(stringResource(R.string.base_position), Icons.Filled.Home) {
        val survey = j.optLong("survey", -1)
        when {
            survey >= 0 -> {
                SurveyProgress(survey, j.optLong("surveyN"))
            }

            j.optBoolean("pos") -> {
                Kv(stringResource(R.string.lat), "%.8f°".format(j.optDouble("lat")))
                Kv(stringResource(R.string.lon), "%.8f°".format(j.optDouble("lon")))
                Kv(stringResource(R.string.ell_height), "%.2f m".format(j.optDouble("h")))
                Spacer(Modifier.height(4.dp))
                StatusPill(stringResource(R.string.pos_broadcast), Good)
            }

            else -> {
                StatusPill(stringResource(R.string.pos_none), Bad)
            }
        }

        Spacer(Modifier.height(12.dp))
        SurveyControls(act)

        TextButton(onClick = { manualOpen = !manualOpen }) {
            if (manualOpen) {
                Text(stringResource(R.string.manual_hide))
            } else {
                Text(stringResource(R.string.manual_show))
            }
        }
        AnimatedVisibility(manualOpen) {
            ManualPosition(act)
        }
    }
}

@Composable
private fun SurveyProgress(secondsLeft: Long, fixes: Long) {
    Text(stringResource(R.string.survey_left, secondsLeft), style = MaterialTheme.typography.titleMedium)
    Text(
        text = pluralStringResource(R.plurals.survey_fixes, fixes.toInt(), fixes),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    LinearProgressIndicator(
        progress = { (1f - secondsLeft / 300f).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
    )
}

@Composable
private fun SurveyControls(act: Actions) {
    var secs by remember { mutableStateOf("300") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = secs,
            onValueChange = { secs = it.filter(Char::isDigit).take(5) },
            modifier = Modifier.width(120.dp),
            label = { Text(stringResource(R.string.seconds)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.width(12.dp))
        FilledTonalButton(
            onClick = { act.send("survey " + (secs.toIntOrNull() ?: 300)) },
            modifier = Modifier.weight(1f),
        ) {
            Text(stringResource(R.string.survey_again), maxLines = 1)
        }
    }
}

@Composable
private fun ManualPosition(act: Actions) {
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }
    var h by remember { mutableStateOf("") }
    val numeric = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    Column {
        Row {
            OutlinedTextField(
                value = lat,
                onValueChange = { lat = it },
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.lat_field)) },
                singleLine = true,
                keyboardOptions = numeric,
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = lon,
                onValueChange = { lon = it },
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.lon_field)) },
                singleLine = true,
                keyboardOptions = numeric,
            )
        }
        OutlinedTextField(
            value = h,
            onValueChange = { h = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.height_field)) },
            singleLine = true,
            keyboardOptions = numeric,
        )
        Spacer(Modifier.height(8.dp))
        Row {
            Button(onClick = { sendPosition(act, lat, lon, h) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.set))
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { act.send("clear") }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.forget))
            }
        }
    }
}

private fun parseNumber(s: String): Double? {
    return s.replace(',', '.').toDoubleOrNull()
}

private fun sendPosition(act: Actions, lat: String, lon: String, h: String) {
    val a = parseNumber(lat)
    val b = parseNumber(lon)
    val c = parseNumber(h)
    if (a == null || b == null || c == null) {
        act.toast(R.string.invalid_coords)
        return
    }
    if (a !in -90.0..90.0 || b !in -180.0..180.0) {
        act.toast(R.string.invalid_coords)
        return
    }
    act.send("setllh $a $b $c")
}

// ---------------- rover ----------------

private fun ageColor(age: Double): Color {
    return when {
        age < 0 -> Bad
        age < 2.5 -> Good
        age < 10 -> Warn
        else -> Bad
    }
}

private fun lossColor(lossPct: Double): Color {
    return when {
        lossPct < 2 -> Good
        lossPct < 10 -> Warn
        else -> Bad
    }
}

private fun satColor(sat: Int): Color {
    return when {
        sat >= 6 -> Good
        sat >= 4 -> Warn
        else -> Bad
    }
}

@Composable
private fun RoverTiles(j: JSONObject) {
    val age = j.optDouble("age", -1.0)
    val haveBase = age >= 0
    val rx = j.optLong("rx")
    val lost = j.optLong("lost")
    val lossPct = if (rx + lost > 0) {
        100.0 * lost / (rx + lost)
    } else {
        0.0
    }
    val rssi = j.optDouble("rssi")
    val sat = j.optInt("gpsSat")

    val correctionTile = if (haveBase) {
        TileData(
            stringResource(R.string.tile_corrections),
            "%.1f s".format(age),
            stringResource(R.string.tile_age),
            ageColor(age),
            Icons.Filled.Refresh,
        )
    } else {
        TileData(
            stringResource(R.string.tile_corrections),
            "—",
            stringResource(R.string.tile_no_base),
            Bad,
            Icons.Filled.Refresh,
        )
    }

    val signalTile = if (haveBase) {
        val color = if (rssi > -110) {
            Good
        } else {
            Warn
        }
        TileData(
            label = stringResource(R.string.tile_lora),
            value = "%.0f dBm".format(rssi),
            sub = "SNR %.1f dB".format(j.optDouble("snr")),
            color = color,
            icon = Icons.Filled.Share,
            bars = rssi,
        )
    } else {
        TileData(stringResource(R.string.tile_lora), "—", "", Bad, Icons.Filled.Share)
    }

    val satSub = if (sat >= 6) {
        stringResource(R.string.sat_enough)
    } else {
        stringResource(R.string.sat_need)
    }

    TileGrid(
        listOf(
            correctionTile,
            signalTile,
            TileData(
                label = stringResource(R.string.tile_received),
                value = "$rx",
                sub = stringResource(R.string.tile_lost, lost, "%.1f".format(lossPct)),
                color = lossColor(lossPct),
                icon = Icons.Filled.CheckCircle,
            ),
            TileData(
                label = stringResource(R.string.tile_gps),
                value = pluralStringResource(R.plurals.tile_sats_short, sat, sat),
                sub = satSub,
                color = satColor(sat),
                icon = Icons.Filled.LocationOn,
            ),
        ),
    )
}

@Composable
private fun StreamCard(st: AppState, act: Actions) {
    Section(stringResource(R.string.stream_title), Icons.Filled.Share) {
        StreamRow("Rover (UBX)", "127.0.0.1:${RtkService.UBX_PORT}", st.ubxClients, st.ubxFrames)
        Spacer(Modifier.height(8.dp))
        StreamRow(
            stringResource(R.string.stream_base),
            "127.0.0.1:${RtkService.RTCM_PORT}",
            st.rtcmClients,
            st.rtcmFrames,
        )
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        val logHint = if (st.logging) {
            st.logDir ?: ""
        } else {
            stringResource(R.string.stream_log_hint)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.stream_log), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = logHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(checked = st.logging, onCheckedChange = act::setLogging)
        }

        Spacer(Modifier.height(8.dp))
        InfoNote(stringResource(R.string.stream_note, RtkService.UBX_PORT, RtkService.RTCM_PORT))
    }
}

@Composable
private fun StreamRow(name: String, addr: String, clients: Int, frames: Long) {
    val dotColor = if (clients > 0) {
        Good
    } else {
        MaterialTheme.colorScheme.outline
    }
    val clientsText = pluralStringResource(R.plurals.clients, clients, clients)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(
                text = addr,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(clientsText, style = MaterialTheme.typography.bodySmall)
            Text(
                text = pluralStringResource(R.plurals.frames, frames.toInt(), frames),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RejectCard(j: JSONObject) {
    val badKey = j.optLong("badKey") + j.optLong("noKey")
    val replay = j.optLong("replay")
    val otherNet = j.optLong("otherNet")
    val crc = j.optLong("crc")
    if (badKey + replay + otherNet + crc == 0L) {
        return
    }
    Section(stringResource(R.string.rejected), Icons.Filled.Warning) {
        Kv(stringResource(R.string.rej_key), "$badKey")
        Kv(stringResource(R.string.rej_replay), "$replay")
        Kv(stringResource(R.string.rej_net), "$otherNet")
        Kv(stringResource(R.string.rej_crc), "$crc")
    }
}

// ---------------- role, network and key (both roles) ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoleCard(role: String, act: Actions) {
    var askFor by remember { mutableStateOf<String?>(null) }
    val options = listOf("base" to stringResource(R.string.role_base), "rover" to stringResource(R.string.role_rover))

    Section(stringResource(R.string.role_title), Icons.Filled.Settings) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (id, name) ->
                SegmentedButton(
                    selected = role == id,
                    onClick = {
                        if (role != id) {
                            askFor = id
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) {
                    Text(name)
                }
            }
        }
        Text(
            text = stringResource(R.string.role_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }

    val target = askFor
    if (target != null) {
        RoleConfirmDialog(
            target = target,
            onConfirm = {
                act.send("role $target")
                askFor = null
            },
            onDismiss = { askFor = null },
        )
    }
}

@Composable
private fun RoleConfirmDialog(target: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val message = if (target == "base") {
        stringResource(R.string.role_dialog_base)
    } else {
        stringResource(R.string.role_dialog_rover)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.role_dialog_title)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.change))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun KeyMatchPill(boardFp: String, appFp: String?) {
    when {
        boardFp == "no key" -> {
            StatusPill(stringResource(R.string.key_board_none), Bad)
        }

        appFp == null -> {
            StatusPill(stringResource(R.string.key_not_compared), Warn)
        }

        appFp == boardFp -> {
            StatusPill(stringResource(R.string.key_match), Good)
        }

        else -> {
            StatusPill(stringResource(R.string.key_mismatch, appFp), Bad)
        }
    }
}

@Composable
private fun LinkCard(st: AppState, j: JSONObject, act: Actions) {
    val boardFp = j.optString("key")
    val boardFpShown = if (boardFp == "no key") {
        "—"
    } else {
        boardFp
    }

    Section(stringResource(R.string.net_and_key), Icons.Filled.Lock) {
        Kv(stringResource(R.string.network), "${j.optInt("net")}")
        Kv(stringResource(R.string.key), boardFpShown)
        Spacer(Modifier.height(6.dp))
        KeyMatchPill(boardFp, st.savedKeyFp)
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        NetworkEditor(act)
        Spacer(Modifier.height(8.dp))
        KeyEditor(st, act)
    }
}

@Composable
private fun NetworkEditor(act: Actions) {
    var net by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = net,
            onValueChange = { net = it.filter(Char::isDigit).take(3) },
            modifier = Modifier.width(120.dp),
            label = { Text(stringResource(R.string.network_field)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.width(12.dp))
        FilledTonalButton(
            onClick = {
                val n = net.toIntOrNull()
                if (n == null || n > 255) {
                    act.toast(R.string.net_range)
                } else {
                    act.send("net $n")
                }
            },
            modifier = Modifier.weight(1f),
        ) {
            Text(stringResource(R.string.change), maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyEditor(st: AppState, act: Actions) {
    var key by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val transformation = if (show) {
        VisualTransformation.None
    } else {
        PasswordVisualTransformation()
    }

    OutlinedTextField(
        value = key,
        onValueChange = { key = it.trim() },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.new_key)) },
        singleLine = true,
        visualTransformation = transformation,
        trailingIcon = {
            TextButton(onClick = { show = !show }) {
                if (show) {
                    Text(stringResource(R.string.hide))
                } else {
                    Text(stringResource(R.string.show))
                }
            }
        },
    )

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(
            onClick = {
                key = KeyUtil.random()
                show = true
            },
            label = { Text(stringResource(R.string.generate)) },
            leadingIcon = { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)) },
        )
        AssistChip(
            onClick = {
                val saved = st.savedKey
                if (saved != null) {
                    key = saved
                } else {
                    act.toast(R.string.no_saved_key)
                }
            },
            label = { Text(stringResource(R.string.saved_key)) },
        )
        AssistChip(
            onClick = {
                if (key.isNotEmpty()) {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("key", key)))
                    }
                    act.toast(R.string.copied)
                }
            },
            label = { Text(stringResource(R.string.copy)) },
        )
    }

    Button(
        onClick = {
            if (key.length < 8 || key.contains(' ')) {
                act.toast(R.string.key_rules)
            } else {
                act.setKey(key)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.set_key), maxLines = 1)
    }
    Text(
        text = stringResource(R.string.key_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ---------------- journal ----------------

@Composable
private fun LogCard(st: AppState, act: Actions) {
    var open by remember { mutableStateOf(false) }
    Section(
        title = stringResource(R.string.log),
        icon = Icons.AutoMirrored.Filled.List,
        trailing = {
            IconButton(onClick = act::shareLog, enabled = st.log.isNotEmpty()) {
                Icon(Icons.Filled.Share, stringResource(R.string.share_log))
            }
            TextButton(onClick = { open = !open }) {
                if (open) {
                    Text(stringResource(R.string.hide))
                } else {
                    Text(stringResource(R.string.show))
                }
            }
        },
    ) {
        if (open) {
            LogFull(st)
        } else {
            LogPreview(st)
        }
    }
}

@Composable
private fun Modifier.logBox(): Modifier {
    return this
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
}

@Composable
private fun LogPreview(st: AppState) {
    Column(Modifier.logBox().padding(10.dp).animateContentSize()) {
        val lines = st.log.takeLast(3)
        if (lines.isEmpty()) {
            LogLine("—")
        }
        lines.forEach { LogLine(it) }
    }
}

@Composable
private fun LogFull(st: AppState) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (st.log.size - 1).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    var follow by remember { mutableStateOf(true) }

    // Follow the newest line only while the view is at the bottom. Re-evaluated each time a
    // scroll ends; the first (idle) emission is skipped so opening the box doesn't count as
    // "scrolled away".
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }
            .drop(1)
            .filter { scrolling -> !scrolling }
            .collect { follow = !list.canScrollForward }
    }
    LaunchedEffect(st.logSeq) {
        if (follow && st.log.isNotEmpty()) {
            list.scrollToItem(st.log.size - 1)
        }
    }

    Box(Modifier.logBox().height(340.dp)) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(st.log.size) { i ->
                LogLine(st.log[i])
            }
        }
        if (!follow) {
            SmallFloatingActionButton(
                onClick = {
                    follow = true
                    scope.launch {
                        if (st.log.isNotEmpty()) {
                            list.animateScrollToItem(st.log.size - 1)
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.log_newest),
                    modifier = Modifier.padding(horizontal = 10.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
    Text(
        text = pluralStringResource(R.plurals.log_lines, st.log.size, st.log.size),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun LogLine(t: String) {
    Text(
        text = t,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ---------------- building blocks ----------------

data class TileData(
    val label: String,
    val value: String,
    val sub: String,
    val color: Color,
    val icon: ImageVector,
    val progress: Float? = null,
    val bars: Double? = null,
)

@Composable
private fun TileGrid(tiles: List<TileData>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { tile ->
                    Tile(tile, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Tile(t: TileData, modifier: Modifier = Modifier) {
    ElevatedCard(modifier) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(t.icon, null, Modifier.size(18.dp), tint = t.color)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = t.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(8.dp).clip(CircleShape).background(t.color))
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = t.value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                if (t.bars != null) {
                    Spacer(Modifier.width(8.dp))
                    SignalBars(t.bars, -125.0, -60.0)
                }
            }
            Text(
                text = t.sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (t.progress != null) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { t.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                    color = t.color,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SignalBars(v: Double, min: Double, max: Double) {
    val filled = (((v - min) / (max - min)) * 4).toInt().coerceIn(0, 4)
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.padding(bottom = 4.dp),
    ) {
        for (i in 0 until 4) {
            val color = if (i < filled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
            Box(
                Modifier
                    .width(4.dp)
                    .height((6 + i * 4).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}

@Composable
private fun Section(
    title: String,
    icon: ImageVector,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (trailing != null) {
                    trailing()
                }
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 260.dp),
        )
    }
}

@Composable
private fun Kv(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(v, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoNote(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
            .padding(12.dp),
    ) {
        Icon(Icons.Filled.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
