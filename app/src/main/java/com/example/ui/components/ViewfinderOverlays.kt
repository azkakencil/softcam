package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.settings.AspectRatioOption
import com.example.ui.glass.GlassSurface
import com.example.ui.icons.SfMacroFlowerIcon
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import kotlin.math.abs

/**
 * Smooth animated aspect ratio letterbox mask over full-screen viewfinder.
 */
@Composable
fun AspectRatioMask(
  aspectRatio: AspectRatioOption,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val w = constraints.maxWidth.toFloat()
    val h = constraints.maxHeight.toFloat()
    val targetVisibleHeight = when (aspectRatio) {
      AspectRatioOption.RATIO_16_9 -> h
      AspectRatioOption.RATIO_4_3 -> (w * 4f / 3f).coerceAtMost(h)
      AspectRatioOption.RATIO_1_1 -> w.coerceAtMost(h)
    }
    val targetMaskFraction = ((h - targetVisibleHeight) / (2f * h)).coerceIn(0f, 0.35f)
    val animatedMaskFraction by animateFloatAsState(
      targetValue = targetMaskFraction,
      animationSpec = tween(220),
      label = "aspect_mask",
    )

    if (animatedMaskFraction > 0.005f) {
      val barColor = SoftCamBlack.copy(alpha = 0.88f)
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(maxHeight * animatedMaskFraction)
          .background(barColor)
          .align(Alignment.TopCenter),
      )
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(maxHeight * animatedMaskFraction)
          .background(barColor)
          .align(Alignment.BottomCenter),
      )
    }
  }
}

@Composable
fun RuleOfThirdsGrid(
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  if (!visible) return
  Canvas(modifier = modifier.fillMaxSize()) {
    val lineColor = Color.White.copy(alpha = 0.24f)
    val stroke = 1.dp.toPx()
    val x1 = size.width / 3f
    val x2 = size.width * 2f / 3f
    val y1 = size.height / 3f
    val y2 = size.height * 2f / 3f
    drawLine(lineColor, Offset(x1, 0f), Offset(x1, size.height), stroke)
    drawLine(lineColor, Offset(x2, 0f), Offset(x2, size.height), stroke)
    drawLine(lineColor, Offset(0f, y1), Offset(size.width, y1), stroke)
    drawLine(lineColor, Offset(0f, y2), Offset(size.width, y2), stroke)
  }
}

@Composable
fun HorizonLevelOverlay(
  visible: Boolean,
  rollDegrees: Float,
  modifier: Modifier = Modifier,
) {
  if (!visible) return
  val isLevel = abs(rollDegrees) < 1.3f
  val color = if (isLevel) IosYellow else Color.White.copy(alpha = 0.72f)

  Canvas(
    modifier = modifier
      .width(120.dp)
      .height(24.dp),
  ) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val halfSpan = size.width * 0.38f
    val rad = Math.toRadians(rollDegrees.coerceIn(-25f, 25f).toDouble())
    val dx = (kotlin.math.cos(rad) * halfSpan).toFloat()
    val dy = (kotlin.math.sin(rad) * halfSpan).toFloat()
    val stroke = if (isLevel) 2.5.dp.toPx() else 1.5.dp.toPx()

    // Left and right reference ticks
    drawLine(Color.White.copy(alpha = 0.35f), Offset(cx - halfSpan - 12f, cy), Offset(cx - halfSpan - 4f, cy), 1.5.dp.toPx(), StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.35f), Offset(cx + halfSpan + 4f, cy), Offset(cx + halfSpan + 12f, cy), 1.5.dp.toPx(), StrokeCap.Round)

    // Tilting horizon line
    drawLine(color, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), stroke, StrokeCap.Round)
  }
}

@Composable
fun LiveHistogramOverlay(
  visible: Boolean,
  bins: List<Float>,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
    GlassSurface(
      shape = RoundedCornerShape(12.dp),
      tintAlpha = 0.44f,
    ) {
      Canvas(
        modifier = Modifier
          .width(110.dp)
          .height(42.dp)
          .padding(6.dp),
      ) {
        if (bins.isEmpty()) return@Canvas
        val path = Path()
        val stepX = size.width / (bins.size - 1).coerceAtLeast(1)
        path.moveTo(0f, size.height)
        bins.forEachIndexed { idx, v ->
          val x = idx * stepX
          val y = size.height * (1f - v.coerceIn(0f, 1f))
          path.lineTo(x, y)
        }
        path.lineTo(size.width, size.height)
        path.close()
        drawPath(path, color = Color.White.copy(alpha = 0.38f))
        drawPath(path, color = Color.White.copy(alpha = 0.85f), style = Stroke(width = 1.2.dp.toPx()))
      }
    }
  }
}

@Composable
fun LivePulsingBadge(
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
    val transition = rememberInfiniteTransition(label = "live_pulse")
    val alpha by transition.animateFloat(
      initialValue = 0.45f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
      label = "live_alpha",
    )
    GlassSurface(
      shape = RoundedCornerShape(999.dp),
      tintColor = IosYellow,
      tintAlpha = 0.9f * alpha,
    ) {
      Text(
        text = stringResource(R.string.live_badge),
        color = SoftCamBlack,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
      )
    }
  }
}

@Composable
fun MacroIndicatorBadge(
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
    GlassSurface(
      shape = RoundedCornerShape(999.dp),
      tintAlpha = 0.55f,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        SfMacroFlowerIcon(tint = IosYellow, size = 16.dp)
        Text(
          text = stringResource(R.string.macro_badge),
          color = IosYellow,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
fun CountdownOverlay(
  remainingSeconds: Int,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(visible = remainingSeconds > 0, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "$remainingSeconds",
        style = TabularNumericStyle.copy(
          fontSize = 96.sp,
          color = TextPrimary.copy(alpha = 0.9f),
        ),
      )
    }
  }
}
