package com.example.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.settings.FlashModeOption
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom SF-Symbols-inspired thin-outline rounded icons drawn cleanly on Compose Canvas.
 */
@Composable
fun SfFlashIcon(
  mode: FlashModeOption,
  tint: Color,
  modifier: Modifier = Modifier,
  size: Dp = 20.dp,
) {
  Canvas(modifier = modifier.size(size)) {
    val w = this.size.width
    val h = this.size.height
    val bolt = Path().apply {
      moveTo(w * 0.56f, h * 0.12f)
      lineTo(w * 0.26f, h * 0.54f)
      lineTo(w * 0.49f, h * 0.54f)
      lineTo(w * 0.42f, h * 0.88f)
      lineTo(w * 0.74f, h * 0.45f)
      lineTo(w * 0.51f, h * 0.45f)
      close()
    }
    drawPath(
      path = bolt,
      color = tint,
      style = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    if (mode == FlashModeOption.OFF) {
      drawLine(
        color = tint,
        start = Offset(w * 0.16f, h * 0.18f),
        end = Offset(w * 0.84f, h * 0.82f),
        strokeWidth = w * 0.085f,
        cap = StrokeCap.Round,
      )
    } else if (mode == FlashModeOption.AUTO) {
      drawCircle(
        color = tint,
        radius = w * 0.1f,
        center = Offset(w * 0.80f, h * 0.78f),
        style = Stroke(width = w * 0.07f),
      )
    }
  }
}

@Composable
fun SfLivePhotoIcon(
  active: Boolean,
  tint: Color,
  modifier: Modifier = Modifier,
  size: Dp = 20.dp,
) {
  Canvas(modifier = modifier.size(size)) {
    val c = Offset(this.size.width / 2f, this.size.height / 2f)
    val rOuter = this.size.minDimension * 0.42f
    val rMid = this.size.minDimension * 0.26f
    val rInner = this.size.minDimension * 0.09f
    val stroke = this.size.minDimension * 0.08f

    if (active) {
      drawCircle(color = tint, radius = rOuter, center = c, style = Stroke(width = stroke))
    } else {
      // Dashed outer ring when off
      for (i in 0 until 8) {
        drawArc(
          color = tint,
          startAngle = i * 45f + 6f,
          sweepAngle = 28f,
          useCenter = false,
          topLeft = Offset(c.x - rOuter, c.y - rOuter),
          size = Size(rOuter * 2f, rOuter * 2f),
          style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
      }
      drawLine(
        color = tint,
        start = Offset(this.size.width * 0.18f, this.size.height * 0.18f),
        end = Offset(this.size.width * 0.82f, this.size.height * 0.82f),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
      )
    }
    drawCircle(color = tint, radius = rMid, center = c, style = Stroke(width = stroke))
    drawCircle(color = tint, radius = rInner, center = c)
  }
}

@Composable
fun SfFlipCameraIcon(
  tint: Color,
  modifier: Modifier = Modifier,
  size: Dp = 22.dp,
) {
  Canvas(modifier = modifier.size(size)) {
    val w = this.size.width
    val h = this.size.height
    val stroke = w * 0.082f
    val arcRect = Size(w * 0.62f, h * 0.62f)
    val topLeft = Offset(w * 0.19f, h * 0.19f)

    drawArc(
      color = tint,
      startAngle = 200f,
      sweepAngle = 140f,
      useCenter = false,
      topLeft = topLeft,
      size = arcRect,
      style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    drawArc(
      color = tint,
      startAngle = 20f,
      sweepAngle = 140f,
      useCenter = false,
      topLeft = topLeft,
      size = arcRect,
      style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    // Arrowheads
    drawLine(
      color = tint,
      start = Offset(w * 0.78f, h * 0.28f),
      end = Offset(w * 0.78f, h * 0.44f),
      strokeWidth = stroke,
      cap = StrokeCap.Round,
    )
    drawLine(
      color = tint,
      start = Offset(w * 0.78f, h * 0.44f),
      end = Offset(w * 0.62f, h * 0.42f),
      strokeWidth = stroke,
      cap = StrokeCap.Round,
    )
    drawLine(
      color = tint,
      start = Offset(w * 0.22f, h * 0.72f),
      end = Offset(w * 0.22f, h * 0.56f),
      strokeWidth = stroke,
      cap = StrokeCap.Round,
    )
    drawLine(
      color = tint,
      start = Offset(w * 0.22f, h * 0.56f),
      end = Offset(w * 0.38f, h * 0.58f),
      strokeWidth = stroke,
      cap = StrokeCap.Round,
    )
  }
}

@Composable
fun SfMacroFlowerIcon(
  tint: Color,
  modifier: Modifier = Modifier,
  size: Dp = 18.dp,
) {
  Canvas(modifier = modifier.size(size)) {
    val c = Offset(this.size.width / 2f, this.size.height / 2f)
    val petalDist = this.size.minDimension * 0.23f
    val petalRadius = this.size.minDimension * 0.12f
    val stroke = this.size.minDimension * 0.08f
    for (i in 0 until 6) {
      val rad = Math.toRadians((i * 60).toDouble())
      val px = c.x + (cos(rad) * petalDist).toFloat()
      val py = c.y + (sin(rad) * petalDist).toFloat()
      drawCircle(
        color = tint,
        radius = petalRadius,
        center = Offset(px, py),
        style = Stroke(width = stroke),
      )
    }
    drawCircle(color = tint, radius = this.size.minDimension * 0.1f, center = c)
  }
}

@Composable
fun SfExposureSunIcon(
  tint: Color,
  modifier: Modifier = Modifier,
  size: Dp = 18.dp,
) {
  Canvas(modifier = modifier.size(size)) {
    val c = Offset(this.size.width / 2f, this.size.height / 2f)
    val r = this.size.minDimension * 0.2f
    val rayStart = this.size.minDimension * 0.31f
    val rayEnd = this.size.minDimension * 0.43f
    val stroke = this.size.minDimension * 0.085f
    drawCircle(color = tint, radius = r, center = c, style = Stroke(width = stroke))
    for (i in 0 until 8) {
      val rad = Math.toRadians((i * 45).toDouble())
      drawLine(
        color = tint,
        start = Offset(c.x + (cos(rad) * rayStart).toFloat(), c.y + (sin(rad) * rayStart).toFloat()),
        end = Offset(c.x + (cos(rad) * rayEnd).toFloat(), c.y + (sin(rad) * rayEnd).toFloat()),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
      )
    }
  }
}

@Composable
fun SfGridIcon(
  tint: Color,
  modifier: Modifier = Modifier,
  size: Dp = 18.dp,
) {
  Canvas(modifier = modifier.size(size)) {
    val w = this.size.width
    val h = this.size.height
    val stroke = w * 0.08f
    drawRoundRect(
      color = tint,
      topLeft = Offset(w * 0.14f, h * 0.14f),
      size = Size(w * 0.72f, h * 0.72f),
      cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
      style = Stroke(width = stroke),
    )
    drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.38f, h * 0.86f), stroke)
    drawLine(tint, Offset(w * 0.62f, h * 0.14f), Offset(w * 0.62f, h * 0.86f), stroke)
    drawLine(tint, Offset(w * 0.14f, h * 0.38f), Offset(w * 0.86f, h * 0.38f), stroke)
    drawLine(tint, Offset(w * 0.14f, h * 0.62f), Offset(w * 0.86f, h * 0.62f), stroke)
  }
}
