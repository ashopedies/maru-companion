package com.example

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the permanent application ID of each edition.
 *
 * Android treats a changed ID as a different app: an installed Companion would stop updating and
 * its on-device history would be left behind. Do not edit these values to make a build pass.
 */
class EditionIdentityTest {

  @Test
  fun `application id matches the installed app for this edition`() {
    val expected = when (BuildConfig.FLAVOR) {
      "companion" -> "com.aistudio.maruforever.kxrvqp"
      "journey" -> "com.ashopedies.marujourney"
      else -> error("Unknown edition: ${BuildConfig.FLAVOR}")
    }

    assertEquals(expected, BuildConfig.APPLICATION_ID)
  }
}
