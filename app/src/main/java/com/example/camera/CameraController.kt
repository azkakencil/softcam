package com.example.camera

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalSessionConfig
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.ExperimentalHighSpeedVideo
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.HighSpeedVideoSessionConfig
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.LifecycleOwner
import com.example.media.LivePhotoEngine
import com.example.media.MediaRepository
import com.example.media.WatermarkRenderConfig
import com.example.settings.AspectRatioOption
import com.example.settings.CameraMode
import com.example.settings.EisMode
import com.example.settings.FlashModeOption
import com.example.settings.SmoothSettingsState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.pow

data class ProControlsState(
  val enabled: Boolean = false,
  val manualIso: Int? = null,
  val manualExposureNs: Long? = null,
  val manualWbMode: Int = CameraMetadata.CONTROL_AWB_MODE_AUTO,
  val manualFocusNorm: Float? = null, // 0f = infinity, 1f = macro
  val evIndex: Int = 0,
  val rawDngEnabled: Boolean = false,
)

@Singleton
@OptIn(
  ExperimentalHighSpeedVideo::class,
  ExperimentalSessionConfig::class,
)
class CameraController @Inject constructor(
  @ApplicationContext private val context: Context,
  private val preloader: CameraProviderPreloader,
  private val capabilitiesInspector: CameraCapabilitiesInspector,
  private val livePhotoEngine: LivePhotoEngine,
  private val portraitProcessor: PortraitProcessor,
  private val panoStitcher: PanoStitcher,
  private val mediaRepository: MediaRepository,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val analysisExecutor = Executors.newSingleThreadExecutor()

  private var cameraProvider: ProcessCameraProvider? = null
  private var extensionsManager: ExtensionsManager? = null
  private var activeCamera: Camera? = null
  private var previewUseCase: Preview? = null
  private var imageCaptureUseCase: ImageCapture? = null
  private var videoCaptureUseCase: VideoCapture<Recorder>? = null
  private var imageAnalysisUseCase: ImageAnalysis? = null
  private var activeRecording: Recording? = null

  private var previewViewRef: PreviewView? = null
  private var lifecycleOwnerRef: LifecycleOwner? = null

  private var zoomAnimJob: Job? = null
  private var evAnimJob: Job? = null
  private var focusAnimJob: Job? = null

  private val _capabilities = MutableStateFlow(CameraHardwareCapabilities())
  val capabilities: StateFlow<CameraHardwareCapabilities> = _capabilities.asStateFlow()

  private val _currentZoom = MutableStateFlow(1.0f)
  val currentZoom: StateFlow<Float> = _currentZoom.asStateFlow()

  private val _macroActive = MutableStateFlow(false)
  val macroActive: StateFlow<Boolean> = _macroActive.asStateFlow()

  private val _histogramBins = MutableStateFlow(List(32) { 0f })
  val histogramBins: StateFlow<List<Float>> = _histogramBins.asStateFlow()

  private val _cameraError = MutableStateFlow<String?>(null)
  val cameraError: StateFlow<String?> = _cameraError.asStateFlow()

  private val _isRecording = MutableStateFlow(false)
  val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

  private val _recordingDurationMs = MutableStateFlow(0L)
  val recordingDurationMs: StateFlow<Long> = _recordingDurationMs.asStateFlow()

  private var currentLensFacing = CameraSelector.LENS_FACING_BACK
  private var usingPhysicalUltraWide = false
  private var lastHistogramSampleMs = 0L
  private var lastFocusDiopters = 0f

  fun clearError() {
    _cameraError.value = null
  }

  suspend fun bindCamera(
    lifecycleOwner: LifecycleOwner,
    previewView: PreviewView,
    lensFacing: Int,
    mode: CameraMode,
    settings: SmoothSettingsState,
    flashMode: FlashModeOption,
    proControls: ProControlsState,
    forcePhysicalUltraWide: Boolean = false,
  ) {
    previewViewRef = previewView
    lifecycleOwnerRef = lifecycleOwner
    currentLensFacing = lensFacing
    usingPhysicalUltraWide = forcePhysicalUltraWide

    try {
      val provider = cameraProvider ?: preloader.awaitProvider().also { cameraProvider = it }
      if (extensionsManager == null) {
        extensionsManager = runCatching {
          awaitExtensionsManager(provider)
        }.getOrNull()
      }

      val baseCaps = capabilitiesInspector.inspectBasicHardware(
        if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
          CameraCharacteristics.LENS_FACING_FRONT
        } else {
          CameraCharacteristics.LENS_FACING_BACK
        },
      )

      val selector = buildCameraSelector(lensFacing, baseCaps, forcePhysicalUltraWide)
      val supportsBokeh = extensionsManager?.isExtensionAvailable(selector, ExtensionMode.BOKEH) == true
      val supportsHdr = extensionsManager?.isExtensionAvailable(selector, ExtensionMode.HDR) == true

      val effectiveSelector = when {
        mode == CameraMode.POTRET && supportsBokeh && !forcePhysicalUltraWide -> {
          extensionsManager?.getExtensionEnabledCameraSelector(selector, ExtensionMode.BOKEH) ?: selector
        }
        mode == CameraMode.FOTO && settings.hdrEnabled && supportsHdr && !proControls.enabled -> {
          extensionsManager?.getExtensionEnabledCameraSelector(selector, ExtensionMode.HDR) ?: selector
        }
        else -> selector
      }

      val aspectRatioInt = when (settings.aspectRatio) {
        AspectRatioOption.RATIO_16_9 -> AspectRatio.RATIO_16_9
        else -> AspectRatio.RATIO_4_3
      }
      val resolutionSelector = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy(aspectRatioInt, AspectRatioStrategy.FALLBACK_RULE_AUTO))
        .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
        .build()

      val previewBuilder = Preview.Builder()
        .setResolutionSelector(resolutionSelector)

      applyPreviewCamera2Interop(
        builder = previewBuilder,
        baseCaps = baseCaps,
        mode = mode,
        settings = settings,
        isUltraWideZoom = forcePhysicalUltraWide || _currentZoom.value <= 0.85f,
      )
      val preview = previewBuilder.build().apply {
        surfaceProvider = previewView.surfaceProvider
      }

      val isVideoOrCinematic = mode == CameraMode.VIDEO || mode == CameraMode.CINEMATIC
      val isHighSpeed = isVideoOrCinematic && settings.targetFps >= 120 && baseCaps.supportedHighSpeedFps.isNotEmpty()

      provider.unbindAll()

      if (isVideoOrCinematic) {
        val probeInfo = runCatching {
          effectiveSelector.filter(provider.availableCameraInfos).firstOrNull()
        }.getOrNull() ?: provider.availableCameraInfos.firstOrNull()
        val probeCamId = probeInfo?.let {
          runCatching { Camera2CameraInfo.from(it).cameraId }.getOrNull()
        }
        val hasCamcorderProfiles = capabilitiesInspector.hasHighResCamcorderProfile(probeCamId)
        val capSource = if (hasCamcorderProfiles) {
          Recorder.VIDEO_CAPABILITIES_SOURCE_CAMCORDER_PROFILE
        } else {
          Recorder.VIDEO_CAPABILITIES_SOURCE_CODEC_CAPABILITIES
        }

        val resolvedVideoCaps = probeInfo?.let { info ->
          runCatching { Recorder.getVideoCapabilities(info, capSource) }.getOrNull()
        }
        val supportedQualities = resolvedVideoCaps
          ?.getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
          .orEmpty()

        val preferredOrder = listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
          .filter { it in supportedQualities }
          .ifEmpty { supportedQualities }

        if (preferredOrder.isEmpty()) {
          // Device/emulator exposes no EncoderProfiles or codec-backed video qualities; keep preview alive cleanly.
          val analysis = buildAnalysisUseCase(settings)
          val group = UseCaseGroup.Builder()
            .addUseCase(preview)
            .addUseCase(analysis)
            .build()
          activeCamera = provider.bindToLifecycle(lifecycleOwner, effectiveSelector, group)
          videoCaptureUseCase = null
          imageAnalysisUseCase = analysis
          imageCaptureUseCase = null
          _cameraError.value = "Perangkat/emulator ini tidak menyediakan profil encoder video."
        } else {
          val fallbackQuality = if (settings.targetFps >= 60 && Quality.HD in preferredOrder) {
            Quality.HD
          } else {
            preferredOrder.last()
          }
          val qualitySelector = QualitySelector.fromOrderedList(
            preferredOrder,
            FallbackStrategy.lowerQualityOrHigherThan(fallbackQuality),
          )

          val recorder = Recorder.Builder()
            .setVideoCapabilitiesSource(capSource)
            .setQualitySelector(qualitySelector)
            .build()

          val videoBuilder = VideoCapture.Builder(recorder)
          if (settings.eisMode != EisMode.OFF && baseCaps.supportsEis) {
            videoBuilder.setVideoStabilizationEnabled(true)
          }
          if (settings.targetFps in listOf(24, 30, 60)) {
            videoBuilder.setTargetFrameRate(Range(settings.targetFps, settings.targetFps))
          }
          val videoCapture = videoBuilder.build()

          val canCheckHighSpeed = isHighSpeed && probeInfo != null &&
            capabilitiesInspector.hasAnyHighSpeedProfile(probeCamId)
          if (canCheckHighSpeed) {
            val highSpeedCaps = runCatching { Recorder.getHighSpeedVideoCapabilities(probeInfo!!) }.getOrNull()
            val hsQualities = highSpeedCaps?.getSupportedQualities(androidx.camera.core.DynamicRange.SDR)
            if (!hsQualities.isNullOrEmpty()) {
              val hsRecorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(hsQualities.first()))
                .build()
              val hsVideo = VideoCapture.withOutput(hsRecorder)
              val hsBuilder = HighSpeedVideoSessionConfig.Builder(hsVideo)
                .setPreview(preview)
                .setSlowMotionEnabled(true)
              val fpsRanges = probeInfo!!.getSupportedFrameRateRanges(hsBuilder.build())
              val preferred = fpsRanges.firstOrNull { it.upper >= settings.targetFps } ?: fpsRanges.firstOrNull()
              if (preferred != null) hsBuilder.setFrameRateRange(preferred)
              activeCamera = provider.bindToLifecycle(lifecycleOwner, effectiveSelector, hsBuilder.build())
              videoCaptureUseCase = hsVideo
            } else {
              val analysis = buildAnalysisUseCase(settings)
              val group = UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(videoCapture)
                .addUseCase(analysis)
                .build()
              activeCamera = provider.bindToLifecycle(lifecycleOwner, effectiveSelector, group)
              videoCaptureUseCase = videoCapture
              imageAnalysisUseCase = analysis
            }
          } else {
            val analysis = buildAnalysisUseCase(settings)
            val group = UseCaseGroup.Builder()
              .addUseCase(preview)
              .addUseCase(videoCapture)
              .addUseCase(analysis)
              .build()
            activeCamera = provider.bindToLifecycle(lifecycleOwner, effectiveSelector, group)
            videoCaptureUseCase = videoCapture
            imageAnalysisUseCase = analysis
          }
          imageCaptureUseCase = null
        }
      } else {
        val icBuilder = ImageCapture.Builder()
          .setCaptureMode(
            if (settings.livePhotoEnabled && mode == CameraMode.FOTO) {
              ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            } else {
              ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            },
          )
          .setResolutionSelector(resolutionSelector)
          .setFlashMode(
            when (flashMode) {
              FlashModeOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
              FlashModeOption.ON -> ImageCapture.FLASH_MODE_ON
              FlashModeOption.OFF -> ImageCapture.FLASH_MODE_OFF
            },
          )

        val imageCapture = icBuilder.build()
        val analysis = buildAnalysisUseCase(settings)
        val group = UseCaseGroup.Builder()
          .addUseCase(preview)
          .addUseCase(imageCapture)
          .addUseCase(analysis)
          .build()

        activeCamera = provider.bindToLifecycle(lifecycleOwner, effectiveSelector, group)
        imageCaptureUseCase = imageCapture
        imageAnalysisUseCase = analysis
        videoCaptureUseCase = null
      }

      previewUseCase = preview
      livePhotoEngine.setEnabled(mode == CameraMode.FOTO && settings.livePhotoEnabled)

      activeCamera?.let { cam ->
        val enriched = capabilitiesInspector.enrichWithCameraXInfo(
          base = baseCaps,
          cameraInfo = cam.cameraInfo,
          supportsBokehExt = supportsBokeh,
          supportsHdrExt = supportsHdr,
          ultraWideMode = settings.ultraWideMode,
        )
        _capabilities.value = enriched
        applyProCamera2Options(cam, proControls, enriched)
        if (forcePhysicalUltraWide) {
          _currentZoom.value = 0.5f
        } else {
          val hardwareMin = cam.cameraInfo.zoomState.value?.minZoomRatio ?: 1.0f
          val hardwareMax = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: enriched.maxZoomRatio
          val clamped = _currentZoom.value.coerceIn(hardwareMin, hardwareMax)
          runCatching { cam.cameraControl.setZoomRatio(clamped) }
        }
      }
    } catch (e: Exception) {
      val msg = when {
        e.message?.contains("CAMERA_IN_USE", ignoreCase = true) == true ->
          "Kamera sedang digunakan aplikasi lain. Tutup aplikasi lain lalu coba lagi."
        else -> "Gagal menginisialisasi kamera: ${e.localizedMessage ?: "Periksa hardware kamera"}"
      }
      _cameraError.value = msg
    }
  }

  private fun buildCameraSelector(
    lensFacing: Int,
    baseCaps: CameraHardwareCapabilities,
    forcePhysicalUltraWide: Boolean,
  ): CameraSelector {
    val builder = CameraSelector.Builder().requireLensFacing(lensFacing)
    if (forcePhysicalUltraWide && baseCaps.ultraWidePhysicalId != null &&
      lensFacing == CameraSelector.LENS_FACING_BACK
    ) {
      val targetId = baseCaps.ultraWidePhysicalId
      builder.addCameraFilter { infos: List<CameraInfo> ->
        val match = infos.filter { info ->
          runCatching { Camera2CameraInfo.from(info).cameraId == targetId }.getOrDefault(false)
        }
        match.ifEmpty { infos }
      }
    }
    return builder.build()
  }

  private fun applyPreviewCamera2Interop(
    builder: Preview.Builder,
    baseCaps: CameraHardwareCapabilities,
    mode: CameraMode,
    settings: SmoothSettingsState,
    isUltraWideZoom: Boolean,
  ) {
    val ext = Camera2Interop.Extender(builder)

    // EIS + Preview Stabilization + OIS
    val wantEis = settings.eisMode != EisMode.OFF || mode == CameraMode.CINEMATIC
    if (wantEis) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && baseCaps.supportsPreviewStabilization) {
        ext.setCaptureRequestOption(
          CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
          CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION,
        )
      } else if (baseCaps.supportsEis) {
        ext.setCaptureRequestOption(
          CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
          CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON,
        )
      }
      if (baseCaps.supportsOis) {
        ext.setCaptureRequestOption(
          CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
          CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON,
        )
      }
    } else {
      ext.setCaptureRequestOption(
        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
        CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
      )
    }

    // High-quality lens distortion correction on Ultra-Wide 0.6x
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && baseCaps.supportsDistortionCorrection) {
      ext.setCaptureRequestOption(
        CaptureRequest.DISTORTION_CORRECTION_MODE,
        if (isUltraWideZoom) CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY
        else CameraMetadata.DISTORTION_CORRECTION_MODE_FAST,
      )
    }

    // Track focus distance for automatic Macro detection on ultra-wide
    ext.setSessionCaptureCallback(
      object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
          session: CameraCaptureSession,
          request: CaptureRequest,
          result: TotalCaptureResult,
        ) {
          val dist = result.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: 0f
          lastFocusDiopters = dist
          val isMacro = _currentZoom.value <= 0.85f && dist > 4.2f
          if (_macroActive.value != isMacro) {
            _macroActive.value = isMacro
          }
        }
      },
    )
  }

  private fun buildAnalysisUseCase(settings: SmoothSettingsState): ImageAnalysis {
    val analysisRes = ResolutionSelector.Builder()
      .setResolutionStrategy(
        ResolutionStrategy(Size(1080, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
      )
      .build()
    val analysis = ImageAnalysis.Builder()
      .setResolutionSelector(analysisRes)
      .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
      .build()

    analysis.setAnalyzer(analysisExecutor) { image ->
      try {
        livePhotoEngine.offerFrame(image)
        if (settings.showHistogram) {
          val now = System.currentTimeMillis()
          if (now - lastHistogramSampleMs > 120L) {
            lastHistogramSampleMs = now
            _histogramBins.value = computeLumaHistogram(image)
          }
        }
      } finally {
        image.close()
      }
    }
    return analysis
  }

  private fun computeLumaHistogram(image: ImageProxy): List<Float> {
    val buffer = image.planes[0].buffer
    buffer.rewind()
    val bins = IntArray(32)
    val step = (buffer.remaining() / 2048).coerceAtLeast(1)
    var count = 0
    while (buffer.hasRemaining()) {
      val y = buffer.get().toInt() and 0xFF
      bins[(y * 31) / 255]++
      count++
      val nextPos = buffer.position() + step - 1
      if (nextPos < buffer.limit()) buffer.position(nextPos) else break
    }
    val maxBin = bins.maxOrNull()?.coerceAtLeast(1) ?: 1
    return bins.map { (it.toFloat() / maxBin).coerceIn(0f, 1f) }
  }

  fun setFlashMode(option: FlashModeOption) {
    val mode = when (option) {
      FlashModeOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
      FlashModeOption.ON -> ImageCapture.FLASH_MODE_ON
      FlashModeOption.OFF -> ImageCapture.FLASH_MODE_OFF
    }
    imageCaptureUseCase?.flashMode = mode
    activeCamera?.cameraControl?.enableTorch(option == FlashModeOption.ON && videoCaptureUseCase != null)
  }

  fun setZoomImmediate(targetZoom: Float) {
    val caps = _capabilities.value
    val hardwareMin = activeCamera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: caps.ultraWideMinZoom
    val displayClamped = targetZoom.coerceIn(caps.ultraWideMinZoom, caps.maxZoomRatio)
    val camClamped = displayClamped.coerceIn(hardwareMin, caps.maxZoomRatio)
    _currentZoom.value = displayClamped
    runCatching {
      activeCamera?.cameraControl?.setZoomRatio(camClamped)
    }
  }

  /**
   * Smoothly interpolates zoom with ease-in-out / spring timing, syncing AE/AWB across lens switch.
   */
  fun animateZoomTo(
    targetZoom: Float,
    durationMs: Int,
    onLensCrossfade: () -> Unit,
  ) {
    val caps = _capabilities.value
    val clamped = targetZoom.coerceIn(caps.ultraWideMinZoom, caps.maxZoomRatio)
    val startZoom = _currentZoom.value

    // Check if we need physical Ultra-Wide fallback when logical minZoom > 0.65f
    val logicalMin = activeCamera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: 1.0f
    val needsPhysicalSwitch = (clamped <= 0.7f && logicalMin > 0.7f && caps.ultraWidePhysicalId != null && !usingPhysicalUltraWide) ||
      (clamped > 0.85f && usingPhysicalUltraWide)

    if ((startZoom < 0.9f && clamped >= 0.9f) || (startZoom >= 0.9f && clamped < 0.9f) ||
      (startZoom < 1.9f && clamped >= 1.9f) || (startZoom >= 1.9f && clamped < 1.9f)
    ) {
      onLensCrossfade()
      syncAeAwbDuringLensSwitch()
    }

    if (needsPhysicalSwitch) {
      val lifecycleOwner = lifecycleOwnerRef
      val previewView = previewViewRef
      if (lifecycleOwner != null && previewView != null) {
        scope.launch {
          _currentZoom.value = clamped
          bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            lensFacing = currentLensFacing,
            mode = CameraMode.FOTO,
            settings = SmoothSettingsState(),
            flashMode = FlashModeOption.AUTO,
            proControls = ProControlsState(),
            forcePhysicalUltraWide = clamped <= 0.7f,
          )
        }
        return
      }
    }

    zoomAnimJob?.cancel()
    zoomAnimJob = scope.launch {
      val steps = (durationMs / 16).coerceIn(6, 40)
      for (i in 1..steps) {
        val t = i.toFloat() / steps
        // Smooth ease-in-out cubic
        val eased = if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
        val z = startZoom + (clamped - startZoom) * eased
        _currentZoom.value = z
        val camZ = z.coerceIn(logicalMin, caps.maxZoomRatio)
        runCatching { activeCamera?.cameraControl?.setZoomRatio(camZ) }
        delay(16L)
      }
      _currentZoom.value = clamped
      runCatching { activeCamera?.cameraControl?.setZoomRatio(clamped.coerceIn(logicalMin, caps.maxZoomRatio)) }
    }
  }

  private fun syncAeAwbDuringLensSwitch() {
    val cam = activeCamera ?: return
    scope.launch {
      runCatching {
        val c2 = Camera2CameraControl.from(cam.cameraControl)
        c2.addCaptureRequestOptions(
          CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
            .build(),
        )
        delay(180L)
        c2.addCaptureRequestOptions(
          CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, false)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, false)
            .build(),
        )
      }
    }
  }

  fun focusAt(
    normX: Float,
    normY: Float,
    lockAeAf: Boolean,
    focusDurationMs: Int,
  ) {
    val previewView = previewViewRef ?: return
    val cam = activeCamera ?: return
    val point = previewView.meteringPointFactory.createPoint(
      normX * previewView.width,
      normY * previewView.height,
    )
    val builder = FocusMeteringAction.Builder(
      point,
      FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB,
    )
    if (lockAeAf) {
      builder.disableAutoCancel()
    } else {
      builder.setAutoCancelDuration(4, TimeUnit.SECONDS)
    }

    focusAnimJob?.cancel()
    focusAnimJob = scope.launch {
      if (focusDurationMs > 250) {
        delay((focusDurationMs * 0.15f).toLong())
      }
      runCatching { cam.cameraControl.startFocusAndMetering(builder.build()) }
    }
  }

  fun setExposureCompensation(targetIndex: Int, smoothRamp: Boolean) {
    val cam = activeCamera ?: return
    val range = cam.cameraInfo.exposureState.exposureCompensationRange
    val clamped = targetIndex.coerceIn(range.lower, range.upper)
    val current = cam.cameraInfo.exposureState.exposureCompensationIndex

    evAnimJob?.cancel()
    if (!smoothRamp || kotlin.math.abs(clamped - current) <= 1) {
      runCatching { cam.cameraControl.setExposureCompensationIndex(clamped) }
      return
    }

    evAnimJob = scope.launch {
      val step = if (clamped > current) 1 else -1
      var idx = current
      while (idx != clamped) {
        idx += step
        runCatching { cam.cameraControl.setExposureCompensationIndex(idx) }
        delay(24L)
      }
    }
  }

  fun applyProControls(pro: ProControlsState) {
    val cam = activeCamera ?: return
    applyProCamera2Options(cam, pro, _capabilities.value)
  }

  private fun applyProCamera2Options(
    cam: Camera,
    pro: ProControlsState,
    caps: CameraHardwareCapabilities,
  ) {
    runCatching {
      val c2 = Camera2CameraControl.from(cam.cameraControl)
      val builder = CaptureRequestOptions.Builder()

      if (!pro.enabled) {
        builder.setCaptureRequestOption(
          CaptureRequest.CONTROL_AE_MODE,
          CameraMetadata.CONTROL_AE_MODE_ON,
        )
        builder.setCaptureRequestOption(
          CaptureRequest.CONTROL_AF_MODE,
          CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
        )
        builder.setCaptureRequestOption(
          CaptureRequest.CONTROL_AWB_MODE,
          CameraMetadata.CONTROL_AWB_MODE_AUTO,
        )
      } else {
        if (pro.manualIso != null || pro.manualExposureNs != null) {
          builder.setCaptureRequestOption(
            CaptureRequest.CONTROL_AE_MODE,
            CameraMetadata.CONTROL_AE_MODE_OFF,
          )
          pro.manualIso?.let { iso ->
            builder.setCaptureRequestOption(
              CaptureRequest.SENSOR_SENSITIVITY,
              iso.coerceIn(caps.isoRange.lower, caps.isoRange.upper),
            )
          }
          pro.manualExposureNs?.let { exp ->
            builder.setCaptureRequestOption(
              CaptureRequest.SENSOR_EXPOSURE_TIME,
              exp.coerceIn(caps.exposureTimeRangeNs.lower, caps.exposureTimeRangeNs.upper),
            )
          }
        } else {
          builder.setCaptureRequestOption(
            CaptureRequest.CONTROL_AE_MODE,
            CameraMetadata.CONTROL_AE_MODE_ON,
          )
        }

        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, pro.manualWbMode)

        if (pro.manualFocusNorm != null && caps.minFocusDistanceDiopters > 0f) {
          builder.setCaptureRequestOption(
            CaptureRequest.CONTROL_AF_MODE,
            CameraMetadata.CONTROL_AF_MODE_OFF,
          )
          builder.setCaptureRequestOption(
            CaptureRequest.LENS_FOCUS_DISTANCE,
            (pro.manualFocusNorm * caps.minFocusDistanceDiopters).coerceIn(0f, caps.minFocusDistanceDiopters),
          )
        } else {
          builder.setCaptureRequestOption(
            CaptureRequest.CONTROL_AF_MODE,
            CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
          )
        }
      }
      c2.setCaptureRequestOptions(builder.build())
    }
  }

  suspend fun capturePhoto(
    mode: CameraMode,
    settings: SmoothSettingsState,
  ): Uri? {
    val ic = imageCaptureUseCase ?: return null
    val bitmap = captureBitmapFromUseCase(ic) ?: return null
    val zoomLabel = com.example.ui.components.formatZoomLabel(_currentZoom.value)
    val watermark = WatermarkRenderConfig.fromSettings(settings, zoomLabel)

    val processed = if (mode == CameraMode.POTRET && !_capabilities.value.supportsBokehExtension) {
      portraitProcessor.applyPortraitBokeh(bitmap).also {
        if (it !== bitmap) bitmap.recycle()
      }
    } else {
      bitmap
    }

    return if (mode == CameraMode.FOTO && settings.livePhotoEnabled) {
      // Save still immediately and asynchronously stitch XMP MotionPhoto + companion MP4
      val fallbackStillUri = mediaRepository.saveStillPhoto(
        bitmap = processed,
        format = settings.photoFormat,
        filterPreset = settings.filterPreset,
        watermark = watermark,
      )
      livePhotoEngine.captureClipAsync { mp4File ->
        if (mp4File != null) {
          mediaRepository.saveMotionPhoto(
            stillBitmap = processed,
            mp4ClipFile = mp4File,
            filterPreset = settings.filterPreset,
            watermark = watermark,
          )
        }
        processed.recycle()
      }
      fallbackStillUri
    } else {
      val uri = mediaRepository.saveStillPhoto(
        bitmap = processed,
        format = settings.photoFormat,
        filterPreset = settings.filterPreset,
        watermark = watermark,
      )
      processed.recycle()
      uri
    }
  }

  suspend fun capturePanoramaFramesAndStitch(
    frameCount: Int = 4,
    settings: SmoothSettingsState,
    onFrameProgress: (Int) -> Unit,
  ): Uri? {
    val ic = imageCaptureUseCase ?: return null
    val zoomLabel = com.example.ui.components.formatZoomLabel(_currentZoom.value)
    val watermark = WatermarkRenderConfig.fromSettings(settings, zoomLabel)
    val bitmaps = mutableListOf<Bitmap>()
    try {
      for (i in 0 until frameCount) {
        val bmp = captureBitmapFromUseCase(ic) ?: break
        bitmaps.add(bmp)
        onFrameProgress(i + 1)
        if (i < frameCount - 1) delay(420L)
      }
      val stitched = panoStitcher.stitchHorizontal(bitmaps) ?: return null
      val uri = mediaRepository.saveStillPhoto(
        bitmap = stitched,
        format = settings.photoFormat,
        filterPreset = settings.filterPreset,
        displayNamePrefix = "PANO",
        watermark = watermark,
      )
      stitched.recycle()
      return uri
    } finally {
      bitmaps.forEach { it.recycle() }
    }
  }

  private suspend fun captureBitmapFromUseCase(ic: ImageCapture): Bitmap? =
    suspendCancellableCoroutine { cont ->
      ic.takePicture(
        analysisExecutor,
        object : ImageCapture.OnImageCapturedCallback() {
          override fun onCaptureSuccess(image: ImageProxy) {
            try {
              val bmp = imageProxyToRotatedBitmap(image)
              cont.resume(bmp)
            } catch (e: Exception) {
              cont.resume(null)
            } finally {
              image.close()
            }
          }

          override fun onError(exception: ImageCaptureException) {
            _cameraError.value = "Gagal mengambil foto: ${exception.localizedMessage}"
            cont.resume(null)
          }
        },
      )
    }

  private fun imageProxyToRotatedBitmap(image: ImageProxy): Bitmap? {
    val buffer = image.planes[0].buffer
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val rot = image.imageInfo.rotationDegrees
    if (rot == 0) return raw
    val m = Matrix().apply { postRotate(rot.toFloat()) }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
      if (it !== raw) raw.recycle()
    }
  }

  fun toggleVideoRecording(onVideoSaved: (Uri) -> Unit) {
    val currentRec = activeRecording
    if (currentRec != null && _isRecording.value) {
      currentRec.stop()
      activeRecording = null
      _isRecording.value = false
      _recordingDurationMs.value = 0L
      return
    }

    val vc = videoCaptureUseCase ?: run {
      _cameraError.value = "Perekam video belum siap."
      return
    }

    val ts = System.currentTimeMillis()
    val filename = "VID_$ts.mp4"
    val hasAudio = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    val pending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val contentValues = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/SoftCam")
      }
      val outputOptions = MediaStoreOutputOptions.Builder(
        context.contentResolver,
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
      ).setContentValues(contentValues).build()
      vc.output.prepareRecording(context, outputOptions)
    } else {
      val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DCIM), "SoftCam").apply { mkdirs() }
      val file = File(dir, filename)
      val outputOptions = FileOutputOptions.Builder(file).build()
      vc.output.prepareRecording(context, outputOptions)
    }

    // Reassign immutable PendingRecording when enabling audio per CameraX immutable pattern
    val prepared = if (hasAudio) pending.withAudioEnabled() else pending

    activeRecording = prepared.start(ContextCompat.getMainExecutor(context)) { event ->
      when (event) {
        is VideoRecordEvent.Start -> {
          _isRecording.value = true
        }
        is VideoRecordEvent.Status -> {
          _recordingDurationMs.value = event.recordingStats.recordedDurationNanos / 1_000_000L
        }
        is VideoRecordEvent.Finalize -> {
          _isRecording.value = false
          _recordingDurationMs.value = 0L
          activeRecording = null
          if (event.hasError()) {
            _cameraError.value = when (event.error) {
              VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE ->
                "Penyimpanan perangkat penuh. Kosongkan ruang untuk merekam."
              else -> "Perekaman berhenti (${event.cause?.localizedMessage ?: "error ${event.error}"})."
            }
          } else {
            val uri = event.outputResults.outputUri
            val resolvedUri = if (uri == Uri.EMPTY && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
              val f = File(context.getExternalFilesDir(Environment.DIRECTORY_DCIM), "SoftCam/$filename")
              if (f.exists()) FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f) else uri
            } else {
              uri
            }
            if (resolvedUri != Uri.EMPTY) {
              scope.launch {
                mediaRepository.registerVideoUri(resolvedUri)
                onVideoSaved(resolvedUri)
              }
            }
          }
        }
      }
    }
  }

  private suspend fun awaitExtensionsManager(provider: ProcessCameraProvider): ExtensionsManager =
    suspendCancellableCoroutine { cont ->
      val future = ExtensionsManager.getInstanceAsync(context, provider)
      future.addListener(
        {
          try {
            cont.resume(future.get())
          } catch (e: Exception) {
            cont.cancel(CancellationException("Extensions unavailable", e))
          }
        },
        context.mainExecutor,
      )
    }
}
