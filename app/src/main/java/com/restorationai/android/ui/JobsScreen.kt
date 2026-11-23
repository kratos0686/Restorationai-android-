package com.restorationai.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.foundation.BorderStroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.ProjectEntity
import com.restorationai.android.ui.theme.*

@Composable
fun RestorationJobsScreen(viewModel: AppViewModel) {
    val projects by viewModel.projectsList.collectAsStateWithLifecycle()
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()

    if (activeProject != null) {
        JobDetailsScreen(project = activeProject!!, onBack = { viewModel.clearActiveProject() })
    } else {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("RESTORATION JOBS", style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Black)
            Spacer(modifier = Modifier.height(16.dp))

            TabRow(
                selectedTabIndex = 0,
                containerColor = Color.Transparent,
                contentColor = CyanAccent,
                indicator = { TabRowDefaults.Indicator(color = CyanAccent, modifier = Modifier.tabIndicatorOffset(it[0])) }
            ) {
                Tab(selected = true, onClick = {}, text = { Text("Recent (${projects.size})") })
                Tab(selected = false, onClick = {}, text = { Text("Not Exported (0)") })
                Tab(selected = false, onClick = {}, text = { Text("All (${projects.size})") })
            }

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(projects) { project ->
                    JobCard(project = project, onClick = { viewModel.selectProject(project) })
                }
            }
        }
    }
}

@Composable
fun JobCard(project: ProjectEntity, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, SlatePanelBorder)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Home, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(project.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Claim #: CL-00${project.id}", color = SlateTextSecondary, fontSize = 12.sp)
                Text("Address: ${project.address}", color = SlateTextSecondary, fontSize = 12.sp)
                Text("Last Update: Today", color = SlateTextSecondary, fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.weight(1f))
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = SlateTextSecondary)
        }
    }
}

@Composable
fun JobDetailsScreen(project: ProjectEntity, onBack: () -> Unit) {
    var expandedChamber by remember { mutableStateOf<String?>(null) }
    var expandedSection by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(project.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            JobTab(title = "Tasks", icon = Icons.Default.Checklist, count = 11)
            JobTab(title = "Dates", icon = Icons.Default.CalendarToday)
            JobTab(title = "Forms", icon = Icons.Default.Description)
            JobTab(title = "Notes", icon = Icons.Default.Note)
        }
        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Floor Plans", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent), border = BorderStroke(1.dp, CyanAccent)) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = CyanAccent)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Level", color = CyanAccent)
                    }
                }
            }

            val rooms = listOf("Bathroom", "Bedroom", "Kitchen")
            
            items(rooms) { room ->
                if (expandedChamber == room) {
                    ChamberDetailView(roomName = room, expandedSection = expandedSection, onSectionToggle = { 
                        expandedSection = if (expandedSection == it) null else it 
                    }, onCollapse = { expandedChamber = null })
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { expandedChamber = room },
                        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
                        border = BorderStroke(1.dp, SlatePanelBorder)
                    ) {
                        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(room, color = Color.White)
                            Icon(Icons.Default.Fullscreen, contentDescription = null, tint = SlateTextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun JobTab(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Icon(icon, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(28.dp))
            if (count != null) {
                Box(
                    modifier = Modifier.offset(x = 12.dp, y = (-4).dp)
                        .clip(CircleShape).background(Color.Red).padding(2.dp)
                ) {
                    Text(count.toString(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(title, color = SlateTextSecondary, fontSize = 12.sp)
    }
}

@Composable
fun ChamberDetailView(roomName: String, expandedSection: String?, onSectionToggle: (String) -> Unit, onCollapse: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSlateSurface),
        border = BorderStroke(1.dp, CyanAccent)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("$roomName [Level 1]", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Category: 1, Class: 2", color = SlateTextSecondary, fontSize = 12.sp)
                }
                IconButton(onClick = onCollapse) {
                    Icon(Icons.Default.Close, contentDescription = "Collapse", tint = SlateTextSecondary)
                }
            }

            val sections = listOf("Dimension / Damage", "Atmospheric", "Moisture Content", "Equipment")
            sections.forEach { section ->
                HorizontalDivider(color = SlatePanelBorder)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onSectionToggle(section) }.padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(section, color = if (expandedSection == section) CyanAccent else Color.White)
                    Icon(
                        if (expandedSection == section) Icons.Default.ExpandLess else Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = if (expandedSection == section) CyanAccent else SlateTextSecondary
                    )
                }
                
                if (expandedSection == section) {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        when (section) {
                            "Dimension / Damage" -> DimensionDamageContent()
                            "Atmospheric" -> AtmosphericContent()
                            "Moisture Content" -> MoistureContent()
                            "Equipment" -> EquipmentContent()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DimensionDamageContent() {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            InputBox("Length", "10'0\"")
            InputBox("Width", "10'0\"")
            InputBox("Height", "8'0\"")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            InputBox("Area (SF)", "100.00")
            InputBox("Volume (CF)", "800.00")
        }
    }
}

@Composable
fun InputBox(label: String, value: String) {
    Column {
        Text(label, color = SlateTextSecondary, fontSize = 10.sp)
        Box(
            modifier = Modifier.background(ObsidianBackground).border(1.dp, SlatePanelBorder, RoundedCornerShape(4.dp)).padding(8.dp)
        ) {
            Text(value, color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
fun AtmosphericContent() {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Date", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("Temp", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("RH", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("GPP", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
        }
        HorizontalDivider(color = SlatePanelBorder, modifier = Modifier.padding(vertical = 4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("05/15", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("91", color = CyanAccent, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("31", color = CyanAccent, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("67.26", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun MoistureContent() {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Material", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("ID", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("Value", color = SlateTextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
        }
        HorizontalDivider(color = SlatePanelBorder, modifier = Modifier.padding(vertical = 4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Dry Wall", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("Ceil BT1", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("72", color = CyanAccent, fontSize = 12.sp, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun EquipmentContent() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Air, contentDescription = null, tint = CyanAccent)
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text("A1: Low Profile Air Mover", color = Color.White, fontSize = 12.sp)
            Text("Start Time: 05/13/2026 12:53 PM", color = SlateTextSecondary, fontSize = 10.sp)
        }
    }
}


