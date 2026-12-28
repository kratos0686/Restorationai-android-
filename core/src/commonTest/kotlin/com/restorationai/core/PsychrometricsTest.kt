package com.restorationai.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PsychrometricsTest {

  private fun near(expected: Double, actual: Double, tolerance: Double) =
    assertTrue(abs(expected - actual) <= tolerance, "expected $expected ± $tolerance, got $actual")

  @Test
  fun dewPoint_atSaturation_equalsAirTemperature() {
    near(70.0, Psychrometrics.calculateDewPointF(70.0, 100.0), 0.05)
  }

  @Test
  fun saturatedVaporPressure_matchesChart() {
    // ASHRAE saturation pressures: 0.363 inHg at 50 °F, 0.79 at 72 °F, 1.933 at 100 °F.
    near(0.79, Psychrometrics.calculateSaturatedVaporPressure(72.0), 0.01)
    near(0.363, Psychrometrics.calculateSaturatedVaporPressure(50.0), 0.01)
    near(1.933, Psychrometrics.calculateSaturatedVaporPressure(100.0), 0.02)
  }

  @Test
  fun gpp_risesWithHumidity() {
    val dry = Psychrometrics.calculateGPP(72.0, 30.0)
    val wet = Psychrometrics.calculateGPP(72.0, 80.0)
    assertTrue(wet > dry)
    // 72 °F / 50 % RH is about 58 GPP on a standard psychrometric chart.
    near(58.0, Psychrometrics.calculateGPP(72.0, 50.0), 4.0)
  }

  @Test
  fun equipmentSizing_class2Room() {
    val r = EquipmentSizing.calculate(12.0, 15.0, 8.0, waterClass = 2, waterCategory = 1)
    assertEquals(29, r.requiredPpd)
    assertEquals(1, r.dehumidifiers)
    assertEquals(3, r.airMoversMin)
    assertEquals(4, r.airMoversMax)
  }
}
