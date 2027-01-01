package com.restorationai.android.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.restorationai.android.data.DailyNote
import com.restorationai.android.data.GeminiClient
import com.restorationai.android.report.ReportPdfExporter
import com.restorationai.android.ui.theme.*

/** Talk instead of type: the voice field log, and a daily note written from what was logged. */
@Composable
internal fun AssistantScreen(viewModel: AppViewModel) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FieldLogCard(viewModel)
        DailyNoteCard(viewModel)
    }
}

/** Writes the daily note from the job's logged data and shares it as the job report PDF. */
@Composable
internal fun DailyNoteCard(viewModel: AppViewModel) {
    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val writing by viewModel.isGeneratingNarrative.collectAsStateWithLifecycle()
    val note by viewModel.generatedReport.collectAsStateWithLifecycle()
    val exporting by viewModel.isExportingPdf.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    FieldCard("Daily note") {
        Text(
            if (GeminiClient.aiAvailable()) "Written by Gemini from this job's readings, equipment and notes. Check it before you send it."
            else "Lists this job's readings, equipment and notes.",
            color = SlateTextSecondary,
            fontSize = 12.sp
        )
        Button(
            onClick = { viewModel.writeDailyNote() },
            enabled = !writing,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = ObsidianBackground)
        ) { Text(if (writing) "Writing..." else if (note == null) "Write daily note" else "Write it again") }

        note?.let { text ->
            val plain = DailyNote.plain(text)
            Text(plain, color = SlateTextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(plain))
                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(1f)) { Text("Copy", color = CyanAccent) }
                OutlinedButton(
                    enabled = !exporting,
                    modifier = Modifier.weight(1f).testTag("export_report_pdf"),
                    onClick = {
                        viewModel.exportReportPdf(text) { file ->
                            if (file == null) {
                                Toast.makeText(context, "Could not create the PDF.", Toast.LENGTH_LONG).show()
                            } else if (!ReportPdfExporter.share(context, file, "${project?.name ?: "Job"} report")) {
                                Toast.makeText(context, "PDF saved, but no app on this phone can share it.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                ) { Text(if (exporting) "Building..." else "Share PDF", color = CyanAccent) }
            }
        }
    }
}
