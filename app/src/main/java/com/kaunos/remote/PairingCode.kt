package com.kaunos.remote

object PairingCode {
    fun isValid(value: String): Boolean = value.matches(Regex("^\\d{6}$"))
}
