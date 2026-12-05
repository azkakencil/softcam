package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.glass.GlassSurface
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.HapticFeedbackHelper
import java.util.Locale
import kotlin.math.abs

@Composable
fun ZoomSelector(
  zoomStops: List<Float>,
  currentZoom: Float,
  minZoom: Float,
  maxZoom: Float,
  onSelectStop: (Float) -> Unit,
  onOpenDial: () -> Unit,
  onContinuousDragZoom: (Float) -> Unit,
  onCloseDial: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val haptic = remember { HapticFeedbackHelper() }
  val closestStop = remember(zoomStops, currentZoom) {
    zoomStops.minByOrNull { abs(it - currentZoom) } ?: 1.0f
  }

  GlassSurface(
    modifier = modifier
      .testTag("zoom_selector_capsule")
      .pointerInput(minZoom, maxZoom) {
        var dragZoom = currentZoom
        detectDragGesturesAfterLongPress(
          onDragStart = {
            dragZoom = currentZoom
            haptic.confirm(view)
            onOpenDial()
          },
          onDragEnd = { onCloseDial() },
          onDragCancel = { onCloseDial() },
          onDrag = { change, dragAmount ->
            change.consume()
            val factor = 1f + (-dragAmount.x / 220f)
            dragZoom = (dragZoom * factor).coerceIn(minZoom, maxZoom)
            onContinuousDragZoom(dragZoom)
          },
        )
      },
    shape = RoundedCornerShape(999.dp),
    tintAlpha = 0.36f,
    enableTouchMorph = true,
  ) {
    Row(
      modifier = Modifier
        .height(44.dp)
        .padding(horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      zoomStops.forEach { stop ->
        val isActive = abs(stop - closestStop) < 0.01f
        val itemSize by animateDpAsState(
          targetValue = if (isActive) 34.dp else 28.dp,
          animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
          label = "zoom_item_size",
        )
        val scale by animateFloatAsState(
          targetValue = if (isActive) 1.0f else 0.90f,
          animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
          label = "zoom_item_scale",
        )
        val bgColor by animateColorAsState(
          targetValue = if (isActive) IosYellow else Color.White.copy(alpha = 0.08f),
          label = "zoom_item_bg",
        )
        val labelColor by animateColorAsState(
          targetValue = if (isActive) SoftCamBlack else TextSecondary,
          label = "zoom_item_fg",
        )

        val displayText = if (isActive) {
          formatZoomLabel(currentZoom)
        } else {
          formatZoomStop(stop)
        }

        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(itemSize)
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
            }
            .clip(CircleShape)
            .background(bgColor)
            .semantics { contentDescription = "Zoom $displayText" }
            .testTag("zoom_stop_${stop}")
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
            ) {
              haptic.tick(view)
              onSelectStop(stop)
            },
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = displayText,
            style = TabularNumericStyle.copy(
              fontSize = if (isActive) 12.sp else 11.sp,
              color = labelColor,
            ),
            maxLines = 1,
          )
        }
      }
    }
  }
}

private fun formatZoomStop(stop: Float): String {
  return if (stop < 1f) {
    String.format(Locale.US, "%.1f", stop)
  } else if (abs(stop - stop.toInt()) < 0.05f) {
    "${stop.toInt()}"
  } else {
    String.format(Locale.US, "%.1f", stop)
  }
}

fun formatZoomLabel(zoom: Float): String {
  return if (zoom < 1f) {
    String.format(Locale.US, "%.1fx", zoom)
  } else if (abs(zoom - zoom.toInt()) < 0.05f) {
    "${zoom.toInt()}x"
  } else {
    String.format(Locale.US, "%.1fx", zoom)
  }
}
