package com.restorationai.server

import com.restorationai.core.Psychrometrics
import com.restorationai.core.sayHello
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

// Small Ktor server on the shared :core code. The app's AI calls still go through the Genkit
// functions in functions/; this server is a place for JVM backend work that wants the same Kotlin logic.
fun main() {
  embeddedServer(Netty, port = 8080, host = "0.0.0.0", module = Application::module).start(wait = true)
}

fun Application.module() {
  routing {
    get("/") { call.respondText(sayHello("Ktor")) }
    // GET /psychrometrics?tempF=72&rh=50 -> "gpp=58.3 dewPointF=52.5"
    get("/psychrometrics") {
      val t = call.request.queryParameters["tempF"]?.toDoubleOrNull()
      val rh = call.request.queryParameters["rh"]?.toDoubleOrNull()
      if (t == null || rh == null) {
        call.respondText("tempF and rh are required numbers", status = HttpStatusCode.BadRequest)
        return@get
      }
      val gpp = Psychrometrics.calculateGPP(t, rh)
      val dp = Psychrometrics.calculateDewPointF(t, rh)
      call.respondText("gpp=${round1(gpp)} dewPointF=${round1(dp)}")
    }
  }
}

private fun round1(v: Double) = Math.round(v * 10) / 10.0
