package com.moneytracker.app.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Baseline Profile generator for Money Tracker.
 *
 * Captures cold startup, the Home dashboard, and switching to the Transactions tab with a
 * Paging 3 list scroll. Run with:
 *   ./gradlew :app:generateBaselineProfile -Pmt.debugSignRelease=true
 * The profile is written to app/src/main/generated/baselineProfiles and should
 * be committed.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generateBaselineProfile() {
        baselineProfileRule.collect(
            packageName = TARGET_PACKAGE,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()
            dismissFirstRunDialogs()

            // Wait for the dashboard to render.
            device.wait(Until.hasObject(By.text("Transactions")), 5_000)

            // Switch to the Transactions tab and scroll the paged list.
            val transactionsTab = device.findObject(By.desc("Transactions"))
                ?: device.findObject(By.text("Transactions"))
            transactionsTab?.click()

            device.wait(Until.hasObject(By.scrollable(true)), 5_000)
            device.findObject(By.scrollable(true))?.let { list ->
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(Direction.DOWN)
                device.waitForIdle()
                list.fling(Direction.UP)
                device.waitForIdle()
            }
        }
    }
}
