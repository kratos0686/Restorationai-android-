package com.restorationai.shared

import web.navigator.navigator

class JsPlatform: Platform {
    override val name: String = browserName(navigator.userAgent)
}

// Chromium Edge's user agent also says "Chrome" and "Safari", and Chrome's also says "Safari",
// so check the most specific tokens first instead of taking whichever appears first in the string.
internal fun browserName(userAgent: String): String {
    val tokens = listOf("Edg/" to "Edge", "Edge/" to "Edge", "Firefox/" to "Firefox", "Chrome/" to "Chrome", "Safari/" to "Safari")
    for ((token, label) in tokens) {
        val start = userAgent.indexOf(token)
        if (start >= 0) {
            val version = userAgent.substring(start + token.length).substringBefore(" ")
            return "$label/$version"
        }
    }
    return "Unknown"
}

actual fun getPlatform(): Platform = JsPlatform()
