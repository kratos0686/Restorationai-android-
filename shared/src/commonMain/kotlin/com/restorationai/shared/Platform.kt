package com.restorationai.shared

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
