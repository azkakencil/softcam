package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.settings.AspectRatioOption
import com.example.settings.FilterPreset
import com.example.settings.GlassChip
import com.example.settings.PhotoFormat
import com.example.settings.SmoothSettingsState
import com.example.settings.UltraWideMode
import com.example.ui.glass.GlassSurface
import com.example.ui.theme.IosYellow
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickSettingsPanel(
  visible: Boolean,
  settings: SmoothSettingsState,
  onSelectAspect: (AspectRatioOption) -> Unit,
  onSelectTimer: (Int) -> Unit,
  onSelectFilter: (FilterPreset) -> Unit,
  onToggleGrid: () -> Unit,
  onToggleHorizon: () -> Unit,
  onToggleHistogram: () -> Unit,
  onToggleHdr: () -> Unit,
  onSelectFormat: (PhotoFormat) -> Unit,
  onSelectUltraWideMode: (UltraWideMode) -> Unit,
  onOpenWatermarkSettings: () -> Unit,
  onOpenSmoothPreferences: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + slideInVertically { -it / 3 },
    exit = fadeOut() + slideOutVertically { -it / 3 },
    modifier = modifier,
  ) {
    GlassSurface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp)
        .testTag("quick_settings_panel"),
      shape = RoundedCornerShape(26.dp),
      tintAlpha = 0.56f,
      blurRadius = 22.dp,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Pengaturan Cepat",
            color = TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
          )
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Watermark ▸",
              color = if (settings.watermarkEnabled) IosYellow else TextSecondary,
              fontSize = 12.5.sp,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .testTag("open_watermark_settings_button")
                .clickable { onOpenWatermarkSettings() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Text(
              text = "SoftCam ▸",
              color = IosYellow,
              fontSize = 12.5.sp,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .testTag("open_smooth_prefs_button")
                .clickable { onOpenSmoothPreferences() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }

        // Aspect Ratio & Timer
        Text("Rasio & Timer", color = TextSecondary, fontSize = 11.sp)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AspectRatioOption.entries.forEach { ratio ->
            GlassChip(
              label = ratio.label,
              selected = settings.aspectRatio == ratio,
              onClick = { onSelectAspect(ratio) },
            )
          }
          listOf(0, 3, 5, 10).forEach { sec ->
            GlassChip(
              label = if (sec == 0) "Timer Off" else "${sec}d",
              selected = settings.timerSeconds == sec,
              onClick = { onSelectTimer(sec) },
            )
          }
        }

        // Visual Filters
        Text("Filter Warna", color = TextSecondary, fontSize = 11.sp)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterPreset.entries.forEach { filter ->
            GlassChip(
              label = filter.label,
              selected = settings.filterPreset == filter,
              onClick = { onSelectFilter(filter) },
            )
          }
        }

        // Assistants & Format
        Text("Bantuan & Format", color = TextSecondary, fontSize = 11.sp)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          GlassChip(label = "Grid 3×3", selected = settings.showGrid, onClick = onToggleGrid)
          GlassChip(label = "Horizon", selected = settings.showHorizonLevel, onClick = onToggleHorizon)
          GlassChip(label = "Histogram", selected = settings.showHistogram, onClick = onToggleHistogram)
          GlassChip(label = "HDR", selected = settings.hdrEnabled, onClick = onToggleHdr)
          PhotoFormat.entries.forEach { fmt ->
            GlassChip(
              label = fmt.label,
              selected = settings.photoFormat == fmt,
              onClick = { onSelectFormat(fmt) },
            )
          }
        }

        // Ultra-Wide Zoom Option (0.5x / 0.6x)
        Text("Lensa Ultra-Wide", color = TextSecondary, fontSize = 11.sp)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          UltraWideMode.entries.forEach { uw ->
            GlassChip(
              label = uw.label,
              selected = settings.ultraWideMode == uw,
              onClick = { onSelectUltraWideMode(uw) },
              testTag = "uw_mode_${uw.name}",
            )
          }
        }
      }
    }
  }
}
