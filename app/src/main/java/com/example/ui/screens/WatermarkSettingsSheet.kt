package com.example.ui.screens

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.example.settings.GlassChip
import com.example.settings.SmoothSettingsState
import com.example.settings.WatermarkPosition
import com.example.settings.WatermarkStyle
import com.example.ui.components.WatermarkChipContent
import com.example.ui.components.formatZoomLabel
import com.example.ui.glass.GlassSheet
import com.example.ui.glass.GlassSurface
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatermarkSettingsSheet(
  settings: SmoothSettingsState,
  currentZoom: Float,
  onToggleEnabled: (Boolean) -> Unit,
  onSelectStyle: (WatermarkStyle) -> Unit,
  onChangeText: (String) -> Unit,
  onSelectPosition: (WatermarkPosition) -> Unit,
  onToggleLensBadge: (Boolean) -> Unit,
  onToggleTimestamp: (Boolean) -> Unit,
  onChangeGlassAlpha: (Float) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val textPresets = listOf("Shot on SoftCam", "SoftCam Pro", "Fluid Glass", "Captured in Motion")

  GlassSheet(
    modifier = modifier.testTag("watermark_settings_sheet"),
    onDismiss = onDismiss,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Pengaturan Watermark",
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
            .testTag("watermark_done_button")
            .clickable { onDismiss() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }

      // Live Fluid Glass Watermark Preview Card
      GlassSurface(
        shape = RoundedCornerShape(18.dp),
        tintAlpha = 0.28f,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = if (settings.watermarkEnabled) "Pratinjau Mengambang" else "Watermark Nonaktif",
            color = TextSecondary,
            fontSize = 11.sp,
          )
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
          ) {
            WatermarkChipContent(
              text = settings.watermarkText.ifBlank { "SoftCam" },
              style = settings.watermarkStyle,
              glassAlpha = settings.watermarkGlassAlpha,
              showLensBadge = settings.watermarkShowLensBadge,
              showTimestamp = settings.watermarkShowTimestamp,
              zoomLabel = formatZoomLabel(currentZoom),
            )
          }
        }
      }

      // Master toggle
      WatermarkToggleRow(
        title = "Aktifkan Watermark",
        subtitle = "Tampilkan mengambang di viewfinder & simpan ke hasil foto",
        checked = settings.watermarkEnabled,
        onCheckedChange = onToggleEnabled,
        testTag = "watermark_enabled_switch",
      )

      // Custom Text Input + Presets
      Text(
        text = "Teks Watermark Kustom",
        color = TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
      )
      OutlinedTextField(
        value = settings.watermarkText,
        onValueChange = onChangeText,
        singleLine = true,
        placeholder = {
          Text("Masukkan teks watermark...", color = TextSecondary.copy(alpha = 0.6f))
        },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
          focusedTextColor = TextPrimary,
          unfocusedTextColor = TextPrimary,
          cursorColor = IosYellow,
          focusedBorderColor = IosYellow,
          unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
          focusedContainerColor = Color.White.copy(alpha = 0.08f),
          unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("watermark_text_input"),
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        textPresets.forEach { preset ->
          GlassChip(
            label = preset,
            selected = settings.watermarkText == preset,
            onClick = { onChangeText(preset) },
            testTag = "watermark_preset_${preset.replace(' ', '_')}",
          )
        }
      }

      // Style: Fluid Glass vs Minimal Text
      Text(
        text = "Gaya Watermark",
        color = TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WatermarkStyle.entries.forEach { style ->
          GlassChip(
            label = style.label,
            selected = settings.watermarkStyle == style,
            onClick = { onSelectStyle(style) },
            testTag = "watermark_style_${style.name}",
          )
        }
      }

      // Floating Position
      Text(
        text = "Posisi Mengambang",
        color = TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WatermarkPosition.entries.forEach { pos ->
          GlassChip(
            label = pos.label,
            selected = settings.watermarkPosition == pos,
            onClick = { onSelectPosition(pos) },
            testTag = "watermark_pos_${pos.name}",
          )
        }
      }

      // Fluid Glass transparency slider
      if (settings.watermarkStyle == WatermarkStyle.FLUID_GLASS) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Transparansi Kaca",
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "${(settings.watermarkGlassAlpha * 100f).roundToInt()}%",
            style = TabularNumericStyle.copy(color = IosYellow, fontSize = 13.sp),
          )
        }
        Slider(
          value = settings.watermarkGlassAlpha,
          onValueChange = onChangeGlassAlpha,
          valueRange = 0.2f..0.85f,
          colors = SliderDefaults.colors(
            thumbColor = IosYellow,
            activeTrackColor = IosYellow,
            inactiveTrackColor = Color.White.copy(alpha = 0.2f),
          ),
          modifier = Modifier.testTag("watermark_alpha_slider"),
        )
      }

      // Metadata badges
      WatermarkToggleRow(
        title = "Badge Lensa & Zoom",
        subtitle = "Tampilkan angka zoom aktif (mis. 0.5x, 0.6x, 1x)",
        checked = settings.watermarkShowLensBadge,
        onCheckedChange = onToggleLensBadge,
        testTag = "watermark_lens_badge_switch",
      )
      WatermarkToggleRow(
        title = "Waktu Pengambilan",
        subtitle = "Sertakan tanggal & jam di kapsul watermark",
        checked = settings.watermarkShowTimestamp,
        onCheckedChange = onToggleTimestamp,
        testTag = "watermark_timestamp_switch",
      )

      Spacer(modifier = Modifier.height(6.dp))
    }
  }
}

@Composable
private fun WatermarkToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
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
      modifier = Modifier.testTag(testTag),
    )
  }
}
