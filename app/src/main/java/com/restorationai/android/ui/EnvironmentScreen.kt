package com.restorationai.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.ui.theme.*
import com.restorationai.core.Psychrometrics
import java.util.Locale

/** Air numbers on site: the job's latest readings, a GPP calculator and a breaker load check. */
@Composable
internal fun EnvironmentScreen(viewModel: AppViewModel) {
    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val rooms by viewModel.roomsList.collectAsStateWithLifecycle()
    val readings by viewModel.readingsList.collectAsStateWithLifecycle()
    var roomId by rememberSaveable { mutableStateOf<Long?>(null) }
    val room = rooms.firstOrNull { it.id == roomId }
    var adding by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FieldCard("Air readings") {
            if (project == null) {
                Text("Open a job to log readings. The calculators below work without one.", color = SlateTextSecondary, fontSize = 12.sp)
            } else {
                RoomPicker(rooms, room, none = "All") { roomId = it?.id }
                val shown = (if (room == null) readings else readings.filter { it.roomId == room.id })
                    .sortedByDescending { it.dateRecorded }
                if (shown.isEmpty()) Text("No air readings yet.", color = SlateTextSecondary, fontSize = 12.sp)
                shown.take(RECENT).forEach { r ->
                    Column {
                        Text("${r.areaName} · ${r.type}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${num(r.temperatureF)}°F · ${num(r.relativeHumidity)}% RH · ${num(r.gpp)} GPP · dew point ${num(r.dewPointF)}°F",
                            color = CyanAccent,
                            fontSize = 12.sp
                        )
                        Text(formatDateTime(r.dateRecorded), color = SlateTextSecondary, fontSize = 10.sp)
                    }
                }
                if (shown.size > RECENT) {
                    Text("Showing the latest $RECENT of ${shown.size}. The rest are under each room in Jobs.", color = SlateTextSecondary, fontSize = 11.sp)
                }
                Button(
                    onClick = { adding = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)
                ) { Text("Log air reading") }
            }
        }
        GppCalculator()
        BreakerCheck()
    }

    if (adding) {
        RoomReadingDialog(
            onScanMeter = viewModel::scanMeter,
            onDismiss = { adding = false },
            onConfirm = { type, temp, rh ->
                viewModel.addReading(type, room?.name ?: "Job site", temp, rh, roomId = room?.id)
                adding = false
            }
        )
    }
}

private const val RECENT = 6

@Composable
private fun GppCalculator() {
    var temp by rememberSaveable { mutableStateOf("") }
    var rh by rememberSaveable { mutableStateOf("") }
    val t = temp.toDoubleOrNull()
    val h = rh.toDoubleOrNull()
    FieldCard("GPP and dew point") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkTextField(temp, { temp = it }, "Temp °F", Modifier.weight(1f), KeyboardType.Decimal)
            DarkTextField(rh, { rh = it }, "RH %", Modifier.weight(1f), KeyboardType.Decimal)
        }
        if (t != null && h != null && h in 0.0..100.0) {
            Text(
                "${num(Psychrometrics.calculateGPP(t, h))} GPP",
                color = CyanAccent,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Dew point ${num(Psychrometrics.calculateDewPointF(t, h))}°F · " +
                    "vapor pressure ${String.format(Locale.US, "%.3f", Psychrometrics.calculateVaporPressure(t, h))} inHg",
                color = SlateTextSecondary,
                fontSize = 12.sp
            )
        } else {
            Text("Enter a temperature and an RH from 0 to 100. Nothing here is saved to the job.", color = SlateTextSecondary, fontSize = 12.sp)
        }
    }
}

/** Total draw on one breaker against the 80% limit for equipment that runs continuously. */
@Composable
private fun BreakerCheck() {
    var movers by rememberSaveable { mutableStateOf("") }
    var moverAmps by rememberSaveable { mutableStateOf("2.5") }
    var dehus by rememberSaveable { mutableStateOf("") }
    var dehuAmps by rememberSaveable { mutableStateOf("6.5") }
    var breaker by rememberSaveable { mutableStateOf("15") }
    val total = breakerLoad(movers.toIntOrNull() ?: 0, moverAmps.toDoubleOrNull() ?: 0.0, dehus.toIntOrNull() ?: 0, dehuAmps.toDoubleOrNull() ?: 0.0)
    val limit = (breaker.toDoubleOrNull() ?: 0.0) * 0.8
    val over = total > limit
    FieldCard("Breaker load check") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkTextField(movers, { movers = it }, "Air movers", Modifier.weight(1f), KeyboardType.Number)
            DarkTextField(moverAmps, { moverAmps = it }, "Amps each", Modifier.weight(1f), KeyboardType.Decimal)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkTextField(dehus, { dehus = it }, "Dehus", Modifier.weight(1f), KeyboardType.Number)
            DarkTextField(dehuAmps, { dehuAmps = it }, "Amps each", Modifier.weight(1f), KeyboardType.Decimal)
        }
        DarkTextField(breaker, { breaker = it }, "Breaker size (amps)", Modifier.fillMaxWidth(), KeyboardType.Number)
        Text(
            "${num(total)} A of ${num(limit)} A usable",
            color = if (over) RedAlert else CyberTeal,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            if (over) "Over the 80% limit. Move some equipment to another breaker."
            else "Amps are typical values. Use the number on each machine's label.",
            color = if (over) RedAlert else SlateTextSecondary,
            fontSize = 12.sp
        )
    }
}

internal fun breakerLoad(movers: Int, moverAmps: Double, dehus: Int, dehuAmps: Double): Double =
    movers.coerceAtLeast(0) * moverAmps.coerceAtLeast(0.0) + dehus.coerceAtLeast(0) * dehuAmps.coerceAtLeast(0.0)

private fun num(v: Double): String = String.format(Locale.US, "%.1f", v)

@Composable
internal fun FieldCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        border = BorderStroke(1.dp, SlatePanelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
