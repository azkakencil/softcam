package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.settings.CameraMode
import com.example.ui.glass.GlassSurface
import com.example.ui.theme.IosYellow
import com.example.ui.theme.TextSecondary
import com.example.util.HapticFeedbackHelper

@Composable
fun ModeSelector(
  selectedMode: CameraMode,
  onSelectMode: (CameraMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val haptic = remember { HapticFeedbackHelper() }
  val modes = CameraMode.entries
  val selectedIndex = modes.indexOf(selectedMode).coerceAtLeast(0)

  GlassSurface(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp)
      .testTag("mode_selector_capsule"),
    shape = RoundedCornerShape(999.dp),
    tintAlpha = 0.34f,
    enableTouchMorph = true,
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxWidth()
        .height(44.dp)
        .padding(4.dp)
        .pointerInput(selectedMode) {
          var dragAccum = 0f
          detectHorizontalDragGestures(
            onDragEnd = { dragAccum = 0f },
            onDragCancel = { dragAccum = 0f },
          ) { _, dragAmount ->
            dragAccum += dragAmount
            if (dragAccum > 48f && selectedIndex > 0) {
              dragAccum = 0f
              haptic.tick(view)
              onSelectMode(modes[selectedIndex - 1])
            } else if (dragAccum < -48f && selectedIndex < modes.lastIndex) {
              dragAccum = 0f
              haptic.tick(view)
              onSelectMode(modes[selectedIndex + 1])
            }
          }
        },
    ) {
      val itemWidth = maxWidth / modes.size
      val indicatorOffset by animateDpAsState(
        targetValue = itemWidth * selectedIndex,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "mode_blob_offset",
      )

      // Blob morphing pill highlight
      Box(
        modifier = Modifier
          .offset(x = indicatorOffset)
          .width(itemWidth)
          .height(36.dp)
          .clip(RoundedCornerShape(999.dp))
          .background(Color.White.copy(alpha = 0.14f)),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        modes.forEach { mode ->
          val active = mode == selectedMode
          val color by animateColorAsState(
            targetValue = if (active) IosYellow else TextSecondary,
            label = "mode_text_color",
          )
          Box(
            modifier = Modifier
              .width(itemWidth)
              .height(36.dp)
              .clip(RoundedCornerShape(999.dp))
              .testTag("mode_tab_${mode.name}")
              .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
              ) {
                if (!active) {
                  haptic.tick(view)
                  onSelectMode(mode)
                }
              },
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = mode.label,
              color = color,
              fontSize = 11.sp,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
              letterSpacing = 0.5.sp,
              textAlign = TextAlign.Center,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}
