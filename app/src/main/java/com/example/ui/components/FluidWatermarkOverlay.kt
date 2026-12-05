package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.settings.SmoothSettingsState
import com.example.settings.WatermarkPosition
import com.example.settings.WatermarkStyle
import com.example.ui.glass.GlassSurface
import com.example.ui.icons.SfLivePhotoIcon
import com.example.ui.theme.IosYellow
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Floating live preview of the customizable Fluid Glass watermark on the viewfinder.
 * Positioned safely away from the top status pill and bottom shutter controls.
 */
@Composable
fun FloatingFluidWatermarkOverlay(
  settings: SmoothSettingsState,
  zoomRatio: Float,
  onTapWatermark: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val alignment = when (settings.watermarkPosition) {
    WatermarkPosition.BOTTOM_LEFT -> Alignment.BottomStart
    WatermarkPosition.BOTTOM_CENTER -> Alignment.BottomCenter
    WatermarkPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
    WatermarkPosition.TOP_LEFT -> Alignment.TopStart
    WatermarkPosition.TOP_RIGHT -> Alignment.TopEnd
  }

  val edgePaddingModifier = when (settings.watermarkPosition) {
    WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT ->
      Modifier
        .statusBarsPadding()
        .padding(top = 66.dp, start = 16.dp, end = 16.dp)
    else ->
      Modifier.padding(bottom = 258.dp, start = 16.dp, end = 16.dp)
  }

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = alignment,
  ) {
    AnimatedVisibility(
      visible = settings.watermarkEnabled,
      enter = fadeIn() + scaleIn(initialScale = 0.92f),
      exit = fadeOut() + scaleOut(targetScale = 0.92f),
      modifier = edgePaddingModifier,
    ) {
      WatermarkChipContent(
        text = settings.watermarkText.ifBlank { "SoftCam" },
        style = settings.watermarkStyle,
        glassAlpha = settings.watermarkGlassAlpha,
        showLensBadge = settings.watermarkShowLensBadge,
        showTimestamp = settings.watermarkShowTimestamp,
        zoomLabel = formatZoomLabel(zoomRatio),
        modifier = Modifier
          .testTag("floating_watermark_badge")
          .clickable { onTapWatermark() },
      )
    }
  }
}

@Composable
fun WatermarkChipContent(
  text: String,
  style: WatermarkStyle,
  glassAlpha: Float,
  showLensBadge: Boolean,
  showTimestamp: Boolean,
  zoomLabel: String,
  modifier: Modifier = Modifier,
) {
  val timeText = remember(showTimestamp) {
    if (showTimestamp) SimpleDateFormat("dd MMM • HH:mm", Locale.getDefault()).format(Date()) else ""
  }

  if (style == WatermarkStyle.MINIMAL_TEXT) {
    val suffix = buildList {
      if (showLensBadge) add(zoomLabel)
      if (showTimestamp && timeText.isNotEmpty()) add(timeText)
    }.joinToString(" • ")
    Text(
      text = if (suffix.isEmpty()) text else "$text  •  $suffix",
      style = TextStyle(
        color = TextPrimary.copy(alpha = 0.92f),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        shadow = Shadow(color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f), blurRadius = 8f),
      ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    )
    return
  }

  GlassSurface(
    modifier = modifier,
    shape = RoundedCornerShape(999.dp),
    tintAlpha = glassAlpha,
    blurRadius = 16.dp,
    enableTouchMorph = true,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      SfLivePhotoIcon(active = true, tint = IosYellow, size = 14.dp)
      Text(
        text = text,
        color = TextPrimary,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (showLensBadge) {
        Text(
          text = "•  $zoomLabel",
          style = TabularNumericStyle.copy(fontSize = 11.sp, color = IosYellow),
          maxLines = 1,
        )
      }
      if (showTimestamp && timeText.isNotEmpty()) {
        Text(
          text = "•  $timeText",
          color = TextPrimary.copy(alpha = 0.72f),
          fontSize = 10.5.sp,
          maxLines = 1,
        )
      }
    }
  }
}
