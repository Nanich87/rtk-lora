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
                        Text("RTK LoRa", fontWeight = FontWeight.SemiBold)
                    },
                    actions = {
                        if (st.connected) {
                            IconButton(onClick = act::disconnect) {
                                Icon(Icons.Filled.Close, "Прекъсни")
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
                    text = "Не виждам платки. Включени ли са и в обхват?",
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            InfoNote("При първо свързване телефонът ще поиска PIN — той се изписва на дисплея на платката.")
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
        Text("Свържи се с платка", style = MaterialTheme.typography.headlineSmall)
        Text("База или rover по Bluetooth", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = act::scan,
            enabled = !st.scanning,
            modifier = Modifier.height(52.dp).widthIn(min = 220.dp),
        ) {
            if (st.scanning) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text("Търся…")
            } else {
                Icon(Icons.Filled.Search, null)
                Spacer(Modifier.width(8.dp))
                Text("Търси платки")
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
                Text(role.ifEmpty { f.name }, style = MaterialTheme.typography.titleMedium)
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

private fun roleFromName(name: String): String {
    return when {
        "-base-" in name -> "База"
        "-rover-" in name -> "Rover"
        else -> ""
    }
}

private fun roleLabel(role: String?): String {
    return when (role) {
        "base" -> "База"
        "rover" -> "Rover"
        else -> ""
    }
}

@Composable
private fun RoleIcon(role: String) {
    val (icon, bg) = when (role) {
        "База" -> Icons.Filled.Home to MaterialTheme.colorScheme.tertiaryContainer
        "Rover" -> Icons.Filled.Place to MaterialTheme.colorScheme.secondaryContainer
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
                WaitingForStatus(st.conn)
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
                Text("Изтрий сдвояванията на платката", maxLines = 1)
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
    val label = roleLabel(role)
    val ready = st.conn == "готово" || st.conn.startsWith("свързано (MTU")
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoleIcon(label)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = label.ifEmpty { "Платка" },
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
                StatusPill("свързано", Good)
            } else {
                StatusPill(st.conn, Warn)
            }
        }
    }
}

// ---------------- base ----------------

private fun fixText(fix: Int): String {
    return when {
        fix >= 3 -> "3D fix"
        fix == 2 -> "2D fix"
        else -> "няма fix"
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
                label = "GPS",
                value = fixText(fix),
                sub = "${j.optInt("sv")} спътника",
                color = fixColor(fix),
                icon = Icons.Filled.LocationOn,
            ),
            TileData(
                label = "Точност",
                value = "%.1f m".format(pacc),
                sub = "единична позиция",
                color = accuracyColor(pacc),
                icon = Icons.Filled.Star,
            ),
            TileData(
                label = "Предадени",
                value = "${j.optLong("tx")}",
                sub = "пропуснати $skipped",
                color = skippedColor,
                icon = Icons.AutoMirrored.Filled.Send,
            ),
            TileData(
                label = "Ефир",
                value = "%.1f %%".format(air),
                sub = "лимит 10 %",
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
    Section("Позиция на базата", Icons.Filled.Home) {
        val survey = j.optLong("survey", -1)
        when {
            survey >= 0 -> {
                SurveyProgress(survey, j.optLong("surveyN"))
            }

            j.optBoolean("pos") -> {
                Kv("Ширина", "%.8f°".format(j.optDouble("lat")))
                Kv("Дължина", "%.8f°".format(j.optDouble("lon")))
                Kv("Елипс. височина", "%.2f m".format(j.optDouble("h")))
                Spacer(Modifier.height(4.dp))
                StatusPill("1006 се излъчва", Good)
            }

            else -> {
                StatusPill("няма позиция — 1006 не се излъчва", Bad)
            }
        }

        Spacer(Modifier.height(12.dp))
        SurveyControls(act)

        TextButton(onClick = { manualOpen = !manualOpen }) {
            if (manualOpen) {
                Text("Скрий ръчните координати")
            } else {
                Text("Въведи точни координати…")
            }
        }
        AnimatedVisibility(manualOpen) {
            ManualPosition(act)
        }
    }
}

@Composable
private fun SurveyProgress(secondsLeft: Long, fixes: Long) {
    Text("Осредняване: остават $secondsLeft s", style = MaterialTheme.typography.titleMedium)
    Text("$fixes позиции до момента", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            label = { Text("секунди") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.width(12.dp))
        FilledTonalButton(
            onClick = { act.send("survey " + (secs.toIntOrNull() ?: 300)) },
            modifier = Modifier.weight(1f),
        ) {
            Text("Осредни наново", maxLines = 1)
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
                label = { Text("ширина °") },
                singleLine = true,
                keyboardOptions = numeric,
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = lon,
                onValueChange = { lon = it },
                modifier = Modifier.weight(1f),
                label = { Text("дължина °") },
                singleLine = true,
                keyboardOptions = numeric,
            )
        }
        OutlinedTextField(
            value = h,
            onValueChange = { h = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("елипсоидна височина, m") },
            singleLine = true,
            keyboardOptions = numeric,
        )
        Spacer(Modifier.height(8.dp))
        Row {
            Button(onClick = { sendPosition(act, lat, lon, h) }, modifier = Modifier.weight(1f)) {
                Text("Задай")
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { act.send("clear") }, modifier = Modifier.weight(1f)) {
                Text("Забрави")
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
        act.toast("Невалидни координати")
        return
    }
    if (a !in -90.0..90.0 || b !in -180.0..180.0) {
        act.toast("Невалидни координати")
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
        TileData("Корекции", "%.1f s".format(age), "възраст", ageColor(age), Icons.Filled.Refresh)
    } else {
        TileData("Корекции", "—", "няма от базата", Bad, Icons.Filled.Refresh)
    }

    val signalTile = if (haveBase) {
        val color = if (rssi > -110) {
            Good
        } else {
            Warn
        }
        TileData(
            label = "LoRa сигнал",
            value = "%.0f dBm".format(rssi),
            sub = "SNR %.1f dB".format(j.optDouble("snr")),
            color = color,
            icon = Icons.Filled.Share,
            bars = rssi,
        )
    } else {
        TileData("LoRa сигнал", "—", "", Bad, Icons.Filled.Share)
    }

    val satSub = if (sat >= 6) {
        "достатъчно за RTK"
    } else {
        "нужни ≥ 6"
    }

    TileGrid(
        listOf(
            correctionTile,
            signalTile,
            TileData(
                label = "Приети",
                value = "$rx",
                sub = "загубени $lost (%.1f %%)".format(lossPct),
                color = lossColor(lossPct),
                icon = Icons.Filled.CheckCircle,
            ),
            TileData(
                label = "GPS",
                value = "$sat сп.",
                sub = satSub,
                color = satColor(sat),
                icon = Icons.Filled.LocationOn,
            ),
        ),
    )
}

@Composable
private fun StreamCard(st: AppState, act: Actions) {
    Section("Поток към RTKLIB", Icons.Filled.Share) {
        StreamRow("Rover (UBX)", "127.0.0.1:${RtkService.UBX_PORT}", st.ubxClients, st.ubxFrames)
        Spacer(Modifier.height(8.dp))
        StreamRow("База (RTCM3)", "127.0.0.1:${RtkService.RTCM_PORT}", st.rtcmClients, st.rtcmFrames)
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        val logHint = if (st.logging) {
            st.logDir ?: ""
        } else {
            "UBX + RTCM3 за последваща обработка"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Запис във файл", style = MaterialTheme.typography.titleSmall)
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
        InfoNote(
            "RTKGPS+ / RTKLIB: Rover = TCP клиент 127.0.0.1:${RtkService.UBX_PORT}, u-blox, опция -TADJ=1. " +
                "Base = TCP клиент 127.0.0.1:${RtkService.RTCM_PORT}, RTCM3, позиция от RTCM. Kinematic, L1, GPS.",
        )
    }
}

@Composable
private fun StreamRow(name: String, addr: String, clients: Int, frames: Long) {
    val dotColor = if (clients > 0) {
        Good
    } else {
        MaterialTheme.colorScheme.outline
    }
    val clientsText = if (clients == 1) {
        "1 клиент"
    } else {
        "$clients клиента"
    }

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
                text = "$frames кадъра",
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
    Section("Отхвърлени пакети", Icons.Filled.Warning) {
        Kv("Грешен / липсващ ключ", "$badKey")
        Kv("Стари (повторени)", "$replay")
        Kv("Чужда мрежа", "$otherNet")
        Kv("Радио CRC грешки", "$crc")
    }
}

// ---------------- role, network and key (both roles) ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoleCard(role: String, act: Actions) {
    var askFor by remember { mutableStateOf<String?>(null) }
    val options = listOf("base" to "База", "rover" to "Rover")

    Section("Роля на платката", Icons.Filled.Settings) {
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
            text = "Смяната рестартира платката; приложението се свързва отново само.",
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
    var message = "Платката ще стане ${roleLabel(target).lowercase()} и ще се рестартира."
    if (target == "base") {
        message += " Ако няма записана позиция, ще започне 5-минутно осредняване."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Смяна на ролята") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Смени")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отказ")
            }
        },
    )
}

@Composable
private fun KeyMatchPill(boardFp: String, appFp: String?) {
    when {
        boardFp == "no key" -> {
            StatusPill("платката няма ключ", Bad)
        }

        appFp == null -> {
            StatusPill("не е сравнен — няма ключ в прил.", Warn)
        }

        appFp == boardFp -> {
            StatusPill("съвпада с ключа в приложението", Good)
        }

        else -> {
            StatusPill("различен от ключа в приложението ($appFp)", Bad)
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

    Section("Мрежа и ключ", Icons.Filled.Lock) {
        Kv("Мрежа", "${j.optInt("net")}")
        Kv("Ключ", boardFpShown)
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
            label = { Text("мрежа") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.width(12.dp))
        FilledTonalButton(
            onClick = {
                val n = net.toIntOrNull()
                if (n == null || n > 255) {
                    act.toast("0 до 255")
                } else {
                    act.send("net $n")
                }
            },
            modifier = Modifier.weight(1f),
        ) {
            Text("Смени", maxLines = 1)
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
        label = { Text("нов ключ") },
        singleLine = true,
        visualTransformation = transformation,
        trailingIcon = {
            TextButton(onClick = { show = !show }) {
                if (show) {
                    Text("скрий")
                } else {
                    Text("покажи")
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
            label = { Text("Генерирай") },
            leadingIcon = { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)) },
        )
        AssistChip(
            onClick = {
                val saved = st.savedKey
                if (saved != null) {
                    key = saved
                } else {
                    act.toast("Няма запазен ключ")
                }
            },
            label = { Text("Запазения") },
        )
        AssistChip(
            onClick = {
                if (key.isNotEmpty()) {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("key", key)))
                    }
                    act.toast("Копиран")
                }
            },
            label = { Text("Копирай") },
        )
    }

    Button(
        onClick = {
            if (key.length < 8 || key.contains(' ')) {
                act.toast("Поне 8 знака, без интервали")
            } else {
                act.setKey(key)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Задай ключа на платката", maxLines = 1)
    }
    Text(
        text = "Задай един и същ ключ и мрежа на базата и на rover-а.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ---------------- journal ----------------

@Composable
private fun LogCard(st: AppState, act: Actions) {
    var open by remember { mutableStateOf(false) }
    Section(
        title = "Журнал",
        icon = Icons.AutoMirrored.Filled.List,
        trailing = {
            IconButton(onClick = act::shareLog, enabled = st.log.isNotEmpty()) {
                Icon(Icons.Filled.Share, "Сподели журнала")
            }
            TextButton(onClick = { open = !open }) {
                if (open) {
                    Text("скрий")
                } else {
                    Text("покажи")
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
                    text = "↓ най-новите",
                    modifier = Modifier.padding(horizontal = 10.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
    Text(
        text = "${st.log.size} реда (пазят се последните 200)",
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
