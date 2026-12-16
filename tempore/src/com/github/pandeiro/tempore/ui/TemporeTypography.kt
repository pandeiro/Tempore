package com.github.pandeiro.tempore.ui

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.eddyizm.tempus.R
import com.google.android.material.color.MaterialColors

/**
 * The app's XML typography (typography.xml) as Compose styles: Inter family, the
 * role sizes/weights, and the title/subtitle text colors resolved from the live
 * theme attributes. The fork Compose screens must look like every other screen,
 * so they wrap their content in MaterialTheme with these styles. Keep the values
 * in sync with typography.xml.
 */
@Composable
fun rememberAppTypography(): Typography {
    val inter = FontFamily(Font(R.font.inter))
    // The host view carries the activity's themed context, so these follow
    // light/dark/AMOLED/dynamic accent exactly like the XML screens.
    val decor = LocalView.current
    val titleColor = Color(
        MaterialColors.getColor(decor, com.google.android.material.R.attr.colorOnSurface, 0xFF000000.toInt())
    )
    val subtitleColor = Color(
        MaterialColors.getColor(decor, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF000000.toInt())
    )

    fun titleStyle(size: Int, weight: FontWeight, color: Color) = TextStyle(
        fontFamily = inter,
        fontSize = size.sp,
        fontWeight = weight,
        color = color,
    )

    return Typography(
        displayLarge = titleStyle(26, FontWeight.Bold, titleColor),
        displayMedium = titleStyle(24, FontWeight.Bold, titleColor),
        displaySmall = titleStyle(20, FontWeight.SemiBold, titleColor),
        headlineLarge = titleStyle(26, FontWeight.Bold, titleColor),
        headlineMedium = titleStyle(24, FontWeight.Bold, titleColor),
        headlineSmall = titleStyle(20, FontWeight.SemiBold, titleColor),
        // TitleLarge/TitleMedium/TitleSmall (typography.xml)
        titleLarge = titleStyle(22, FontWeight.Bold, titleColor),
        titleMedium = titleStyle(14, FontWeight.Normal, subtitleColor),
        titleSmall = titleStyle(12, FontWeight.Normal, subtitleColor),
        // BodyLarge/BodyMedium/BodySmall
        bodyLarge = titleStyle(16, FontWeight.Normal, titleColor),
        bodyMedium = titleStyle(14, FontWeight.Normal, titleColor),
        bodySmall = titleStyle(12, FontWeight.Normal, subtitleColor),
        // LabelLarge/LabelMedium/LabelSmall
        labelLarge = titleStyle(16, FontWeight.Medium, titleColor),
        labelMedium = titleStyle(14, FontWeight.Medium, titleColor),
        labelSmall = titleStyle(12, FontWeight.Normal, subtitleColor),
    )
}
