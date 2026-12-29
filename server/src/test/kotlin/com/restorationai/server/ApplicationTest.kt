package com.restorationai.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApplicationTest {

  @Test
  fun root() = testApplication {
    application { module() }
    val response = client.get("/")
    assertEquals(HttpStatusCode.OK, response.status)
    assertEquals("Hello, Ktor!", response.bodyAsText())
  }

  @Test
  fun psychrometrics() = testApplication {
    application { module() }
    val ok = client.get("/psychrometrics?tempF=70&rh=100")
    assertEquals(HttpStatusCode.OK, ok.status)
    assertTrue(ok.bodyAsText().contains("dewPointF=70.0"), ok.bodyAsText())
    assertEquals(HttpStatusCode.BadRequest, client.get("/psychrometrics?tempF=x").status)
  }

  @Test
  fun psychrometricsDocumentedExample() = testApplication {
    application { module() }
    val response = client.get("/psychrometrics?tempF=72&rh=50")
    assertEquals(HttpStatusCode.OK, response.status)
    assertEquals("gpp=58.2 dewPointF=52.3", response.bodyAsText())
  }

  @Test
  fun psychrometricsRejectsNonFiniteInput() = testApplication {
    application { module() }
    for (q in listOf("tempF=NaN&rh=50", "tempF=72&rh=NaN", "tempF=Infinity&rh=50", "tempF=72&rh=-Infinity")) {
      assertEquals(HttpStatusCode.BadRequest, client.get("/psychrometrics?$q").status, q)
    }
  }

  @Test
  fun psychrometricsRejectsHumidityOutOfRange() = testApplication {
    application { module() }
    assertEquals(HttpStatusCode.BadRequest, client.get("/psychrometrics?tempF=72&rh=-1").status)
    assertEquals(HttpStatusCode.BadRequest, client.get("/psychrometrics?tempF=72&rh=150").status)
    assertEquals(HttpStatusCode.OK, client.get("/psychrometrics?tempF=72&rh=0").status)
    assertEquals(HttpStatusCode.OK, client.get("/psychrometrics?tempF=72&rh=100").status)
  }

  @Test
  fun psychrometricsRejectsTemperatureOutOfRange() = testApplication {
    application { module() }
    assertEquals(HttpStatusCode.BadRequest, client.get("/psychrometrics?tempF=1000&rh=50").status)
    assertEquals(HttpStatusCode.BadRequest, client.get("/psychrometrics?tempF=-51&rh=50").status)
    assertEquals(HttpStatusCode.OK, client.get("/psychrometrics?tempF=-50&rh=50").status)
    assertEquals(HttpStatusCode.OK, client.get("/psychrometrics?tempF=250&rh=1").status)
    assertEquals(HttpStatusCode.BadRequest, client.get("/psychrometrics?tempF=250&rh=50").status)
  }
}
