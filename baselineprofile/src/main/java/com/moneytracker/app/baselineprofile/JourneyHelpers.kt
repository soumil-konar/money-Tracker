package com.moneytracker.app.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

internal const val TARGET_PACKAGE = "com.moneytracker.app"

/**
 * A fresh install shows a name prompt (and, on Android 13+, may ask for notification
 * permission). Get past both so the journey measures the real dashboard.
 */
internal fun MacrobenchmarkScope.dismissFirstRunDialogs() {
    device.wait(Until.hasObject(By.text("Skip")), 2_000)
    device.findObject(By.text("Skip"))?.click()

    val allow = device.findObject(By.res("com.android.permissioncontroller:id/permission_allow_button"))
        ?: device.findObject(By.text("Allow"))
    allow?.click()
    device.waitForIdle()
}
