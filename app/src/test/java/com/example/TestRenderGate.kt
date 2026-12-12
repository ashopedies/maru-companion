package com.example

/**
 * Gates heavy PNG screenshot writes in Robolectric tests behind `-PcaptureRenders=true`.
 * Compose UI assertions still execute on every test run.
 */
internal fun shouldCaptureRenders(): Boolean =
    System.getProperty("captureRenders")?.equals("true", ignoreCase = true) == true
