package com.restorationai.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.ui.theme.*

/**
 * The field app's tabs. Only what a technician needs on a job belongs here: dispatch, the company
 * equipment list, billing, analytics and admin live in the web app.
 */
enum class FieldTab(val title: String, val icon: ImageVector) {
    JOBS("Jobs", Icons.Default.Business),
    CAMERA("Camera", Icons.Default.CameraAlt),
    ENVIRONMENT("Environment", Icons.Default.Thermostat),
    ASSISTANT("Assistant", Icons.Default.Mic)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestorationAppMainView(viewModel: AppViewModel) {
    val wide = LocalConfiguration.current.screenWidthDp >= 850
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(FieldTab.JOBS) }
    var addingJob by rememberSaveable { mutableStateOf(false) }

    // Back goes to the Jobs tab first, then from an open job to the job list, then out of the app.
    BackHandler(enabled = tab != FieldTab.JOBS || activeProject != null) {
        if (tab != FieldTab.JOBS) tab = FieldTab.JOBS else viewModel.clearActiveProject()
    }

    Scaffold(
        containerColor = ObsidianBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkSlateSurface),
                title = {
                    Column {
                        Text("Restoration-AI", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            activeProject?.name ?: "No job open",
                            color = CyanAccent,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (tab == FieldTab.JOBS) {
                        IconButton(onClick = { addingJob = true }, modifier = Modifier.testTag("new_job")) {
                            Icon(Icons.Default.Add, contentDescription = "New job", tint = ElectricAmber)
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (!wide) {
                NavigationBar(containerColor = DarkSlateSurface) {
                    FieldTab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.title) },
                            modifier = Modifier.testTag("tab_${t.name}"),
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CyanAccent,
                                selectedTextColor = CyanAccent,
                                unselectedIconColor = SlateTextSecondary,
                                unselectedTextColor = SlateTextSecondary,
                                indicatorColor = CyanAccent.copy(alpha = 0.15f)
                            )
                        )
                    }
                }
            }
        }
    ) { inner ->
        Row(modifier = Modifier.fillMaxSize().padding(inner).background(ObsidianBackground)) {
            if (wide) {
                NavigationRail(containerColor = DarkSlateSurface) {
                    FieldTab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.title) },
                            modifier = Modifier.testTag("tab_${t.name}"),
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = CyanAccent,
                                selectedTextColor = CyanAccent,
                                unselectedIconColor = SlateTextSecondary,
                                unselectedTextColor = SlateTextSecondary,
                                indicatorColor = CyanAccent.copy(alpha = 0.15f)
                            )
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (tab) {
                    FieldTab.JOBS -> RestorationJobsScreen(viewModel)
                    FieldTab.CAMERA -> NeedsJob(activeProject != null, { tab = FieldTab.JOBS }) { CameraScreen(viewModel) }
                    FieldTab.ENVIRONMENT -> EnvironmentScreen(viewModel)
                    FieldTab.ASSISTANT -> NeedsJob(activeProject != null, { tab = FieldTab.JOBS }) { AssistantScreen(viewModel) }
                }
            }
        }
    }

    if (addingJob) {
        NewJobDialog(
            onDismiss = { addingJob = false },
            onConfirm = { name, address, notes ->
                viewModel.createProject(name, address, notes)
                addingJob = false
                tab = FieldTab.JOBS
            }
        )
    }
}

/** Camera and Assistant save into the open job, so they ask for one first. */
@Composable
private fun NeedsJob(hasJob: Boolean, onPickJob: () -> Unit, content: @Composable () -> Unit) {
    if (hasJob) {
        content()
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Open a job first", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("What you capture here is saved to the open job.", color = SlateTextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onPickJob, colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)) {
            Text("Go to Jobs")
        }
    }
}

@Composable
internal fun NewJobDialog(onDismiss: () -> Unit, onConfirm: (name: String, address: String, notes: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    val valid = name.isNotBlank() && address.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSlateSurface,
        title = { Text("New job", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkTextField(name, { name = it }, "Job name or unit", Modifier.fillMaxWidth())
                DarkTextField(address, { address = it }, "Address", Modifier.fillMaxWidth())
                DarkTextField(notes, { notes = it }, "What you found (optional)", Modifier.fillMaxWidth(), singleLine = false)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(name.trim(), address.trim(), notes.trim()) }) {
                Text("Create", color = if (valid) CyanAccent else SlateTextSecondary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SlateTextSecondary) } }
    )
}
