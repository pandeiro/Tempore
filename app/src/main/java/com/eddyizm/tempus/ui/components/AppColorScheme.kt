package com.eddyizm.tempus.ui.components

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.eddyizm.tempus.helper.ThemeHelper
import com.eddyizm.tempus.util.Preferences
import com.google.android.material.color.MaterialColors

/**
 * The one Compose color scheme for the app.
 *
 * AppTheme has already applied light/dark, AMOLED and the dynamic accent before
 * Compose runs, so this resolves the live theme attributes instead of
 * re-deriving the palette by hand. Compose surfaces then match every XML screen
 * (and a new theme preference automatically applies to both).
 */
@Composable
fun rememberAppColorScheme(): ColorScheme {
    val context = LocalContext.current
    val view = LocalView.current
    val isDark = when (Preferences.getTheme()) {
        ThemeHelper.LIGHT_MODE -> false
        ThemeHelper.DARK_MODE -> true
        else -> isSystemInDarkTheme()
    }
    val baseScheme = when {
        Preferences.isDynamicColorAccent() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        isDark -> darkColorScheme()
        else -> lightColorScheme()
    }

    return remember(view, context, isDark) {
        // MaterialColors resolves references and ColorStateLists correctly;
        // reading TypedValue.data by hand does not (yielding transparent garbage).
        fun resolveColor(attr: Int, fallback: Color): Color {
            val resolved = Color(MaterialColors.getColor(view, attr, fallback.toArgb()))
            return if (resolved.alpha == 0f) fallback else resolved
        }

        val primary = resolveColor(com.google.android.material.R.attr.colorPrimary, baseScheme.primary)
        baseScheme.copy(
            primary = primary,
            onPrimary = resolveColor(com.google.android.material.R.attr.colorOnPrimary, baseScheme.onPrimary),
            primaryContainer = resolveColor(com.google.android.material.R.attr.colorPrimaryContainer, baseScheme.primaryContainer),
            onPrimaryContainer = resolveColor(com.google.android.material.R.attr.colorOnPrimaryContainer, baseScheme.onPrimaryContainer),
            inversePrimary = resolveColor(com.google.android.material.R.attr.colorPrimaryInverse, baseScheme.inversePrimary),
            secondary = resolveColor(com.google.android.material.R.attr.colorSecondary, baseScheme.secondary),
            onSecondary = resolveColor(com.google.android.material.R.attr.colorOnSecondary, baseScheme.onSecondary),
            secondaryContainer = resolveColor(com.google.android.material.R.attr.colorSecondaryContainer, baseScheme.secondaryContainer),
            onSecondaryContainer = resolveColor(com.google.android.material.R.attr.colorOnSecondaryContainer, baseScheme.onSecondaryContainer),
            tertiary = resolveColor(com.google.android.material.R.attr.colorTertiary, baseScheme.tertiary),
            onTertiary = resolveColor(com.google.android.material.R.attr.colorOnTertiary, baseScheme.onTertiary),
            tertiaryContainer = resolveColor(com.google.android.material.R.attr.colorTertiaryContainer, baseScheme.tertiaryContainer),
            onTertiaryContainer = resolveColor(com.google.android.material.R.attr.colorOnTertiaryContainer, baseScheme.onTertiaryContainer),
            background = resolveColor(android.R.attr.colorBackground, baseScheme.background),
            onBackground = resolveColor(com.google.android.material.R.attr.colorOnBackground, baseScheme.onBackground),
            surface = resolveColor(com.google.android.material.R.attr.colorSurface, baseScheme.surface),
            onSurface = resolveColor(com.google.android.material.R.attr.colorOnSurface, baseScheme.onSurface),
            surfaceVariant = resolveColor(com.google.android.material.R.attr.colorSurfaceVariant, baseScheme.surfaceVariant),
            onSurfaceVariant = resolveColor(com.google.android.material.R.attr.colorOnSurfaceVariant, baseScheme.onSurfaceVariant),
            surfaceContainerLowest = resolveColor(com.google.android.material.R.attr.colorSurfaceContainerLowest, baseScheme.surfaceContainerLowest),
            surfaceContainerLow = resolveColor(com.google.android.material.R.attr.colorSurfaceContainerLow, baseScheme.surfaceContainerLow),
            surfaceContainer = resolveColor(com.google.android.material.R.attr.colorSurfaceContainer, baseScheme.surfaceContainer),
            surfaceContainerHigh = resolveColor(com.google.android.material.R.attr.colorSurfaceContainerHigh, baseScheme.surfaceContainerHigh),
            surfaceContainerHighest = resolveColor(com.google.android.material.R.attr.colorSurfaceContainerHighest, baseScheme.surfaceContainerHighest),
            error = resolveColor(com.google.android.material.R.attr.colorError, baseScheme.error),
            onError = resolveColor(com.google.android.material.R.attr.colorOnError, baseScheme.onError),
            errorContainer = resolveColor(com.google.android.material.R.attr.colorErrorContainer, baseScheme.errorContainer),
            onErrorContainer = resolveColor(com.google.android.material.R.attr.colorOnErrorContainer, baseScheme.onErrorContainer),
            outline = resolveColor(com.google.android.material.R.attr.colorOutline, baseScheme.outline),
            outlineVariant = resolveColor(com.google.android.material.R.attr.colorOutlineVariant, baseScheme.outlineVariant),
            inverseSurface = resolveColor(com.google.android.material.R.attr.colorSurfaceInverse, baseScheme.inverseSurface),
            inverseOnSurface = resolveColor(com.google.android.material.R.attr.colorOnSurfaceInverse, baseScheme.inverseOnSurface),
            surfaceTint = primary
        )
    }
}
