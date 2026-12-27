package com.kaunos.remote

/**
 * Consent-flow placeholder.
 *
 * A real Android implementation must launch MediaProjection's system consent
 * flow from a visible user action and must never capture the screen silently.
 * This starter deliberately does not request or bypass any device permissions.
 */
object ScreenShareConsent {
    const val REQUIRE_EXPLICIT_USER_ACTION = true
    const val REQUIRE_VISIBLE_FOREGROUND_NOTIFICATION = true
}
