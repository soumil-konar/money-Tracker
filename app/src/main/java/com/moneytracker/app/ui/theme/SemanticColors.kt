package com.moneytracker.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

private val SuccessOnLight = Color(0xFF065F46) // deep emerald: 7.7:1 on white
private val SuccessOnDark = Color(0xFF34D399)  // bright emerald: 10:1+ on dark surfaces

private val SuccessGaugeLight = listOf(Color(0xFF047857), Color(0xFF10B981))
private val SuccessGaugeDark = listOf(Color(0xFF10B981), Color(0xFF34D399))

private val ColorScheme.isLight: Boolean get() = background.luminance() > 0.5f

/**
 * Green for "verified" and "positive" states (verified balances, sync OK, ...).
 *
 * Material has no success role, and the previous fixed #10B981 was only about 2.5:1 against
 * white, so as text or icon on a light surface it was hard to read. This picks a deep green on
 * light themes and a bright one on dark themes, so it reaches WCAG AA (4.5:1) in every theme,
 * including tinted success badges (success at 18% over the surface).
 */
val ColorScheme.success: Color
    get() = if (isLight) SuccessOnLight else SuccessOnDark

/** Two-stop green for progress arcs and other graphics (3:1 against the track is enough). */
val ColorScheme.successGradient: List<Color>
    get() = if (isLight) SuccessGaugeLight else SuccessGaugeDark
