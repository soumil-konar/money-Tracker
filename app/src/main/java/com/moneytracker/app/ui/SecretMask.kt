package com.moneytracker.app.ui

/**
 * Masks a stored secret for display, keeping only the last four characters
 * ("••••abcd"). Returns "" when nothing is saved. Short secrets are fully masked.
 */
fun maskSecret(value: String): String {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return ""
    return if (trimmed.length <= 8) "••••" else "••••" + trimmed.takeLast(4)
}
