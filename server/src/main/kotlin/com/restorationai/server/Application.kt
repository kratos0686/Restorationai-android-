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
    // GET /psychrometrics?tempF=72&rh=50 -> "gpp=58.2 dewPointF=52.3"
    get("/psychrometrics") {
      val t = call.request.queryParameters["tempF"]?.toDoubleOrNull()
      val rh = call.request.queryParameters["rh"]?.toDoubleOrNull()
      // toDoubleOrNull() accepts "NaN" and "Infinity", and Psychrometrics clamps RH, so bad input
      // would otherwise come back as a plausible reading. Reject it here instead.
      if (t == null || rh == null || !t.isFinite() || !rh.isFinite()) {
        call.respondText("tempF and rh are required finite numbers", status = HttpStatusCode.BadRequest)
        return@get
      }
      if (rh < 0.0 || rh > 100.0) {
        call.respondText("rh must be between 0 and 100", status = HttpStatusCode.BadRequest)
        return@get
      }
      // Same range the Firestore rules accept for a reading; outside it the formulas give nonsense.
      if (t < -50.0 || t > 250.0) {
        call.respondText("tempF must be between -50 and 250", status = HttpStatusCode.BadRequest)
        return@get
      }
      // Above about 212 °F at high RH the vapor pressure passes sea-level air pressure, and GPP would come back as 0.
      if (Psychrometrics.calculateVaporPressure(t, rh) >= 29.921) {
        call.respondText("tempF and rh describe air that can't exist at sea level", status = HttpStatusCode.BadRequest)
        return@get
      }
      val gpp = Psychrometrics.calculateGPP(t, rh)
      val dp = Psychrometrics.calculateDewPointF(t, rh)
      call.respondText("gpp=${round1(gpp)} dewPointF=${round1(dp)}")
    }
  }
}

private fun round1(v: Double) = Math.round(v * 10) / 10.0
