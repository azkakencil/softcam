package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.camera.FocusReticleState
import com.example.ui.glass.GlassSurface
import com.example.ui.icons.SfExposureSunIcon
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import kotlin.math.roundToInt

@Composable
fun FocusExposureOverlay(
  reticle: FocusReticleState?,
  evIndex: Int,
  evRange: android.util.Range<Int>,
  onExposureChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (reticle == null || !reticle.visible) return

  val scale by animateFloatAsState(
    targetValue = 1f,
    animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
    label = "focus_reticle_scale",
  )

  val density = LocalDensity.current

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val pxW = with(density) { maxWidth.toPx() }
    val pxH = with(density) { maxHeight.toPx() }
    val reticleSizePx = with(density) { 80.dp.toPx() }
    val xPx = (reticle.normX * pxW - reticleSizePx / 2f).coerceIn(16f, (pxW - reticleSizePx - 70f).coerceAtLeast(16f))
    val yPx = (reticle.normY * pxH - reticleSizePx / 2f).coerceIn(80f, (pxH - reticleSizePx - 140f).coerceAtLeast(80f))

    Column(
      modifier = Modifier.offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) },
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      if (reticle.locked) {
        GlassSurface(
          shape = RoundedCornerShape(999.dp),
          tintColor = IosYellow,
          tintAlpha = 0.92f,
        ) {
          Text(
            text = stringResource(R.string.ae_af_locked),
            color = SoftCamBlack,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Focus Reticle
        Canvas(
          modifier = Modifier
            .size(78.dp)
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
            },
        ) {
          val w = size.width
          val h = size.height
          val stroke = 2.dp.toPx()
          drawRect(color = IosYellow, style = Stroke(width = stroke))
          // Midpoint tick marks like iOS Camera
          val tick = 7.dp.toPx()
          drawLine(IosYellow, Offset(w / 2f, 0f), Offset(w / 2f, tick), stroke)
          drawLine(IosYellow, Offset(w / 2f, h), Offset(w / 2f, h - tick), stroke)
          drawLine(IosYellow, Offset(0f, h / 2f), Offset(tick, h / 2f), stroke)
          drawLine(IosYellow, Offset(w, h / 2f), Offset(w - tick, h / 2f), stroke)
        }

        // Exposure Sun Vertical Slider
        val minEv = evRange.lower
        val maxEv = evRange.upper.coerceAtLeast(minEv + 1)
        val normEv = ((evIndex - minEv).toFloat() / (maxEv - minEv)).coerceIn(0f, 1f)
        var dragAccum by remember(evIndex) { mutableFloatStateOf(0f) }

        Box(
          modifier = Modifier
            .width(34.dp)
            .height(116.dp)
            .pointerInput(minEv, maxEv, evIndex) {
              detectVerticalDragGestures { change, dragAmount ->
                change.consume()
                dragAccum -= dragAmount
                val stepPx = 12f
                if (kotlin.math.abs(dragAccum) >= stepPx) {
                  val deltaSteps = (dragAccum / stepPx).toInt()
                  dragAccum -= deltaSteps * stepPx
                  val next = (evIndex + deltaSteps).coerceIn(minEv, maxEv)
                  if (next != evIndex) onExposureChange(next)
                }
              }
            },
          contentAlignment = Alignment.Center,
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            val lineX = size.width / 2f
            drawLine(
              color = IosYellow.copy(alpha = 0.45f),
              start = Offset(lineX, 10f),
              end = Offset(lineX, size.height - 10f),
              strokeWidth = 2.dp.toPx(),
              cap = StrokeCap.Round,
            )
          }
          val sunOffsetY = ((1f - normEv) - 0.5f) * 86f
          Box(modifier = Modifier.offset(y = sunOffsetY.dp)) {
            SfExposureSunIcon(tint = IosYellow, size = 22.dp)
          }
        }
      }
    }
  }
}
