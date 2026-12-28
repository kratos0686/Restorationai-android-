package com.restorationai.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.restorationai.core.Psychrometrics
import kotlin.math.roundToInt

/**
 * Shared screen for the desktop, web and iOS apps. The Android field app is :app; this starts with the
 * psychrometric readout so every platform runs the same math from :core.
 */
@Composable
@Preview
fun App() {
  MaterialTheme {
    Surface(Modifier.fillMaxSize()) {
      var tempText by remember { mutableStateOf("72") }
      var rhText by remember { mutableStateOf("50") }
      val temp = tempText.toDoubleOrNull()
      val rh = rhText.toDoubleOrNull()
      Column(
        modifier = Modifier.safeContentPadding().padding(16.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("Restoration AI", style = MaterialTheme.typography.headlineSmall)
        Text("Running on ${remember { getPlatform().name }}", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(tempText, { tempText = it }, label = { Text("Air temperature (°F)") }, singleLine = true)
        OutlinedTextField(rhText, { rhText = it }, label = { Text("Relative humidity (%)") }, singleLine = true)
        if (temp != null && rh != null) {
          Text("GPP ${oneDecimal(Psychrometrics.calculateGPP(temp, rh))}")
          Text("Dew point ${oneDecimal(Psychrometrics.calculateDewPointF(temp, rh))} °F")
          Text(Psychrometrics.getDryingRecommendation(temp, rh, isWoodFloorPresent = false))
        } else {
          Text("Enter a temperature and humidity to see GPP and dew point.")
        }
      }
    }
  }
}

private fun oneDecimal(value: Double): String = ((value * 10).roundToInt() / 10.0).toString()
