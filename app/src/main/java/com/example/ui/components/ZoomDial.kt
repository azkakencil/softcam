package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.glass.GlassSurface
import com.example.ui.theme.IosYellow
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import com.example.util.HapticFeedbackHelper
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.sin

/**
 * Curved iPhone-style continuous zoom dial with radial tick marks and haptic snap detents.
 */
@Composable
fun ZoomDial(
  visible: Boolean,
  currentZoom: Float,
  minZoom: Float,
  maxZoom: Float,
  zoomStops: List<Float>,
  onZoomChange: (Float) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val haptic = remember { HapticFeedbackHelper() }
  var lastSnappedStop by remember { mutableFloatStateOf(-1f) }

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + scaleIn(initialScale = 0.9f),
    exit = fadeOut() + scaleOut(targetScale = 0.9f),
    modifier = modifier,
  ) {
    GlassSurface(
      modifier = Modifier
        .width(300.dp)
        .height(118.dp)
        .testTag("zoom_dial_wheel")
        .pointerInput(minZoom, maxZoom) {
          detectHorizontalDragGestures(
            onDragEnd = { onDismiss() },
            onDragCancel = { onDismiss() },
          ) { change, dragAmount ->
            change.consume()
            val logMin = ln(minZoom.coerceAtLeast(0.5f))
            val logMax = ln(maxZoom.coerceAtLeast(1.1f))
            val currentLog = ln(currentZoom.coerceIn(minZoom, maxZoom))
            val deltaLog = (-dragAmount / 480f) * (logMax - logMin)
            val nextZoom = exp((currentLog + deltaLog).coerceIn(logMin, logMax))

            val nearStop = zoomStops.firstOrNull { abs(it - nextZoom) < 0.04f }
            if (nearStop != null && abs(nearStop - lastSnappedStop) > 0.01f) {
              lastSnappedStop = nearStop
              haptic.tick(view)
            } else if (nearStop == null) {
              lastSnappedStop = -1f
            }
            onZoomChange(nextZoom)
          }
        },
      shape = RoundedCornerShape(32.dp),
      tintAlpha = 0.48f,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 10.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = formatZoomLabel(currentZoom),
          style = TabularNumericStyle.copy(
            fontSize = 16.sp,
            color = IosYellow,
          ),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(74.dp),
        ) {
          Canvas(modifier = Modifier.matchParentSize()) {
            val cx = size.width / 2f
            val cy = size.height * 2.15f
            val radius = size.height * 1.9f

            val logMin = ln(minZoom.coerceAtLeast(0.5f))
            val logMax = ln(maxZoom.coerceAtLeast(1.1f))
            val normCurrent = ((ln(currentZoom.coerceIn(minZoom, maxZoom)) - logMin) /
              (logMax - logMin).coerceAtLeast(0.01f)).coerceIn(0f, 1f)

            val tickCount = 36
            val totalSpanDeg = 84f
            for (i in 0..tickCount) {
              val frac = i.toFloat() / tickCount
              val angleDeg = -90f + (frac - normCurrent) * totalSpanDeg
              if (angleDeg in -132f..-48f) {
                val rad = Math.toRadians(angleDeg.toDouble())
                val isMajor = i % 6 == 0
                val innerR = radius - if (isMajor) 20f else 12f
                val outerR = radius
                val start = Offset(cx + (cos(rad) * innerR).toFloat(), cy + (sin(rad) * innerR).toFloat())
                val end = Offset(cx + (cos(rad) * outerR).toFloat(), cy + (sin(rad) * outerR).toFloat())
                val alpha = (1f - abs(angleDeg + 90f) / 45f).coerceIn(0.15f, 1f)
                drawLine(
                  color = if (isMajor) TextPrimary.copy(alpha = alpha) else Color.White.copy(alpha = alpha * 0.55f),
                  start = start,
                  end = end,
                  strokeWidth = if (isMajor) 3f else 1.8f,
                  cap = StrokeCap.Round,
                )
              }
            }

            // Center yellow indicator needle
            drawLine(
              color = IosYellow,
              start = Offset(cx, cy - radius - 8f),
              end = Offset(cx, cy - radius + 24f),
              strokeWidth = 4.5f,
              cap = StrokeCap.Round,
            )
          }
        }
      }
    }
  }
}
