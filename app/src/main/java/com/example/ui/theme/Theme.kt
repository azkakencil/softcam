package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SoftCamDarkColorScheme = darkColorScheme(
  primary = IosYellow,
  onPrimary = SoftCamBlack,
  secondary = GlassElevatedTint,
  onSecondary = TextPrimary,
  tertiary = IosRed,
  onTertiary = TextPrimary,
  background = SoftCamBlack,
  onBackground = TextPrimary,
  surface = GlassSurfaceTint,
  onSurface = TextPrimary,
  surfaceVariant = GlassElevatedTint,
  onSurfaceVariant = TextSecondary,
  error = IosRed,
  onError = TextPrimary,
  outline = GlassSpecularTop,
)

@Composable
fun SoftCamTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = SoftCamDarkColorScheme,
    typography = SoftCamTypography,
    content = content,
  )
}
