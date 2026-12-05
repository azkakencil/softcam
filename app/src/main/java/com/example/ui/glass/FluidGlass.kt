package com.example.ui.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.settings.SmoothUiQuality
import com.example.ui.theme.GlassSpecularBottom
import com.example.ui.theme.GlassSpecularMid
import com.example.ui.theme.GlassSpecularTop
import com.example.ui.theme.GlassSurfaceTint
import com.example.util.HapticFeedbackHelper

/**
 * CompositionLocal controlling Fluid Glass fidelity globally based on Smooth Preferences
 * and real-time Choreographer frame performance.
 */
val LocalGlassQuality = compositionLocalOf { SmoothUiQuality.FULL }

/**
 * AGSL RuntimeShader (API 33+) producing subtle refractive edge dispersion & specular sheen
 * on Fluid Glass surfaces without obstructing readability.
 */
private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 touchPos;
uniform float activeBoost;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(size, float2(1.0));
    float2 centered = uv - 0.5;
    float edgeDist = length(centered * float2(1.0, 1.3));
    float2 refractOffset = centered * (edgeDist * edgeDist) * 3.5;
    half4 base = content.eval(fragCoord - refractOffset);

    float distToTouch = distance(fragCoord, touchPos);
    float touchGlow = exp(-distToTouch / 110.0) * (0.14 + activeBoost * 0.14);
    float topRim = smoothstep(0.18, 0.0, uv.y) * 0.10;

    return half4(
        min(base.r + touchGlow + topRim, 1.0),
        min(base.g + touchGlow + topRim, 1.0),
        min(base.b + touchGlow + topRim * 1.1, 1.0),
        base.a
    );
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun rememberLiquidGlassEffect(
  size: IntSize,
  touchOffset: Offset,
  isPressed: Boolean,
  blurRadiusPx: Float,
): RenderEffect {
  val shader = RuntimeShader(LIQUID_GLASS_AGSL)
  shader.setFloatUniform("size", size.width.toFloat().coerceAtLeast(1f), size.height.toFloat().coerceAtLeast(1f))
  val tx = if (touchOffset == Offset.Unspecified) size.width * 0.5f else touchOffset.x
  val ty = if (touchOffset == Offset.Unspecified) size.height * 0.2f else touchOffset.y
  shader.setFloatUniform("touchPos", tx, ty)
  shader.setFloatUniform("activeBoost", if (isPressed) 1f else 0f)

  val shaderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
  return if (blurRadiusPx > 0.5f) {
    val blurEffect = RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
    RenderEffect.createChainEffect(shaderEffect, blurEffect)
  } else {
    shaderEffect
  }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GlassSurface(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(999.dp),
  tintAlpha: Float = 0.36f,
  tintColor: Color = GlassSurfaceTint,
  blurRadius: Dp = 18.dp,
  enableTouchMorph: Boolean = false,
  pressed: Boolean = false,
  content: @Composable BoxScope.() -> Unit,
) {
  val quality = LocalGlassQuality.current
  var containerSize by remember { mutableStateOf(IntSize.Zero) }
  var touchOffset by remember { mutableStateOf(Offset.Unspecified) }

  val scale by animateFloatAsState(
    targetValue = if (pressed && quality != SmoothUiQuality.OFF) 0.94f else 1f,
    animationSpec = spring(
      dampingRatio = 0.6f,
      stiffness = Spring.StiffnessMedium,
    ),
    label = "glass_scale",
  )

  val borderBrush = remember {
    Brush.linearGradient(
      colors = listOf(GlassSpecularTop, GlassSpecularMid, GlassSpecularBottom),
    )
  }

  val topHighlightBrush = remember {
    Brush.verticalGradient(
      colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
    )
  }

  Box(
    modifier = modifier
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .onSizeChanged { containerSize = it }
      .shadow(
        elevation = if (quality == SmoothUiQuality.OFF) 2.dp else 10.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.45f),
        spotColor = Color.Black.copy(alpha = 0.45f),
      )
      .clip(shape)
      .then(
        if (enableTouchMorph) {
          Modifier.pointerInteropFilter { event ->
            when (event.actionMasked) {
              MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                touchOffset = Offset(event.x, event.y)
              }
              MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touchOffset = Offset.Unspecified
              }
            }
            false
          }
        } else {
          Modifier
        }
      )
      .border(width = 0.9.dp, brush = borderBrush, shape = shape),
  ) {
    // Backdrop frosted layer — kept behind crisp foreground icons/text
    val effectiveBlur = when (quality) {
      SmoothUiQuality.FULL -> blurRadius
      SmoothUiQuality.REDUCED -> (blurRadius * 0.45f)
      SmoothUiQuality.OFF -> 0.dp
    }

    Box(
      modifier = Modifier
        .matchParentSize()
        .graphicsLayer {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            quality == SmoothUiQuality.FULL &&
            containerSize.width > 0 &&
            containerSize.height > 0
          ) {
            renderEffect = rememberLiquidGlassEffect(
              size = containerSize,
              touchOffset = touchOffset,
              isPressed = pressed,
              blurRadiusPx = effectiveBlur.toPx(),
            ).asComposeRenderEffect()
          }
        }
        .then(
          if (Build.VERSION.SDK_INT in Build.VERSION_CODES.S until Build.VERSION_CODES.TIRAMISU &&
            effectiveBlur > 0.dp
          ) {
            Modifier.blur(effectiveBlur)
          } else {
            Modifier
          }
        )
        .background(
          color = tintColor.copy(
            alpha = when (quality) {
              SmoothUiQuality.FULL -> tintAlpha
              SmoothUiQuality.REDUCED -> (tintAlpha + 0.12f).coerceAtMost(0.65f)
              SmoothUiQuality.OFF -> (tintAlpha + 0.26f).coerceAtMost(0.78f)
            },
          ),
        )
        .drawBehind {
          drawRect(brush = topHighlightBrush)
          if (touchOffset != Offset.Unspecified && quality != SmoothUiQuality.OFF) {
            drawCircle(
              brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                center = touchOffset,
                radius = size.maxDimension * 0.45f,
              ),
              center = touchOffset,
              radius = size.maxDimension * 0.45f,
            )
          }
        },
    )

    content()
  }
}

@Composable
fun GlassButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = 48.dp,
  shape: Shape = CircleShape,
  tintAlpha: Float = 0.38f,
  tintColor: Color = GlassSurfaceTint,
  enabled: Boolean = true,
  hapticTick: Boolean = true,
  content: @Composable BoxScope.() -> Unit,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val haptic = remember { HapticFeedbackHelper() }

  GlassSurface(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .size(size),
    shape = shape,
    tintAlpha = tintAlpha,
    tintColor = tintColor,
    enableTouchMorph = true,
    pressed = isPressed,
  ) {
    Box(
      modifier = Modifier
        .matchParentSize()
        .clickable(
          interactionSource = interactionSource,
          indication = null,
          enabled = enabled,
          role = Role.Button,
          onClick = {
            if (hapticTick) haptic.tick(view) else haptic.confirm(view)
            onClick()
          },
        ),
      contentAlignment = Alignment.Center,
      content = content,
    )
  }
}

@Composable
fun GlassPill(
  modifier: Modifier = Modifier,
  visible: Boolean = true,
  tintAlpha: Float = 0.34f,
  tintColor: Color = GlassSurfaceTint,
  horizontalPadding: Dp = 14.dp,
  verticalPadding: Dp = 6.dp,
  content: @Composable RowScope.() -> Unit,
) {
  val quality = LocalGlassQuality.current
  AnimatedVisibility(
    visible = visible,
    enter = if (quality == SmoothUiQuality.OFF) fadeIn() else fadeIn() + scaleIn(initialScale = 0.94f),
    exit = if (quality == SmoothUiQuality.OFF) fadeOut() else fadeOut() + scaleOut(targetScale = 0.94f),
    modifier = modifier,
  ) {
    GlassSurface(
      shape = RoundedCornerShape(999.dp),
      tintAlpha = tintAlpha,
      tintColor = tintColor,
      enableTouchMorph = true,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
      )
    }
  }
}

@Composable
fun GlassSheet(
  modifier: Modifier = Modifier,
  onDismiss: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  GlassSurface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    tintAlpha = 0.68f,
    tintColor = Color(0xFF141416),
    blurRadius = 24.dp,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier
          .width(40.dp)
          .height(4.dp)
          .clip(CircleShape)
          .background(Color.White.copy(alpha = 0.35f))
          .then(
            if (onDismiss != null) Modifier.clickable { onDismiss() } else Modifier
          ),
      )
      Spacer(modifier = Modifier.height(14.dp))
      content()
    }
  }
}
