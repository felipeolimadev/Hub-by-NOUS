package com.nous.hub.data.weather

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fix-source gate (`weather-place-label-rev5.md` §4.1 rule 2, §4.4, QA-105/106).
 *
 * `lookupSource` reports which transport path the vendor used, not how old or how
 * sourced our coordinates were, so currency has to be decided here — before a
 * request exists. Both conditions are required, and every uncertainty fails closed.
 */
class NamingFixGateTest {

  private val nowNanos = 5_000_000_000L

  @Test
  fun `an active fix inside the budget may name a place`() {
    val fresh =
      GeoFix(1.0, 2.0, elapsedRealtimeNanos = nowNanos - 1, source = FixSource.CURRENT_REQUEST)
    val atCap =
      GeoFix(
        1.0,
        2.0,
        elapsedRealtimeNanos = nowNanos - NAMING_FIX_MAX_AGE_NANOS,
        source = FixSource.CURRENT_REQUEST,
      )

    assertTrue(fresh.isCurrentForNaming(nowNanos))
    assertTrue("exactly at the cap is still inside the budget", atCap.isCurrentForNaming(nowNanos))
  }

  @Test
  fun `an active fix older than the budget is refused`() {
    val fix =
      GeoFix(
        1.0,
        2.0,
        elapsedRealtimeNanos = nowNanos - NAMING_FIX_MAX_AGE_NANOS - 1,
        source = FixSource.CURRENT_REQUEST,
      )

    assertFalse(fix.isCurrentForNaming(nowNanos))
  }

  @Test
  fun `a last-known fix is refused however fresh its timestamp looks`() {
    val fix = GeoFix(1.0, 2.0, elapsedRealtimeNanos = nowNanos, source = FixSource.LAST_KNOWN)

    assertFalse(fix.isCurrentForNaming(nowNanos))
  }

  @Test
  fun `a fix with no reported source is refused`() {
    val fix = GeoFix(1.0, 2.0, elapsedRealtimeNanos = nowNanos, source = FixSource.UNKNOWN)

    assertFalse(fix.isCurrentForNaming(nowNanos))
  }

  @Test
  fun `a fix with no platform timestamp is refused`() {
    val fix = GeoFix(1.0, 2.0, elapsedRealtimeNanos = null, source = FixSource.CURRENT_REQUEST)

    assertFalse(fix.isCurrentForNaming(nowNanos))
  }

  @Test
  fun `a timestamp in the future is refused rather than trusted`() {
    // A negative age means the two clocks cannot be reconciled; that is not
    // evidence of currency.
    val fix =
      GeoFix(1.0, 2.0, elapsedRealtimeNanos = nowNanos + 1, source = FixSource.CURRENT_REQUEST)

    assertFalse(fix.isCurrentForNaming(nowNanos))
  }
}
