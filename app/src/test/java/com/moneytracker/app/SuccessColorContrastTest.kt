package com.moneytracker.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.moneytracker.app.data.local.ThemeAccent
import com.moneytracker.app.ui.theme.resolveColorScheme
import com.moneytracker.app.ui.theme.success
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/** The success green is used as text/icon on surfaces and on a tinted badge; both must be AA. */
class SuccessColorContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun `success green is readable on every surface in every accent and mode`() {
        val failures = mutableListOf<String>()
        ThemeAccent.entries.forEach { accent ->
            listOf(false, true).forEach { isDark ->
                val scheme = resolveColorScheme(accent, isDark)
                val success = scheme.success
                val surfaces = mapOf(
                    "background" to scheme.background,
                    "surface" to scheme.surface,
                    "surfaceVariant" to scheme.surfaceVariant,
                    // Badges use success at 18% over the surface (Cards.kt, Dialogs.kt).
                    "tinted badge" to success.copy(alpha = 0.18f).compositeOver(scheme.surface),
                    "tinted badge on variant" to success.copy(alpha = 0.18f).compositeOver(scheme.surfaceVariant),
                )
                surfaces.forEach { (name, bg) ->
                    val ratio = contrast(success, bg)
                    if (ratio < 4.5) {
                        failures += "${accent.name} ${if (isDark) "dark" else "light"} success on $name = ${"%.2f".format(ratio)}"
                    }
                }
            }
        }
        assertTrue("Success green below 4.5:1:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
