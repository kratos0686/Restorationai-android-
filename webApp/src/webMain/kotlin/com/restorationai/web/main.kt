package com.restorationai.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.restorationai.shared.App

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
  ComposeViewport { App() }
}
