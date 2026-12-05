package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.camera.CameraUiState
import com.example.camera.CameraViewModel
import com.example.media.GalleryScreen
import com.example.settings.CameraMode
import com.example.settings.EisMode
import com.example.settings.FilterPreset
import com.example.settings.FlashModeOption
import com.example.settings.SmoothPreferencesSheet
import com.example.ui.components.AspectRatioMask
import com.example.ui.components.CountdownOverlay
import com.example.ui.components.FloatingFluidWatermarkOverlay
import com.example.ui.components.FocusExposureOverlay
import com.example.ui.components.HorizonLevelOverlay
import com.example.ui.components.LiveHistogramOverlay
import com.example.ui.components.LivePulsingBadge
import com.example.ui.components.MacroIndicatorBadge
import com.example.ui.components.ModeSelector
import com.example.ui.components.RuleOfThirdsGrid
import com.example.ui.components.ShutterButton
import com.example.ui.components.ZoomDial
import com.example.ui.components.ZoomSelector
import com.example.ui.glass.GlassButton
import com.example.ui.glass.GlassPill
import com.example.ui.glass.GlassSurface
import com.example.ui.icons.SfFlashIcon
import com.example.ui.icons.SfFlipCameraIcon
import com.example.ui.icons.SfLivePhotoIcon
import com.example.ui.theme.GlassSpecularTop
import com.example.ui.theme.IosRed
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.HapticFeedbackHelper
import java.util.Locale

@Composable
fun CameraScreen(
  viewModel: CameraViewModel,
  state: CameraUiState,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED,
    )
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { grants ->
    hasCameraPermission = grants[Manifest.permission.CAMERA] == true
  }

  LaunchedEffect(Unit) {
    if (!hasCameraPermission) {
      permissionLauncher.launch(
        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
      )
    }
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
          ) == PackageManager.PERMISSION_GRANTED
          viewModel.onResumeSensors()
        }
        Lifecycle.Event.ON_PAUSE -> viewModel.onPauseSensors()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  if (!hasCameraPermission) {
    PermissionRequiredView(
      onRequest = {
        permissionLauncher.launch(
          arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
        )
      },
      onOpenSettings = {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
          data = Uri.fromParts("package", context.packageName, null)
        }
        context.startActivity(intent)
      },
    )
    return
  }

  if (state.isGalleryOpen) {
    GalleryScreen(
      items = state.galleryItems,
      onExtractLiveMp4 = viewModel::extractLiveVideoFile,
      onBuildLongExposure = viewModel::buildLongExposureBitmap,
      onShare = viewModel::shareMedia,
      onDelete = viewModel::deleteMedia,
      onClose = { viewModel.setGalleryOpen(false) },
    )
    return
  }

  CameraViewfinderContent(viewModel = viewModel, state = state)
}

@Composable
private fun CameraViewfinderContent(
  viewModel: CameraViewModel,
  state: CameraUiState,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  val view = LocalView.current
  val haptic = remember { HapticFeedbackHelper() }

  var viewfinderSize by remember { mutableStateOf(IntSize.Zero) }
  var previewView by remember { mutableStateOf<PreviewView?>(null) }
  var flipRotation by remember { mutableFloatStateOf(0f) }

  val animatedFlipDeg by animateFloatAsState(
    targetValue = flipRotation,
    animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
    label = "flip_rotation",
  )

  val crossfadeBlur by animateDpAsState(
    targetValue = if (state.isLensCrossfading || state.isSwitchingCamera) 16.dp else 0.dp,
    animationSpec = tween(140),
    label = "lens_crossfade_blur",
  )

  val smoothFrameScale = if (state.isRecording && state.settings.smoothFrameGyro) 1.035f else 1.0f
  val smoothOffsetX = if (state.isRecording && state.settings.smoothFrameGyro) state.telemetry.smoothOffsetX else 0f
  val smoothOffsetY = if (state.isRecording && state.settings.smoothFrameGyro) state.telemetry.smoothOffsetY else 0f

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(SoftCamBlack)
      .onSizeChanged { viewfinderSize = it },
  ) {
    // Full-bleed CameraX PreviewView with Smooth Frame & crossfade blur
    AndroidView(
      factory = { ctx ->
        PreviewView(ctx).apply {
          implementationMode = PreviewView.ImplementationMode.PERFORMANCE
          scaleType = PreviewView.ScaleType.FILL_CENTER
          previewView = this
          viewModel.bindCamera(lifecycleOwner, this)
        }
      },
      modifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
          scaleX = smoothFrameScale
          scaleY = smoothFrameScale
          translationX = smoothOffsetX
          translationY = smoothOffsetY
        }
        .then(if (crossfadeBlur > 0.5.dp) Modifier.blur(crossfadeBlur) else Modifier),
    )

    // Subtle preview filter tint overlay for non-Original presets
    val filterOverlayColor = when (state.settings.filterPreset) {
      FilterPreset.ORIGINAL -> Color.Transparent
      FilterPreset.VIVID -> Color(0x10FFD60A)
      FilterPreset.WARM_GLASS -> Color(0x18FF9F0A)
      FilterPreset.MONO -> Color(0x288E8E93)
      FilterPreset.NOIR -> Color(0x36000000)
    }
    if (filterOverlayColor != Color.Transparent) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(filterOverlayColor),
      )
    }

    // Gesture surface over viewfinder: pinch-to-zoom, tap-to-focus, long-press AE/AF lock, swipe modes
    Box(
      modifier = Modifier
        .fillMaxSize()
        .pointerInput(state.zoomRatio, state.capabilities.ultraWideMinZoom, state.capabilities.maxZoomRatio) {
          detectTransformGestures { _, _, zoomChange, _ ->
            if (zoomChange != 1f) {
              val next = (state.zoomRatio * zoomChange).coerceIn(
                state.capabilities.ultraWideMinZoom,
                state.capabilities.maxZoomRatio,
              )
              viewModel.setZoomContinuous(next)
            }
          }
        }
        .pointerInput(viewfinderSize) {
          detectTapGestures(
            onTap = { offset ->
              if (viewfinderSize.width > 0 && viewfinderSize.height > 0) {
                viewModel.onTapToFocus(
                  normX = offset.x / viewfinderSize.width,
                  normY = offset.y / viewfinderSize.height,
                  lockAeAf = false,
                )
              }
            },
            onLongPress = { offset ->
              if (viewfinderSize.width > 0 && viewfinderSize.height > 0) {
                haptic.heavyLock(view)
                viewModel.onTapToFocus(
                  normX = offset.x / viewfinderSize.width,
                  normY = offset.y / viewfinderSize.height,
                  lockAeAf = true,
                )
              }
            },
          )
        }
        .pointerInput(state.mode) {
          var dragX = 0f
          detectHorizontalDragGestures(
            onDragEnd = { dragX = 0f },
            onDragCancel = { dragX = 0f },
          ) { _, dragAmount ->
            dragX += dragAmount
            val modes = CameraMode.entries
            val idx = modes.indexOf(state.mode)
            if (dragX > 120f && idx > 0) {
              dragX = 0f
              haptic.tick(view)
              viewModel.switchMode(modes[idx - 1])
            } else if (dragX < -120f && idx < modes.lastIndex) {
              dragX = 0f
              haptic.tick(view)
              viewModel.switchMode(modes[idx + 1])
            }
          }
        },
    )

    // Aspect ratio mask, 3x3 grid, focus reticle & exposure slider
    AspectRatioMask(aspectRatio = state.settings.aspectRatio)
    RuleOfThirdsGrid(visible = state.settings.showGrid)
    FocusExposureOverlay(
      reticle = state.focusReticle,
      evIndex = state.proControls.evIndex,
      evRange = state.capabilities.exposureCompRange,
      onExposureChange = viewModel::onExposureSliderChanged,
    )

    // Capture flash feedback
    if (state.captureFlashOverlay) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.45f)),
      )
    }

    // Horizon Level centered
    HorizonLevelOverlay(
      visible = state.settings.showHorizonLevel,
      rollDegrees = state.telemetry.horizonRollDeg,
      modifier = Modifier.align(Alignment.Center),
    )

    // Live Histogram
    LiveHistogramOverlay(
      visible = state.settings.showHistogram,
      bins = state.histogramBins,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .statusBarsPadding()
        .padding(top = 68.dp, end = 16.dp),
    )

    // Floating customizable Fluid Glass Watermark preview (tappable to customize)
    FloatingFluidWatermarkOverlay(
      settings = state.settings,
      zoomRatio = state.zoomRatio,
      onTapWatermark = {
        haptic.tick(view)
        viewModel.setWatermarkSheetOpen(true)
      },
    )

    // Countdown overlay
    CountdownOverlay(remainingSeconds = state.countdownRemaining)

    // TOP FLOATING GLASS PILL (auto-hides after 4s idle)
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(top = 10.dp)
        .align(Alignment.TopCenter),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      GlassPill(
        visible = state.isTopPillVisible,
        tintAlpha = 0.36f,
        horizontalPadding = 12.dp,
        verticalPadding = 6.dp,
        modifier = Modifier
          .widthIn(max = 560.dp)
          .padding(horizontal = 14.dp)
          .testTag("top_status_pill"),
      ) {
        // Left: Flash mode
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .clip(CircleShape)
            .testTag("flash_button")
            .clickable {
              haptic.tick(view)
              viewModel.cycleFlash()
            },
          contentAlignment = Alignment.Center,
        ) {
          SfFlashIcon(
            mode = state.flashMode,
            tint = if (state.flashMode == FlashModeOption.ON) IosYellow else TextPrimary,
            size = 20.dp,
          )
        }

        // Center: Live Photo toggle, EIS pill, Recording Timer, Smoothcam shortcut
        if (state.isRecording) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .background(IosRed)
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Box(
              modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(TextPrimary),
            )
            Text(
              text = formatDurationMs(state.recordingDurationMs),
              style = TabularNumericStyle.copy(fontSize = 12.sp, color = TextPrimary),
            )
          }
        } else {
          if (state.mode == CameraMode.FOTO) {
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(36.dp)
                .clip(CircleShape)
                .testTag("live_photo_button")
                .clickable {
                  haptic.tick(view)
                  viewModel.toggleLivePhoto()
                },
              contentAlignment = Alignment.Center,
            ) {
              SfLivePhotoIcon(
                active = state.settings.livePhotoEnabled,
                tint = if (state.settings.livePhotoEnabled) IosYellow else TextSecondary,
                size = 20.dp,
              )
            }
          }

          if (state.settings.eisMode != EisMode.OFF && state.capabilities.supportsEis) {
            Box(
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .clickable { viewModel.setSmoothSheetOpen(true) }
                .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
              Text(
                text = if (state.settings.eisMode == EisMode.CINEMATIC) "EIS+" else "EIS",
                color = IosYellow,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }

        // Smoothcam shortcut icon
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .clip(CircleShape)
            .testTag("smooth_shortcut_button")
            .clickable {
              haptic.tick(view)
              viewModel.setSmoothSheetOpen(true)
            },
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = stringResource(R.string.cd_smooth_preferences),
            tint = TextPrimary,
            modifier = Modifier.size(19.dp),
          )
        }

        // Right: Chevron quick settings toggle
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(36.dp)
            .clip(CircleShape)
            .testTag("quick_settings_chevron")
            .clickable {
              haptic.tick(view)
              viewModel.toggleQuickSettings()
            },
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (state.isQuickSettingsOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = stringResource(R.string.cd_quick_settings),
            tint = TextPrimary,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      // Live Photo pulsing indicator
      LivePulsingBadge(visible = state.isLiveBadgePulsing)

      // Quick Settings top-down glass panel
      QuickSettingsPanel(
        visible = state.isQuickSettingsOpen,
        settings = state.settings,
        onSelectAspect = viewModel::setAspectRatio,
        onSelectTimer = viewModel::setTimerSeconds,
        onSelectFilter = viewModel::setFilterPreset,
        onToggleGrid = { viewModel.setShowGrid(!state.settings.showGrid) },
        onToggleHorizon = { viewModel.setShowHorizon(!state.settings.showHorizonLevel) },
        onToggleHistogram = { viewModel.setShowHistogram(!state.settings.showHistogram) },
        onToggleHdr = { viewModel.setHdrEnabled(!state.settings.hdrEnabled) },
        onSelectFormat = viewModel::setPhotoFormat,
        onSelectUltraWideMode = viewModel::setUltraWideMode,
        onOpenWatermarkSettings = { viewModel.setWatermarkSheetOpen(true) },
        onOpenSmoothPreferences = { viewModel.setSmoothSheetOpen(true) },
      )

      // Toast / Error glass pill
      AnimatedVisibility(
        visible = state.toastMessage != null,
        enter = fadeIn(),
        exit = fadeOut(),
      ) {
        GlassSurface(
          shape = RoundedCornerShape(999.dp),
          tintAlpha = 0.56f,
          modifier = Modifier
            .padding(horizontal = 24.dp)
            .clickable { viewModel.dismissToast() },
        ) {
          Text(
            text = state.toastMessage.orEmpty(),
            color = TextPrimary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
          )
        }
      }
    }

    // BOTTOM FLOATING CONTROLS (Zoom Selector + Dial + Shutter Row + Mode Selector)
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(bottom = 14.dp)
        .align(Alignment.BottomCenter)
        .widthIn(max = 560.dp)
        .pointerInput(Unit) {
          var dragY = 0f
          detectVerticalDragGestures(
            onDragEnd = { dragY = 0f },
            onDragCancel = { dragY = 0f },
          ) { _, dragAmount ->
            dragY += dragAmount
            if (dragY < -70f) {
              dragY = 0f
              haptic.tick(view)
              viewModel.setProSheetOpen(true)
            }
          }
        },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      MacroIndicatorBadge(visible = state.isMacroActive)

      ZoomDial(
        visible = state.isZoomDialOpen,
        currentZoom = state.zoomRatio,
        minZoom = state.capabilities.ultraWideMinZoom,
        maxZoom = state.capabilities.maxZoomRatio,
        zoomStops = state.capabilities.availableZoomStops,
        onZoomChange = viewModel::setZoomContinuous,
        onDismiss = { viewModel.setZoomDialOpen(false) },
      )

      if (!state.isZoomDialOpen) {
        ZoomSelector(
          zoomStops = state.capabilities.availableZoomStops,
          currentZoom = state.zoomRatio,
          minZoom = state.capabilities.ultraWideMinZoom,
          maxZoom = state.capabilities.maxZoomRatio,
          onSelectStop = viewModel::selectZoomStop,
          onOpenDial = { viewModel.setZoomDialOpen(true) },
          onContinuousDragZoom = viewModel::setZoomContinuous,
          onCloseDial = { viewModel.setZoomDialOpen(false) },
        )
      }

      // Main Shutter Row: Gallery Thumb | Shutter | Flip Camera
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 28.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Gallery thumbnail
        val latestMedia = state.galleryItems.firstOrNull()
        GlassButton(
          onClick = { viewModel.setGalleryOpen(true) },
          size = 52.dp,
          modifier = Modifier.testTag("gallery_thumb_button"),
        ) {
          if (latestMedia != null) {
            AsyncImage(
              model = latestMedia.uri,
              contentDescription = stringResource(R.string.cd_gallery_thumb),
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
                .clip(CircleShape),
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.PhotoLibrary,
              contentDescription = stringResource(R.string.cd_gallery_thumb),
              tint = TextPrimary,
              modifier = Modifier.size(22.dp),
            )
          }
        }

        ShutterButton(
          mode = state.mode,
          isRecording = state.isRecording,
          isCapturing = state.isCapturing || state.isCapturingPano,
          panoProgress = state.panoProgress,
          onClick = viewModel::onShutterPressed,
        )

        // Flip Camera button with 180 deg spring rotation
        GlassButton(
          onClick = {
            flipRotation += 180f
            viewModel.switchCameraFacing()
          },
          size = 52.dp,
          modifier = Modifier.testTag("switch_camera_button"),
        ) {
          SfFlipCameraIcon(
            tint = TextPrimary,
            size = 24.dp,
            modifier = Modifier.graphicsLayer { rotationZ = animatedFlipDeg },
          )
        }
      }

      // Pro swipe-up subtle handle + ModeSelector
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = if (state.proControls.enabled) "PRO AKTIF" else "▲ PRO",
          color = if (state.proControls.enabled) IosYellow else TextSecondary,
          fontSize = 10.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .testTag("pro_controls_pill")
            .clickable { viewModel.setProSheetOpen(true) }
            .padding(horizontal = 10.dp, vertical = 3.dp),
        )
      }

      ModeSelector(
        selectedMode = state.mode,
        onSelectMode = viewModel::switchMode,
      )
    }

    // Bottom sheets: Smoothcam Preferences & Pro Controls
    if (state.isSmoothSheetOpen) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.45f))
          .clickable { viewModel.setSmoothSheetOpen(false) },
        contentAlignment = Alignment.BottomCenter,
      ) {
        SmoothPreferencesSheet(
          settings = state.settings,
          capabilities = state.capabilities,
          onSelectPreset = viewModel::applySmoothPreset,
          onSelectZoomSpeed = viewModel::setSmoothZoomSpeed,
          onChangeFocusDuration = viewModel::setSmoothFocusDuration,
          onToggleExposureRamp = viewModel::setSmoothExposureRamp,
          onToggleFrameGyro = viewModel::setSmoothFrameGyro,
          onSelectUiQuality = viewModel::setSmoothUiQuality,
          onSelectFps = viewModel::setTargetFps,
          onSelectEisMode = viewModel::setEisMode,
          onDismiss = { viewModel.setSmoothSheetOpen(false) },
          modifier = Modifier.clickable(enabled = false) {},
        )
      }
    }

    if (state.isProSheetOpen) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.45f))
          .clickable { viewModel.setProSheetOpen(false) },
        contentAlignment = Alignment.BottomCenter,
      ) {
        ProControlsSheet(
          pro = state.proControls,
          capabilities = state.capabilities,
          onUpdate = viewModel::updateProControls,
          onDismiss = { viewModel.setProSheetOpen(false) },
          modifier = Modifier.clickable(enabled = false) {},
        )
      }
    }

    if (state.isWatermarkSheetOpen) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.45f))
          .clickable { viewModel.setWatermarkSheetOpen(false) },
        contentAlignment = Alignment.BottomCenter,
      ) {
        WatermarkSettingsSheet(
          settings = state.settings,
          currentZoom = state.zoomRatio,
          onToggleEnabled = viewModel::setWatermarkEnabled,
          onSelectStyle = viewModel::setWatermarkStyle,
          onChangeText = viewModel::setWatermarkText,
          onSelectPosition = viewModel::setWatermarkPosition,
          onToggleLensBadge = viewModel::setWatermarkShowLensBadge,
          onToggleTimestamp = viewModel::setWatermarkShowTimestamp,
          onChangeGlassAlpha = viewModel::setWatermarkGlassAlpha,
          onDismiss = { viewModel.setWatermarkSheetOpen(false) },
          modifier = Modifier.clickable(enabled = false) {},
        )
      }
    }
  }
}

@Composable
private fun PermissionRequiredView(
  onRequest: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(SoftCamBlack)
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    GlassSurface(
      shape = RoundedCornerShape(28.dp),
      tintAlpha = 0.48f,
    ) {
      Column(
        modifier = Modifier
          .padding(24.dp)
          .widthIn(max = 400.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        SfLivePhotoIcon(active = true, tint = IosYellow, size = 44.dp)
        Text(
          text = stringResource(R.string.permission_camera_title),
          color = TextPrimary,
          fontSize = 19.sp,
          fontWeight = FontWeight.SemiBold,
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.permission_camera_desc),
          color = TextSecondary,
          fontSize = 14.sp,
          textAlign = TextAlign.Center,
        )
        Text(
          text = stringResource(R.string.permission_audio_desc),
          color = TextSecondary.copy(alpha = 0.75f),
          fontSize = 12.sp,
          textAlign = TextAlign.Center,
        )
        Button(
          onClick = onRequest,
          colors = ButtonDefaults.buttonColors(containerColor = IosYellow, contentColor = SoftCamBlack),
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
        ) {
          Text(stringResource(R.string.permission_grant_button), fontWeight = FontWeight.SemiBold)
        }
        Text(
          text = stringResource(R.string.permission_settings_button),
          color = IosYellow,
          fontSize = 13.sp,
          modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable { onOpenSettings() }
            .padding(10.dp),
        )
      }
    }
  }
}

private fun formatDurationMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  val mins = totalSec / 60L
  val secs = totalSec % 60L
  return String.format(Locale.US, "%02d:%02d", mins, secs)
}
