package com.example.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.CamcorderProfile
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.CameraInfo
import androidx.camera.video.ExperimentalHighSpeedVideo
import com.example.settings.UltraWideMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class CameraHardwareCapabilities(
  val hasFrontCamera: Boolean = true,
  val hasBackCamera: Boolean = true,
  val hasUltraWide: Boolean = false,
  val ultraWidePhysicalId: String? = null,
  val ultraWideMinZoom: Float = 1.0f,
  val maxZoomRatio: Float = 8.0f,
  val availableZoomStops: List<Float> = listOf(0.5f, 0.6f, 1.0f, 2.0f),
  val supportsEis: Boolean = false,
  val supportsPreviewStabilization: Boolean = false,
  val supportsOis: Boolean = false,
  val supportsDistortionCorrection: Boolean = false,
  val supports4k60: Boolean = false,
  val supportedHighSpeedFps: List<Int> = emptyList(),
  val supportsRaw: Boolean = false,
  val isoRange: Range<Int> = Range(50, 3200),
  val exposureTimeRangeNs: Range<Long> = Range(100_000L, 250_000_000L),
  val minFocusDistanceDiopters: Float = 0f,
  val exposureCompRange: Range<Int> = Range(-12, 12),
  val exposureStep: Float = 0.33f,
  val supportsBokehExtension: Boolean = false,
  val supportsHdrExtension: Boolean = false,
  val hasCamcorderProfiles: Boolean = true,
  val supportsVideoRecording: Boolean = true,
)

@Singleton
class CameraCapabilitiesInspector @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

  fun inspectBasicHardware(lensFacing: Int): CameraHardwareCapabilities {
    var hasFront = false
    var hasBack = false
    var ultraWideId: String? = null
    var smallestFocalLength = Float.MAX_VALUE
    var mainFocalLength = 4.5f

    var supportsEis = false
    var supportsPreviewStab = false
    var supportsOis = false
    var supportsDistortion = false
    var supportsRaw = false
    var isoRange = Range(50, 3200)
    var exposureRange = Range(100_000L, 250_000_000L)
    var minFocusDiopters = 10f
    var compRange = Range(-12, 12)
    var compStep = 0.33f

    runCatching {
      for (id in cameraManager.cameraIdList) {
        val chars = cameraManager.getCameraCharacteristics(id)
        val facing = chars.get(CameraCharacteristics.LENS_FACING)
        if (facing == CameraCharacteristics.LENS_FACING_FRONT) hasFront = true
        if (facing == CameraCharacteristics.LENS_FACING_BACK) hasBack = true

        val targetFacing = if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT) {
          CameraCharacteristics.LENS_FACING_FRONT
        } else {
          CameraCharacteristics.LENS_FACING_BACK
        }

        if (facing == targetFacing) {
          val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
          val minFocal = focals?.minOrNull() ?: 4.5f
          if (minFocal < smallestFocalLength) {
            smallestFocalLength = minFocal
          }
          // Primary back camera usually has focal length ~4.0-6.5mm; ultra-wide is noticeably shorter (< 3.0mm)
          val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
          val isLogicalMulti = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)

          if (isLogicalMulti && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            var logicalBestUltraId: String? = null
            var logicalMinFocal = Float.MAX_VALUE
            var logicalMainFocal = 0f
            for (physId in chars.physicalCameraIds) {
              val physChars = runCatching { cameraManager.getCameraCharacteristics(physId) }.getOrNull() ?: continue
              val pFocal = physChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: continue
              if (pFocal < logicalMinFocal) {
                logicalMinFocal = pFocal
                logicalBestUltraId = physId
              }
              if (pFocal in 3.6f..7.5f && logicalMainFocal == 0f) {
                logicalMainFocal = pFocal
              }
            }
            if (logicalMainFocal > 0f) mainFocalLength = logicalMainFocal
            if (logicalBestUltraId != null && logicalMinFocal < mainFocalLength * 0.78f) {
              ultraWideId = logicalBestUltraId
            }
          } else if (minFocal < 2.8f && ultraWideId == null) {
            ultraWideId = id
          }

          val stabModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: intArrayOf()
          if (stabModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON)) {
            supportsEis = true
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            stabModes.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION)
          ) {
            supportsPreviewStab = true
            supportsEis = true
          }

          val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: intArrayOf()
          if (oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
            supportsOis = true
          }

          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val distModes = chars.get(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES) ?: intArrayOf()
            if (distModes.contains(CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY)) {
              supportsDistortion = true
            }
          }

          if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)) {
            supportsRaw = true
          }

          chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let { isoRange = it }
          chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { exposureRange = it }
          chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)?.let {
            if (it > 0f) minFocusDiopters = it
          }
          chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)?.let { compRange = it }
          chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.let {
            compStep = it.toFloat()
          }
        }
      }
    }

    return CameraHardwareCapabilities(
      hasFrontCamera = hasFront,
      hasBackCamera = hasBack,
      hasUltraWide = ultraWideId != null,
      ultraWidePhysicalId = ultraWideId,
      ultraWideMinZoom = if (ultraWideId != null) 0.6f else 1.0f,
      supportsEis = supportsEis,
      supportsPreviewStabilization = supportsPreviewStab,
      supportsOis = supportsOis,
      supportsDistortionCorrection = supportsDistortion,
      supportsRaw = supportsRaw,
      isoRange = isoRange,
      exposureTimeRangeNs = exposureRange,
      minFocusDistanceDiopters = minFocusDiopters,
      exposureCompRange = compRange,
      exposureStep = compStep,
    )
  }

  fun hasAnyCamcorderProfile(cameraId: String?): Boolean {
    val idInt = cameraId?.toIntOrNull() ?: return false
    val standardQualities = intArrayOf(
      CamcorderProfile.QUALITY_2160P,
      CamcorderProfile.QUALITY_1080P,
      CamcorderProfile.QUALITY_720P,
      CamcorderProfile.QUALITY_480P,
    )
    return runCatching {
      @Suppress("DEPRECATION")
      standardQualities.any { q -> CamcorderProfile.hasProfile(idInt, q) }
    }.getOrDefault(false)
  }

  fun hasHighResCamcorderProfile(cameraId: String?): Boolean {
    val idInt = cameraId?.toIntOrNull() ?: return false
    return runCatching {
      @Suppress("DEPRECATION")
      CamcorderProfile.hasProfile(idInt, CamcorderProfile.QUALITY_1080P) ||
        CamcorderProfile.hasProfile(idInt, CamcorderProfile.QUALITY_2160P)
    }.getOrDefault(false)
  }

  fun hasAnyHighSpeedProfile(cameraId: String?, chars: CameraCharacteristics? = null): Boolean {
    val idInt = cameraId?.toIntOrNull() ?: return false
    val resolvedChars = chars ?: runCatching { cameraManager.getCameraCharacteristics(cameraId) }.getOrNull()
    val caps = resolvedChars?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
    if (!caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO)) {
      return false
    }
    val hsQualities = intArrayOf(
      CamcorderProfile.QUALITY_HIGH_SPEED_1080P,
      CamcorderProfile.QUALITY_HIGH_SPEED_720P,
      CamcorderProfile.QUALITY_HIGH_SPEED_480P,
      CamcorderProfile.QUALITY_HIGH_SPEED_2160P,
    )
    return runCatching {
      @Suppress("DEPRECATION")
      hsQualities.any { q -> CamcorderProfile.hasProfile(idInt, q) }
    }.getOrDefault(false)
  }

  @OptIn(ExperimentalHighSpeedVideo::class)
  fun enrichWithCameraXInfo(
    base: CameraHardwareCapabilities,
    cameraInfo: CameraInfo,
    supportsBokehExt: Boolean,
    supportsHdrExt: Boolean,
    ultraWideMode: UltraWideMode = UltraWideMode.BOTH,
  ): CameraHardwareCapabilities {
    val zoomState = cameraInfo.zoomState.value
    val minZoom = zoomState?.minZoomRatio ?: 1.0f
    val maxZoom = (zoomState?.maxZoomRatio ?: 8.0f).coerceAtLeast(2.0f)
    val hasUltra = minZoom <= 0.65f || base.hasUltraWide

    val stops = buildList {
      if (hasUltra) {
        when (ultraWideMode) {
          UltraWideMode.ZOOM_0_5 -> add(0.5f)
          UltraWideMode.ZOOM_0_6 -> add(0.6f)
          UltraWideMode.BOTH -> {
            add(0.5f)
            add(0.6f)
          }
        }
      }
      add(1.0f)
      if (maxZoom >= 2.0f) add(2.0f)
      if (maxZoom >= 5.0f) add(5.0f)
    }

    val cameraId = runCatching { Camera2CameraInfo.from(cameraInfo).cameraId }.getOrNull()
    val chars = cameraId?.let { runCatching { cameraManager.getCameraCharacteristics(it) }.getOrNull() }
    val hasProfiles = hasAnyCamcorderProfile(cameraId)
    val hasHighSpeed = hasAnyHighSpeedProfile(cameraId, chars)

    // Inspect StreamConfigurationMap directly instead of Recorder.getVideoCapabilities()
    // to prevent spurious E/CapabilitiesByQuality: No supported EncoderProfiles logs on devices/emulators.
    val streamMap = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
    val videoSizes = runCatching {
      streamMap?.getOutputSizes(MediaRecorder::class.java)
        ?: streamMap?.getOutputSizes(SurfaceTexture::class.java)
    }.getOrNull()
    val supportsVideo = !videoSizes.isNullOrEmpty()
    val uhdSupported = videoSizes?.any { it.width >= 3840 && it.height >= 2160 } == true ||
      (cameraId?.toIntOrNull()?.let { idInt ->
        runCatching {
          @Suppress("DEPRECATION")
          CamcorderProfile.hasProfile(idInt, CamcorderProfile.QUALITY_2160P)
        }.getOrDefault(false)
      } == true)

    val highSpeedFps = buildList {
      if (hasHighSpeed) {
        val ranges = runCatching { streamMap?.highSpeedVideoFpsRanges }.getOrNull().orEmpty()
        if (ranges.any { it.upper >= 120 }) add(120)
        if (ranges.any { it.upper >= 240 }) add(240)
      }
    }

    val supportedFps60 = cameraInfo.supportedFrameRateRanges.any { it.upper >= 60 }

    return base.copy(
      hasUltraWide = hasUltra,
      ultraWideMinZoom = if (hasUltra) minOf(minZoom, 0.5f) else minZoom,
      maxZoomRatio = maxZoom,
      availableZoomStops = stops,
      supports4k60 = uhdSupported && supportedFps60,
      supportedHighSpeedFps = highSpeedFps,
      supportsBokehExtension = supportsBokehExt,
      supportsHdrExtension = supportsHdrExt,
      hasCamcorderProfiles = hasProfiles,
      supportsVideoRecording = supportsVideo,
    )
  }
}
