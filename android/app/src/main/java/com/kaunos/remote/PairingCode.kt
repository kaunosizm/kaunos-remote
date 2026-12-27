package com.kaunos.remote

/**
 * Small input validator for the six-digit pairing code.
 * Network exchange and one-time server-side claiming are implemented separately.
 */
object PairingCode {
    fun isValid(value: String): Boolean = value.matches(Regex("^\\d{6}$"))
}
