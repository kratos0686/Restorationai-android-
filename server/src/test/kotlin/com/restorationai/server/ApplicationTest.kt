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
}
