package io.github.ireinamaid150700.skiptale.core

import nu.pattern.OpenCV

/** Nạp thư viện native của OpenCV desktop (openpnp) cho test, đúng một lần cho cả JVM. */
object OpenCvTestSupport {
    private val loaded: Unit by lazy { OpenCV.loadLocally() }

    fun ensureLoaded() = loaded
}
