package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.settings.CameraMode
import com.example.ui.theme.GlassSpecularBottom
import com.example.ui.theme.GlassSpecularTop
import com.example.ui.theme.IosRed
import com.example.ui.theme.TextPrimary
import com.example.util.HapticFeedbackHelper

@Composable
fun ShutterButton(
  mode: CameraMode,
  isRecording: Boolean,
  isCapturing: Boolean,
  panoProgress: Float,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val haptic = remember { HapticFeedbackHelper() }
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  val isVideoMode = mode == CameraMode.VIDEO || mode == CameraMode.CINEMATIC

  val outerScale by animateFloatAsState(
    targetValue = if (isPressed) 0.92f else 1.0f,
    animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
    label = "shutter_outer_scale",
  )

  val innerScale by animateFloatAsState(
    targetValue = when {
      isPressed -> 0.86f
      isRecording -> 0.52f
      else -> 1.0f
    },
    animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
    label = "shutter_inner_scale",
  )

  val innerCorner by animateDpAsState(
    targetValue = if (isRecording) 10.dp else 32.dp,
    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
    label = "shutter_inner_corner",
  )

  val innerColor by animateColorAsState(
    targetValue = if (isVideoMode || isRecording) IosRed else TextPrimary,
    label = "shutter_inner_color",
  )

  val cdText = stringResource(R.string.cd_shutter_button)

  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .size(82.dp)
      .graphicsLayer {
        scaleX = outerScale
        scaleY = outerScale
      }
      .semantics { contentDescription = cdText }
      .testTag("shutter_button")
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        role = Role.Button,
        onClick = {
          haptic.confirm(view)
          onClick()
        },
      ),
    contentAlignment = Alignment.Center,
  ) {
    // Outer translucent glass ring
    Box(
      modifier = Modifier
        .size(78.dp)
        .clip(CircleShape)
        .background(Color.White.copy(alpha = 0.14f))
        .border(
          width = 3.dp,
          brush = Brush.verticalGradient(listOf(GlassSpecularTop, Color.White.copy(alpha = 0.85f), GlassSpecularBottom)),
          shape = CircleShape,
        ),
    )

    if (mode == CameraMode.PANO && isCapturing) {
      CircularProgressIndicator(
        progress = { panoProgress.coerceIn(0.05f, 1f) },
        modifier = Modifier.size(82.dp),
        color = Color(0xFFFFD60A),
        strokeWidth = 3.dp,
        trackColor = Color.Transparent,
      )
    }

    // Inner morphing core (white circle -> red circle -> red rounded square)
    Box(
      modifier = Modifier
        .size(60.dp)
        .graphicsLayer {
          scaleX = innerScale
          scaleY = innerScale
        }
        .clip(RoundedCornerShape(innerCorner))
        .background(innerColor),
    )
  }
}
