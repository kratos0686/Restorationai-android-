package com.restorationai.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.PhotoEntity
import com.restorationai.android.data.RoomEntity
import com.restorationai.android.ui.theme.*

/** Photos and meter scans for the open job, filed under the room the tech is standing in. */
@Composable
internal fun CameraScreen(viewModel: AppViewModel) {
    val rooms by viewModel.roomsList.collectAsStateWithLifecycle()
    val photos by viewModel.photosList.collectAsStateWithLifecycle()
    var roomId by rememberSaveable { mutableStateOf<Long?>(null) }
    val room = rooms.firstOrNull { it.id == roomId }
    var camera by remember { mutableStateOf(false) }
    var airReading by remember { mutableStateOf(false) }
    var moistureReading by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<PhotoEntity?>(null) }
    val shown = (if (room == null) photos else photos.filter { it.roomId == room.id }).sortedByDescending { it.createdAt }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(96.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RoomPicker(rooms, room, none = "Whole job") { roomId = it?.id }
                Button(
                    onClick = { camera = true },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Take photo", fontWeight = FontWeight.Bold)
                }
                Text("Scan a meter", color = Color.White, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { airReading = true }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, CyanAccent)) {
                        Text("Temp / RH", color = CyanAccent)
                    }
                    OutlinedButton(
                        onClick = { moistureReading = true },
                        enabled = room != null,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, if (room != null) CyanAccent else SlatePanelBorder)
                    ) { Text("Moisture", color = if (room != null) CyanAccent else SlateTextSecondary) }
                }
                if (room == null) Text("Pick a room to log a moisture reading.", color = SlateTextSecondary, fontSize = 12.sp)
                Text("Photos (${shown.size})", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                if (shown.isEmpty()) Text("No photos here yet.", color = SlateTextSecondary, fontSize = 12.sp)
            }
        }
        items(shown, key = { it.id }) { photo -> PhotoThumb(photo) { viewing = photo } }
    }

    if (camera) {
        CameraCaptureDialog(
            title = "Photo for ${room?.name ?: "the whole job"}",
            onDismiss = { camera = false },
            onCaptured = { file -> camera = false; viewModel.addPhoto(room?.id, file) }
        )
    }
    if (airReading) {
        RoomReadingDialog(
            onScanMeter = viewModel::scanMeter,
            onDismiss = { airReading = false },
            onConfirm = { type, temp, rh ->
                viewModel.addReading(type, room?.name ?: "Job site", temp, rh, roomId = room?.id)
                airReading = false
            }
        )
    }
    if (moistureReading && room != null) {
        MoisturePointDialog(
            onScanMeter = viewModel::scanMeter,
            initialMaterial = room.floorMaterial,
            initialLocation = "",
            initialGoal = null,
            onDismiss = { moistureReading = false },
            onConfirm = { material, location, value, goal ->
                viewModel.addMoisturePoint(room.id, material, location, value, goal)
                moistureReading = false
            }
        )
    }
    viewing?.let { photo ->
        PhotoViewerDialog(photo, onDismiss = { viewing = null }, onDelete = { viewModel.deletePhoto(photo.id); viewing = null })
    }
}

/** A row of room chips. [none] is the label for "no particular room". */
@Composable
internal fun RoomPicker(rooms: List<RoomEntity>, selected: RoomEntity?, none: String, onPick: (RoomEntity?) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        (listOf<RoomEntity?>(null) + rooms).forEach { r ->
            FilterChip(
                selected = selected?.id == r?.id,
                onClick = { onPick(r) },
                label = { Text(r?.name ?: none) },
                colors = FilterChipDefaults.filterChipColors(
                    labelColor = SlateTextSecondary,
                    selectedLabelColor = CyanAccent,
                    selectedContainerColor = CyanAccent.copy(alpha = 0.15f)
                )
            )
        }
    }
}
