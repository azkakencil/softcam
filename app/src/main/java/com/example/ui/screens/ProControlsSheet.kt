package com.example.ui.screens

import android.hardware.camera2.CameraMetadata
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.CameraHardwareCapabilities
import com.example.camera.ProControlsState
import com.example.settings.GlassChip
import com.example.ui.glass.GlassSheet
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ProControlsSheet(
  pro: ProControlsState,
  capabilities: CameraHardwareCapabilities,
  onUpdate: (ProControlsState) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  GlassSheet(
    modifier = modifier.testTag("pro_controls_sheet"),
    onDismiss = onDismiss,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Kontrol Pro Manual",
          color = TextPrimary,
          fontSize = 18.sp,
          fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "Reset Auto",
            color = TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .clickable { onUpdate(ProControlsState(enabled = false)) }
              .padding(horizontal = 10.dp, vertical = 4.dp),
          )
          Text(
            text = "Tutup",
            color = IosYellow,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .clickable { onDismiss() }
              .padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      // ISO
      val isoMin = capabilities.isoRange.lower.toFloat()
      val isoMax = capabilities.isoRange.upper.toFloat().coerceAtLeast(isoMin + 100f)
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("ISO", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(
          text = pro.manualIso?.toString() ?: "AUTO",
          style = TabularNumericStyle.copy(color = IosYellow, fontSize = 13.sp),
        )
      }
      Slider(
        value = (pro.manualIso ?: isoMin.toInt()).toFloat(),
        onValueChange = { onUpdate(pro.copy(enabled = true, manualIso = it.toInt())) },
        valueRange = isoMin..isoMax,
        colors = SliderDefaults.colors(
          thumbColor = IosYellow,
          activeTrackColor = IosYellow,
          inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        ),
      )

      // Shutter Speed (microseconds / fractions)
      val shutterStopsNs = listOf(
        1_000_000_000L / 2000L to "1/2000s",
        1_000_000_000L / 1000L to "1/1000s",
        1_000_000_000L / 250L to "1/250s",
        1_000_000_000L / 60L to "1/60s",
        1_000_000_000L / 15L to "1/15s",
        1_000_000_000L / 4L to "1/4s",
      )
      Text("Shutter Speed", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlassChip(
          label = "AUTO",
          selected = pro.manualExposureNs == null,
          onClick = { onUpdate(pro.copy(manualExposureNs = null)) },
        )
        shutterStopsNs.take(4).forEach { (ns, label) ->
          GlassChip(
            label = label,
            selected = pro.manualExposureNs == ns,
            onClick = { onUpdate(pro.copy(enabled = true, manualExposureNs = ns)) },
          )
        }
      }

      // White Balance
      val wbModes = listOf(
        CameraMetadata.CONTROL_AWB_MODE_AUTO to "Auto",
        CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT to "5500K",
        CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT to "6500K",
        CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT to "3200K",
      )
      Text("White Balance", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        wbModes.forEach { (mode, label) ->
          GlassChip(
            label = label,
            selected = pro.manualWbMode == mode,
            onClick = { onUpdate(pro.copy(enabled = true, manualWbMode = mode)) },
          )
        }
      }

      // Manual Focus
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Fokus Manual", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(
          text = pro.manualFocusNorm?.let { "${(it * 100).toInt()}%" } ?: "AF",
          style = TabularNumericStyle.copy(color = IosYellow, fontSize = 13.sp),
        )
      }
      Slider(
        value = pro.manualFocusNorm ?: 0f,
        onValueChange = { onUpdate(pro.copy(enabled = true, manualFocusNorm = it)) },
        valueRange = 0f..1f,
        colors = SliderDefaults.colors(
          thumbColor = IosYellow,
          activeTrackColor = IosYellow,
          inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        ),
      )

      // RAW DNG Toggle
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text("Format RAW (DNG)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
          Text(
            text = if (capabilities.supportsRaw) "Didukung sensor perangkat" else "Tidak didukung perangkat ini",
            color = TextSecondary,
            fontSize = 11.sp,
          )
        }
        Switch(
          checked = pro.rawDngEnabled && capabilities.supportsRaw,
          enabled = capabilities.supportsRaw,
          onCheckedChange = { onUpdate(pro.copy(enabled = true, rawDngEnabled = it)) },
          colors = SwitchDefaults.colors(
            checkedThumbColor = SoftCamBlack,
            checkedTrackColor = IosYellow,
          ),
        )
      }
    }
  }
}
