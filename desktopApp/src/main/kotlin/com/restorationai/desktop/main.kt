package com.restorationai.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.restorationai.shared.App

fun main() = application {
  Window(onCloseRequest = ::exitApplication, title = "Restoration AI") {
    App()
  }
}
