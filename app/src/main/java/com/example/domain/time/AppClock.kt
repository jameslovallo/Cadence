package com.example.domain.time

import java.time.LocalDate
import java.time.ZoneId

/**
 * Time seam for app logic. Tests can inject a fixed clock instead of reading the system clock.
 */
interface AppClock {
  fun nowMillis(): Long
  fun today(zone: ZoneId = ZoneId.systemDefault()): LocalDate
}

object SystemAppClock : AppClock {
  override fun nowMillis(): Long = System.currentTimeMillis()

  override fun today(zone: ZoneId): LocalDate = LocalDate.now(zone)
}
