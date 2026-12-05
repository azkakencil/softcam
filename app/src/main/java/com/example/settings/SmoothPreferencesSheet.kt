package com.example.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.camera.CameraHardwareCapabilities
import com.example.ui.glass.GlassSheet
import com.example.ui.glass.GlassSurface
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmoothPreferencesSheet(
  settings: SmoothSettingsState,
  capabilities: CameraHardwareCapabilities,
  onSelectPreset: (SmoothPreset) -> Unit,
  onSelectZoomSpeed: (SmoothZoomSpeed) -> Unit,
  onChangeFocusDuration: (Int) -> Unit,
  onToggleExposureRamp: (Boolean) -> Unit,
  onToggleFrameGyro: (Boolean) -> Unit,
  onSelectUiQuality: (SmoothUiQuality) -> Unit,
  onSelectFps: (Int) -> Unit,
  onSelectEisMode: (EisMode) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  GlassSheet(
    modifier = modifier.testTag("smooth_preferences_sheet"),
    onDismiss = onDismiss,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.smooth_prefs_title),
          color = TextPrimary,
          fontSize = 19.sp,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "Selesai",
          color = IosYellow,
          fontSize = 15.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable { onDismiss() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }

      // Presets
      SectionLabel("Preset SoftCam")
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SmoothPreset.entries.forEach { preset ->
          val active = settings.preset == preset
          GlassChip(
            label = preset.label,
            selected = active,
            onClick = { onSelectPreset(preset) },
            testTag = "preset_${preset.name}",
          )
        }
      }
      Text(
        text = settings.preset.subtitle,
        color = TextSecondary,
        fontSize = 12.sp,
      )

      // EIS Mode + crop trade-off explanation
      SectionLabel("Stabilisasi (EIS + OIS)")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EisMode.entries.forEach { eis ->
          val supported = eis == EisMode.OFF || capabilities.supportsEis
          GlassChip(
            label = if (supported) eis.label else "${eis.label} (N/A)",
            selected = settings.eisMode == eis,
            enabled = supported,
            onClick = { onSelectEisMode(eis) },
            testTag = "eis_${eis.name}",
          )
        }
      }
      GlassSurface(
        shape = RoundedCornerShape(14.dp),
        tintAlpha = 0.25f,
      ) {
        Text(
          text = stringResource(R.string.eis_crop_note),
          color = TextSecondary,
          fontSize = 12.sp,
          lineHeight = 16.sp,
          modifier = Modifier.padding(12.dp),
        )
      }

      // Smooth Zoom Speed
      SectionLabel("Smooth Zoom (Ease-In-Out)")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmoothZoomSpeed.entries.forEach { speed ->
          GlassChip(
            label = speed.label,
            selected = settings.zoomSpeed == speed,
            onClick = { onSelectZoomSpeed(speed) },
            testTag = "zoom_speed_${speed.name}",
          )
        }
      }

      // Smooth Focus Rack Duration
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        SectionLabel("Smooth Focus (Rack Focus)")
        Text(
          text = "${settings.focusDurationMs} ms",
          style = TabularNumericStyle.copy(color = IosYellow, fontSize = 13.sp),
        )
      }
      Slider(
        value = settings.focusDurationMs.toFloat(),
        onValueChange = { onChangeFocusDuration(it.toInt()) },
        valueRange = 120f..800f,
        colors = SliderDefaults.colors(
          thumbColor = IosYellow,
          activeTrackColor = IosYellow,
          inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        ),
      )

      // Smooth Exposure Ramp & Smooth Frame Gyro
      SmoothToggleRow(
        title = "Smooth Exposure",
        subtitle = "Transisi EV bertahap tanpa kedipan eksposur",
        checked = settings.smoothExposureRamp,
        onCheckedChange = onToggleExposureRamp,
      )
      SmoothToggleRow(
        title = "Smooth Frame (Gyro Filter)",
        subtitle = "Low-pass filter giroskop saat merekam video",
        checked = settings.smoothFrameGyro,
        onCheckedChange = onToggleFrameGyro,
      )

      // Smooth UI
      SectionLabel("Smooth UI (Efek Kaca & Animasi)")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmoothUiQuality.entries.forEach { quality ->
          GlassChip(
            label = quality.label,
            selected = settings.smoothUiQuality == quality,
            onClick = { onSelectUiQuality(quality) },
            testTag = "ui_quality_${quality.name}",
          )
        }
      }

      // Frame rate
      SectionLabel("Frame Rate Video")
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        listOf(24, 30, 60, 120, 240).forEach { fps ->
          val available = fps < 120 || capabilities.supportedHighSpeedFps.isNotEmpty()
          GlassChip(
            label = if (fps >= 120) "${fps}fps Slo-Mo" else "${fps} fps",
            selected = settings.targetFps == fps,
            enabled = available,
            onClick = { onSelectFps(fps) },
            testTag = "fps_$fps",
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))
    }
  }
}

@Composable
private fun SectionLabel(text: String) {
  Text(
    text = text,
    color = TextPrimary,
    fontSize = 14.sp,
    fontWeight = FontWeight.SemiBold,
  )
}

@Composable
private fun SmoothToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(text = title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
      Text(text = subtitle, color = TextSecondary, fontSize = 12.sp)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = SoftCamBlack,
        checkedTrackColor = IosYellow,
        uncheckedThumbColor = TextPrimary,
        uncheckedTrackColor = Color.White.copy(alpha = 0.2f),
      ),
    )
  }
}

@Composable
fun GlassChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  testTag: String? = null,
) {
  Box(
    modifier = modifier
      .clip(RoundedCornerShape(999.dp))
      .background(
        when {
          !enabled -> Color.White.copy(alpha = 0.05f)
          selected -> IosYellow
          else -> Color.White.copy(alpha = 0.12f)
        },
      )
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = when {
        !enabled -> TextSecondary.copy(alpha = 0.4f)
        selected -> SoftCamBlack
        else -> TextPrimary
      },
      fontSize = 12.sp,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
    )
  }
}
