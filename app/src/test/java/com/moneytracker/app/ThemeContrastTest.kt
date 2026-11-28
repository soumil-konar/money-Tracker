package com.moneytracker.app

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.moneytracker.app.data.local.ThemeAccent
import com.moneytracker.app.ui.theme.resolveColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/**
 * WCAG 2.1 AA guard (1.4.3): every content/container role pair, in every accent and in both
 * light and dark, must reach 4.5:1 so labels on buttons, chips and cards stay readable.
 */
class ThemeContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun ColorScheme.pairs(): List<Triple<String, Color, Color>> = listOf(
        Triple("primary/onPrimary", primary, onPrimary),
        Triple("secondary/onSecondary", secondary, onSecondary),
        Triple("tertiary/onTertiary", tertiary, onTertiary),
        Triple("error/onError", error, onError),
        Triple("primaryContainer/onPrimaryContainer", primaryContainer, onPrimaryContainer),
        Triple("secondaryContainer/onSecondaryContainer", secondaryContainer, onSecondaryContainer),
        Triple("tertiaryContainer/onTertiaryContainer", tertiaryContainer, onTertiaryContainer),
        Triple("errorContainer/onErrorContainer", errorContainer, onErrorContainer),
        Triple("background/onBackground", background, onBackground),
        Triple("surface/onSurface", surface, onSurface),
        Triple("surfaceVariant/onSurfaceVariant", surfaceVariant, onSurfaceVariant),
        Triple("surface/onSurfaceVariant", surface, onSurfaceVariant),
        Triple("background/onSurfaceVariant", background, onSurfaceVariant),
    )

    @Test
    fun `all accent schemes meet WCAG AA contrast for text roles`() {
        val failures = mutableListOf<String>()
        ThemeAccent.entries.forEach { accent ->
            listOf(false, true).forEach { isDark ->
                val scheme = resolveColorScheme(accent, isDark)
                scheme.pairs().forEach { (name, bg, fg) ->
                    val ratio = contrast(bg, fg)
                    if (ratio < 4.5) {
                        failures += "${accent.name} ${if (isDark) "dark" else "light"} $name = ${"%.2f".format(ratio)}"
                    }
                }
            }
        }
        assertTrue("Contrast below 4.5:1:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
