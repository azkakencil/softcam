package com.example.camera

import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.media.LivePhotoEngine
import com.example.media.MediaRepository
import com.example.media.SoftCamMediaItem
import com.example.settings.AspectRatioOption
import com.example.settings.CameraMode
import com.example.settings.EisMode
import com.example.settings.FilterPreset
import com.example.settings.FlashModeOption
import com.example.settings.PhotoFormat
import com.example.settings.SmoothPreferencesRepository
import com.example.settings.SmoothPreset
import com.example.settings.SmoothSettingsState
import com.example.settings.SmoothUiQuality
import com.example.settings.SmoothZoomSpeed
import com.example.settings.UltraWideMode
import com.example.settings.WatermarkPosition
import com.example.settings.WatermarkStyle
import com.example.util.FramePerformanceMonitor
import com.example.util.MotionSensorManager
import com.example.util.MotionTelemetry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FocusReticleState(
  val normX: Float,
  val normY: Float,
  val locked: Boolean = false,
  val visible: Boolean = true,
)

data class CameraUiState(
  val settings: SmoothSettingsState = SmoothSettingsState(),
  val capabilities: CameraHardwareCapabilities = CameraHardwareCapabilities(),
  val mode: CameraMode = CameraMode.FOTO,
  val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
  val flashMode: FlashModeOption = FlashModeOption.AUTO,
  val zoomRatio: Float = 1.0f,
  val isZoomDialOpen: Boolean = false,
  val isLensCrossfading: Boolean = false,
  val isSwitchingCamera: Boolean = false,
  val isTopPillVisible: Boolean = true,
  val isQuickSettingsOpen: Boolean = false,
  val isSmoothSheetOpen: Boolean = false,
  val isProSheetOpen: Boolean = false,
  val isWatermarkSheetOpen: Boolean = false,
  val isGalleryOpen: Boolean = false,
  val proControls: ProControlsState = ProControlsState(),
  val focusReticle: FocusReticleState? = null,
  val countdownRemaining: Int = 0,
  val isCapturing: Boolean = false,
  val isLiveBadgePulsing: Boolean = false,
  val isRecording: Boolean = false,
  val recordingDurationMs: Long = 0L,
  val isMacroActive: Boolean = false,
  val panoProgress: Float = 0f,
  val isCapturingPano: Boolean = false,
  val histogramBins: List<Float> = List(32) { 0f },
  val telemetry: MotionTelemetry = MotionTelemetry(),
  val galleryItems: List<SoftCamMediaItem> = emptyList(),
  val toastMessage: String? = null,
  val degradedGlassByPerf: Boolean = false,
  val captureFlashOverlay: Boolean = false,
)

@HiltViewModel
class CameraViewModel @Inject constructor(
  private val cameraController: CameraController,
  private val preferences: SmoothPreferencesRepository,
  private val mediaRepository: MediaRepository,
  private val livePhotoEngine: LivePhotoEngine,
  private val motionSensorManager: MotionSensorManager,
  private val framePerfMonitor: FramePerformanceMonitor,
) : ViewModel() {

  private val modeFlow = MutableStateFlow(CameraMode.FOTO)
  private val lensFacingFlow = MutableStateFlow(CameraSelector.LENS_FACING_BACK)
  private val flashModeFlow = MutableStateFlow(FlashModeOption.AUTO)
  private val zoomDialOpenFlow = MutableStateFlow(false)
  private val lensCrossfadeFlow = MutableStateFlow(false)
  private val switchingCameraFlow = MutableStateFlow(false)
  private val topPillVisibleFlow = MutableStateFlow(true)
  private val quickSettingsOpenFlow = MutableStateFlow(false)
  private val smoothSheetOpenFlow = MutableStateFlow(false)
  private val proSheetOpenFlow = MutableStateFlow(false)
  private val watermarkSheetOpenFlow = MutableStateFlow(false)
  private val galleryOpenFlow = MutableStateFlow(false)
  private val proControlsFlow = MutableStateFlow(ProControlsState())
  private val focusReticleFlow = MutableStateFlow<FocusReticleState?>(null)
  private val countdownFlow = MutableStateFlow(0)
  private val capturingFlow = MutableStateFlow(false)
  private val panoCapturingFlow = MutableStateFlow(false)
  private val toastFlow = MutableStateFlow<String?>(null)
  private val captureFlashFlow = MutableStateFlow(false)

  private var idleHideJob: Job? = null
  private var reticleHideJob: Job? = null
  private var toastJob: Job? = null

  private var lastLifecycleOwner: LifecycleOwner? = null
  private var lastPreviewView: PreviewView? = null

  val uiState: StateFlow<CameraUiState> = combine(
    preferences.settingsFlow,
    cameraController.capabilities,
    modeFlow,
    lensFacingFlow,
    flashModeFlow,
    cameraController.currentZoom,
    zoomDialOpenFlow,
    lensCrossfadeFlow,
    switchingCameraFlow,
    topPillVisibleFlow,
    quickSettingsOpenFlow,
    smoothSheetOpenFlow,
    proSheetOpenFlow,
    watermarkSheetOpenFlow,
    galleryOpenFlow,
    proControlsFlow,
    focusReticleFlow,
    countdownFlow,
    capturingFlow,
    livePhotoEngine.isCapturingLive,
    cameraController.isRecording,
    cameraController.recordingDurationMs,
    cameraController.macroActive,
    panoCapturingFlow,
    cameraController.histogramBins,
    motionSensorManager.telemetry,
    mediaRepository.galleryItemsFlow,
    toastFlow,
    cameraController.cameraError,
    framePerfMonitor.degradedGlass,
    captureFlashFlow,
  ) { values ->
    val settings = values[0] as SmoothSettingsState
    val caps = values[1] as CameraHardwareCapabilities
    val mode = values[2] as CameraMode
    val facing = values[3] as Int
    val flash = values[4] as FlashModeOption
    val zoom = values[5] as Float
    val dialOpen = values[6] as Boolean
    val crossfade = values[7] as Boolean
    val switching = values[8] as Boolean
    val topVisible = values[9] as Boolean
    val quickOpen = values[10] as Boolean
    val smoothOpen = values[11] as Boolean
    val proOpen = values[12] as Boolean
    val watermarkOpen = values[13] as Boolean
    val galleryOpen = values[14] as Boolean
    val pro = values[15] as ProControlsState
    val reticle = values[16] as FocusReticleState?
    val countdown = values[17] as Int
    val capturing = values[18] as Boolean
    val livePulsing = values[19] as Boolean
    val recording = values[20] as Boolean
    val recMs = values[21] as Long
    val macro = values[22] as Boolean
    val panoCap = values[23] as Boolean
    val hist = (values[24] as? List<*>)?.filterIsInstance<Float>().orEmpty()
    val telemetry = values[25] as MotionTelemetry
    val gallery = (values[26] as? List<*>)?.filterIsInstance<SoftCamMediaItem>().orEmpty()
    val toast = values[27] as String?
    val camError = values[28] as String?
    val perfDegraded = values[29] as Boolean
    val flashOverlay = values[30] as Boolean

    CameraUiState(
      settings = settings,
      capabilities = caps,
      mode = mode,
      lensFacing = facing,
      flashMode = flash,
      zoomRatio = zoom,
      isZoomDialOpen = dialOpen,
      isLensCrossfading = crossfade,
      isSwitchingCamera = switching,
      isTopPillVisible = topVisible || recording || quickOpen,
      isQuickSettingsOpen = quickOpen,
      isSmoothSheetOpen = smoothOpen,
      isProSheetOpen = proOpen,
      isWatermarkSheetOpen = watermarkOpen,
      isGalleryOpen = galleryOpen,
      proControls = pro,
      focusReticle = reticle,
      countdownRemaining = countdown,
      isCapturing = capturing,
      isLiveBadgePulsing = livePulsing,
      isRecording = recording,
      recordingDurationMs = recMs,
      isMacroActive = macro,
      panoProgress = telemetry.panoYawProgress,
      isCapturingPano = panoCap,
      histogramBins = hist,
      telemetry = telemetry,
      galleryItems = gallery,
      toastMessage = camError ?: toast,
      degradedGlassByPerf = perfDegraded,
      captureFlashOverlay = flashOverlay,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CameraUiState())

  init {
    resetIdleTimer()
  }

  fun onResumeSensors() {
    motionSensorManager.start()
    framePerfMonitor.start()
  }

  fun onPauseSensors() {
    motionSensorManager.stop()
    framePerfMonitor.stop()
  }

  fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
    lastLifecycleOwner = lifecycleOwner
    lastPreviewView = previewView
    viewModelScope.launch {
      val state = uiState.value
      cameraController.bindCamera(
        lifecycleOwner = lifecycleOwner,
        previewView = previewView,
        lensFacing = lensFacingFlow.value,
        mode = modeFlow.value,
        settings = state.settings,
        flashMode = flashModeFlow.value,
        proControls = proControlsFlow.value,
      )
    }
  }

  private fun rebindCurrent() {
    val lo = lastLifecycleOwner ?: return
    val pv = lastPreviewView ?: return
    bindCamera(lo, pv)
  }

  fun onUserInteraction() {
    topPillVisibleFlow.value = true
    resetIdleTimer()
  }

  private fun resetIdleTimer() {
    idleHideJob?.cancel()
    idleHideJob = viewModelScope.launch {
      delay(4000L)
      if (!quickSettingsOpenFlow.value && !cameraController.isRecording.value) {
        topPillVisibleFlow.value = false
      }
    }
  }

  fun showToast(message: String) {
    cameraController.clearError()
    toastFlow.value = message
    toastJob?.cancel()
    toastJob = viewModelScope.launch {
      delay(2800L)
      toastFlow.value = null
    }
  }

  fun dismissToast() {
    cameraController.clearError()
    toastFlow.value = null
  }

  fun cycleFlash() {
    onUserInteraction()
    val next = when (flashModeFlow.value) {
      FlashModeOption.AUTO -> FlashModeOption.ON
      FlashModeOption.ON -> FlashModeOption.OFF
      FlashModeOption.OFF -> FlashModeOption.AUTO
    }
    flashModeFlow.value = next
    cameraController.setFlashMode(next)
  }

  fun toggleLivePhoto() {
    onUserInteraction()
    viewModelScope.launch {
      val next = !uiState.value.settings.livePhotoEnabled
      preferences.updateLivePhotoEnabled(next)
      livePhotoEngine.setEnabled(next && modeFlow.value == CameraMode.FOTO)
      showToast(if (next) "Live Photo Aktif" else "Live Photo Nonaktif")
    }
  }

  fun switchMode(mode: CameraMode) {
    if (modeFlow.value == mode) return
    if (cameraController.isRecording.value) return
    onUserInteraction()
    modeFlow.value = mode
    if (mode == CameraMode.CINEMATIC) {
      viewModelScope.launch {
        preferences.updateEisMode(EisMode.CINEMATIC)
      }
    }
    rebindCurrent()
  }

  fun switchCameraFacing() {
    if (cameraController.isRecording.value) return
    onUserInteraction()
    val caps = uiState.value.capabilities
    val nextFacing = if (lensFacingFlow.value == CameraSelector.LENS_FACING_BACK) {
      if (!caps.hasFrontCamera) {
        showToast("Kamera depan tidak tersedia")
        return
      }
      CameraSelector.LENS_FACING_FRONT
    } else {
      CameraSelector.LENS_FACING_BACK
    }
    viewModelScope.launch {
      switchingCameraFlow.value = true
      lensFacingFlow.value = nextFacing
      rebindCurrent()
      delay(240L)
      switchingCameraFlow.value = false
    }
  }

  fun selectZoomStop(targetZoom: Float) {
    onUserInteraction()
    val duration = uiState.value.settings.zoomSpeed.durationMs
    cameraController.animateZoomTo(
      targetZoom = targetZoom,
      durationMs = duration,
      onLensCrossfade = { triggerLensCrossfade() },
    )
  }

  fun setZoomContinuous(zoom: Float) {
    onUserInteraction()
    cameraController.setZoomImmediate(zoom)
  }

  fun setZoomDialOpen(open: Boolean) {
    onUserInteraction()
    zoomDialOpenFlow.value = open
  }

  private fun triggerLensCrossfade() {
    viewModelScope.launch {
      lensCrossfadeFlow.value = true
      delay(150L)
      lensCrossfadeFlow.value = false
    }
  }

  fun onTapToFocus(normX: Float, normY: Float, lockAeAf: Boolean) {
    onUserInteraction()
    focusReticleFlow.value = FocusReticleState(normX, normY, locked = lockAeAf, visible = true)
    cameraController.focusAt(
      normX = normX,
      normY = normY,
      lockAeAf = lockAeAf,
      focusDurationMs = uiState.value.settings.focusDurationMs,
    )
    reticleHideJob?.cancel()
    if (!lockAeAf) {
      reticleHideJob = viewModelScope.launch {
        delay(3500L)
        focusReticleFlow.value = null
      }
    }
  }

  fun onExposureSliderChanged(evIndex: Int) {
    onUserInteraction()
    proControlsFlow.value = proControlsFlow.value.copy(evIndex = evIndex)
    cameraController.setExposureCompensation(
      targetIndex = evIndex,
      smoothRamp = uiState.value.settings.smoothExposureRamp,
    )
  }

  fun onShutterPressed() {
    onUserInteraction()
    val state = uiState.value
    when (state.mode) {
      CameraMode.VIDEO, CameraMode.CINEMATIC -> {
        cameraController.toggleVideoRecording {
          showToast("Video disimpan ke DCIM/SoftCam")
        }
      }
      CameraMode.PANO -> {
        if (panoCapturingFlow.value) return
        viewModelScope.launch {
          panoCapturingFlow.value = true
          motionSensorManager.resetPanoTracking(true)
          showToast("Geser kamera perlahan ke kanan untuk Panorama")
          val uri = cameraController.capturePanoramaFramesAndStitch(
            frameCount = 4,
            settings = state.settings,
          ) {}
          motionSensorManager.resetPanoTracking(false)
          panoCapturingFlow.value = false
          if (uri != null) showToast("Panorama disimpan ke DCIM/SoftCam")
        }
      }
      CameraMode.FOTO, CameraMode.POTRET -> {
        if (capturingFlow.value || countdownFlow.value > 0) return
        viewModelScope.launch {
          val timer = state.settings.timerSeconds
          if (timer > 0) {
            for (sec in timer downTo 1) {
              countdownFlow.value = sec
              delay(1000L)
            }
            countdownFlow.value = 0
          }
          capturingFlow.value = true
          captureFlashFlow.value = true
          delay(90L)
          captureFlashFlow.value = false
          val uri = cameraController.capturePhoto(state.mode, state.settings)
          capturingFlow.value = false
          if (uri != null && state.mode == CameraMode.POTRET) {
            showToast("Potret disimpan ke DCIM/SoftCam")
          }
        }
      }
    }
  }

  fun toggleQuickSettings() {
    onUserInteraction()
    quickSettingsOpenFlow.value = !quickSettingsOpenFlow.value
    if (quickSettingsOpenFlow.value) {
      smoothSheetOpenFlow.value = false
      proSheetOpenFlow.value = false
      watermarkSheetOpenFlow.value = false
    }
  }

  fun setQuickSettingsOpen(open: Boolean) {
    quickSettingsOpenFlow.value = open
  }

  fun setSmoothSheetOpen(open: Boolean) {
    onUserInteraction()
    smoothSheetOpenFlow.value = open
    if (open) {
      quickSettingsOpenFlow.value = false
      proSheetOpenFlow.value = false
      watermarkSheetOpenFlow.value = false
    }
  }

  fun setProSheetOpen(open: Boolean) {
    onUserInteraction()
    proSheetOpenFlow.value = open
    if (open) {
      quickSettingsOpenFlow.value = false
      smoothSheetOpenFlow.value = false
      watermarkSheetOpenFlow.value = false
    }
  }

  fun setWatermarkSheetOpen(open: Boolean) {
    onUserInteraction()
    watermarkSheetOpenFlow.value = open
    if (open) {
      quickSettingsOpenFlow.value = false
      smoothSheetOpenFlow.value = false
      proSheetOpenFlow.value = false
    }
  }

  fun setGalleryOpen(open: Boolean) {
    galleryOpenFlow.value = open
  }

  // Quick Settings updates
  fun setAspectRatio(option: AspectRatioOption) {
    viewModelScope.launch {
      preferences.updateAspectRatio(option)
      rebindCurrent()
    }
  }

  fun setTimerSeconds(seconds: Int) {
    viewModelScope.launch { preferences.updateTimerSeconds(seconds) }
  }

  fun setFilterPreset(preset: FilterPreset) {
    viewModelScope.launch { preferences.updateFilterPreset(preset) }
  }

  fun setShowGrid(show: Boolean) {
    viewModelScope.launch { preferences.updateShowGrid(show) }
  }

  fun setShowHorizon(show: Boolean) {
    viewModelScope.launch { preferences.updateShowHorizon(show) }
  }

  fun setShowHistogram(show: Boolean) {
    viewModelScope.launch {
      preferences.updateShowHistogram(show)
      rebindCurrent()
    }
  }

  fun setHdrEnabled(enabled: Boolean) {
    viewModelScope.launch {
      preferences.updateHdrEnabled(enabled)
      rebindCurrent()
    }
  }

  fun setPhotoFormat(format: PhotoFormat) {
    viewModelScope.launch { preferences.updatePhotoFormat(format) }
  }

  fun setEisMode(mode: EisMode) {
    if (!uiState.value.capabilities.supportsEis && mode != EisMode.OFF) {
      showToast("EIS tidak didukung oleh hardware kamera ini")
      return
    }
    viewModelScope.launch {
      preferences.updateEisMode(mode)
      rebindCurrent()
    }
  }

  // Smooth Preferences updates
  fun applySmoothPreset(preset: SmoothPreset) {
    viewModelScope.launch {
      preferences.applyPreset(preset)
      rebindCurrent()
    }
  }

  fun setSmoothZoomSpeed(speed: SmoothZoomSpeed) {
    viewModelScope.launch { preferences.updateZoomSpeed(speed) }
  }

  fun setSmoothFocusDuration(ms: Int) {
    viewModelScope.launch { preferences.updateFocusDurationMs(ms) }
  }

  fun setSmoothExposureRamp(enabled: Boolean) {
    viewModelScope.launch { preferences.updateSmoothExposureRamp(enabled) }
  }

  fun setSmoothFrameGyro(enabled: Boolean) {
    viewModelScope.launch { preferences.updateSmoothFrameGyro(enabled) }
  }

  fun setSmoothUiQuality(quality: SmoothUiQuality) {
    viewModelScope.launch { preferences.updateSmoothUiQuality(quality) }
  }

  fun setTargetFps(fps: Int) {
    val caps = uiState.value.capabilities
    if (fps >= 120 && caps.supportedHighSpeedFps.isEmpty()) {
      showToast("Slow motion ${fps}fps tidak didukung perangkat ini")
      return
    }
    viewModelScope.launch {
      preferences.updateTargetFps(fps)
      rebindCurrent()
    }
  }

  // Pro Controls updates
  fun updateProControls(updated: ProControlsState) {
    proControlsFlow.value = updated
    cameraController.applyProControls(updated)
  }

  // Ultra-Wide 0.5x / 0.6x & Watermark settings
  fun setUltraWideMode(mode: UltraWideMode) {
    onUserInteraction()
    viewModelScope.launch {
      preferences.updateUltraWideMode(mode)
      rebindCurrent()
    }
  }

  fun setWatermarkEnabled(enabled: Boolean) {
    onUserInteraction()
    viewModelScope.launch { preferences.updateWatermarkEnabled(enabled) }
  }

  fun setWatermarkStyle(style: WatermarkStyle) {
    onUserInteraction()
    viewModelScope.launch { preferences.updateWatermarkStyle(style) }
  }

  fun setWatermarkText(text: String) {
    onUserInteraction()
    viewModelScope.launch { preferences.updateWatermarkText(text) }
  }

  fun setWatermarkPosition(position: WatermarkPosition) {
    onUserInteraction()
    viewModelScope.launch { preferences.updateWatermarkPosition(position) }
  }

  fun setWatermarkShowLensBadge(show: Boolean) {
    onUserInteraction()
    viewModelScope.launch { preferences.updateWatermarkShowLensBadge(show) }
  }

  fun setWatermarkShowTimestamp(show: Boolean) {
    onUserInteraction()
    viewModelScope.launch { preferences.updateWatermarkShowTimestamp(show) }
  }

  fun setWatermarkGlassAlpha(alpha: Float) {
    onUserInteraction()
    viewModelScope.launch { preferences.updateWatermarkGlassAlpha(alpha) }
  }

  // Gallery actions
  suspend fun extractLiveVideoFile(uri: Uri) = mediaRepository.extractEmbeddedMotionMp4(uri)

  suspend fun buildLongExposureBitmap(mp4File: java.io.File) =
    mediaRepository.buildLongExposurePreview(mp4File)

  fun shareMedia(item: SoftCamMediaItem) {
    mediaRepository.shareMedia(item.uri, item.isVideo)
  }

  fun deleteMedia(item: SoftCamMediaItem) {
    viewModelScope.launch {
      mediaRepository.deleteMedia(item.uri)
    }
  }
}
