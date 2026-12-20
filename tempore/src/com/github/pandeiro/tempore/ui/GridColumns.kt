package com.github.pandeiro.tempore.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Cover-grid column count by window width (spec §10 phase 5): 2 on compact
 * phones, 3 on medium windows (600dp+), 4 on expanded (840dp+). Follows the
 * current configuration, so rotation and foldables recompute for free.
 */
@Composable
fun rememberGridColumns(): Int = gridColumnsFor(LocalConfiguration.current.screenWidthDp)

/** Pure variant for tests and non-composable callers. */
fun gridColumnsFor(widthDp: Int): Int = when {
    widthDp >= 840 -> 4
    widthDp >= 600 -> 3
    else -> 2
}
