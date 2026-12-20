package com.github.pandeiro.tempore.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import com.google.android.material.color.MaterialColors

/**
 * The fork Compose screens must use the same palette as every other screen: this
 * resolves the activity's live theme attributes (AppTheme handles light/dark/AMOLED
 * and the dynamic-accent pref already), so no palette is duplicated here. The
 * queue uses the shared scheme in ui.components.rememberAppColorScheme; the Home
 * and Library screens use this one.
 */
@Composable
fun rememberTemporeColorScheme(): ColorScheme {
    // The host view carries the activity's themed context (AppTheme: light/dark/
    // AMOLED/dynamic accent), so attributes resolve exactly like every other
    // screen - without casting the Compose local context.
    val decor = LocalView.current

    fun c(attr: Int, fallback: Int): Color = Color(MaterialColors.getColor(decor, attr, fallback))
    fun c(attr: Int): Color = Color(MaterialColors.getColor(decor, attr, 0xFF000000.toInt()))

    val primary = c(com.google.android.material.R.attr.colorPrimary)
    // Built on a dark shell and fully overridden from the live theme, so every
    // visible role follows light/dark/AMOLED exactly like the XML screens. The
    // container roles carry the AMOLED elevation ladder.
    return darkColorScheme().copy(
        primary = primary,
        onPrimary = c(com.google.android.material.R.attr.colorOnPrimary),
        primaryContainer = c(com.google.android.material.R.attr.colorPrimaryContainer),
        onPrimaryContainer = c(com.google.android.material.R.attr.colorOnPrimaryContainer),
        inversePrimary = c(com.google.android.material.R.attr.colorPrimaryInverse),
        secondary = c(com.google.android.material.R.attr.colorSecondary),
        onSecondary = c(com.google.android.material.R.attr.colorOnSecondary),
        secondaryContainer = c(com.google.android.material.R.attr.colorSecondaryContainer),
        onSecondaryContainer = c(com.google.android.material.R.attr.colorOnSecondaryContainer),
        tertiary = c(com.google.android.material.R.attr.colorTertiary),
        onTertiary = c(com.google.android.material.R.attr.colorOnTertiary),
        tertiaryContainer = c(com.google.android.material.R.attr.colorTertiaryContainer),
        onTertiaryContainer = c(com.google.android.material.R.attr.colorOnTertiaryContainer),
        background = c(android.R.attr.colorBackground),
        onBackground = c(com.google.android.material.R.attr.colorOnBackground),
        surface = c(com.google.android.material.R.attr.colorSurface),
        onSurface = c(com.google.android.material.R.attr.colorOnSurface),
        surfaceVariant = c(com.google.android.material.R.attr.colorSurfaceVariant),
        onSurfaceVariant = c(com.google.android.material.R.attr.colorOnSurfaceVariant),
        surfaceTint = primary,
        inverseSurface = c(com.google.android.material.R.attr.colorSurfaceInverse),
        inverseOnSurface = c(com.google.android.material.R.attr.colorOnSurfaceInverse),
        error = c(com.google.android.material.R.attr.colorError),
        onError = c(com.google.android.material.R.attr.colorOnError),
        errorContainer = c(com.google.android.material.R.attr.colorErrorContainer),
        onErrorContainer = c(com.google.android.material.R.attr.colorOnErrorContainer),
        outline = c(com.google.android.material.R.attr.colorOutline),
        outlineVariant = c(com.google.android.material.R.attr.colorOutlineVariant, 0x00000000.toInt()),
        scrim = Color.Transparent,
        surfaceDim = c(android.R.attr.colorBackground),
        surfaceBright = c(com.google.android.material.R.attr.colorSurfaceContainerHigh),
        surfaceContainerLowest = c(com.google.android.material.R.attr.colorSurfaceContainerLowest),
        surfaceContainerLow = c(com.google.android.material.R.attr.colorSurfaceContainerLow),
        surfaceContainer = c(com.google.android.material.R.attr.colorSurfaceContainer),
        surfaceContainerHigh = c(com.google.android.material.R.attr.colorSurfaceContainerHigh),
        surfaceContainerHighest = c(com.google.android.material.R.attr.colorSurfaceContainerHighest),
    )
}
