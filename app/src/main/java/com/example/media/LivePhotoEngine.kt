package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.camera.core.ImageProxy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Maintains a rolling 1.5s pre-shutter + 1.5s post-shutter frame ring buffer (up to 1080p)
 * and encodes it to an H.264 MP4 clip for Android Motion Photo (Live Photo) packaging.
 */
@Singleton
class LivePhotoEngine @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private data class BufferedFrame(
    val jpegBytes: ByteArray,
    val timestampMs: Long,
    val rotationDeg: Int,
  )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val lock = Any()
  private val preBuffer = ArrayDeque<BufferedFrame>(48)
  private val postBuffer = mutableListOf<BufferedFrame>()

  @Volatile
  private var enabled = false

  @Volatile
  private var capturingPostFrames = false

  private val _isCapturingLive = MutableStateFlow(false)
  val isCapturingLive: StateFlow<Boolean> = _isCapturingLive.asStateFlow()

  private var lastSampledMs = 0L

  fun setEnabled(isEnabled: Boolean) {
    enabled = isEnabled
    if (!isEnabled) {
      synchronized(lock) {
        preBuffer.clear()
        postBuffer.clear()
      }
      capturingPostFrames = false
      _isCapturingLive.value = false
    }
  }

  /**
   * Called from ImageAnalysis frame loop (~24-30fps capped at 42ms spacing for steady memory).
   */
  fun offerFrame(image: ImageProxy) {
    if (!enabled) return
    val now = System.currentTimeMillis()
    if (now - lastSampledMs < 42L) return
    lastSampledMs = now

    val jpeg = imageProxyToFastJpeg(image, maxDim = 1080, quality = 78) ?: return
    val frame = BufferedFrame(
      jpegBytes = jpeg,
      timestampMs = now,
      rotationDeg = image.imageInfo.rotationDegrees,
    )

    synchronized(lock) {
      if (capturingPostFrames) {
        postBuffer.add(frame)
      } else {
        preBuffer.addLast(frame)
        // Retain ~1.5 seconds (up to 36 frames)
        val cutoff = now - 1550L
        while (preBuffer.isNotEmpty() && (preBuffer.size > 38 || preBuffer.first().timestampMs < cutoff)) {
          preBuffer.removeFirst()
        }
      }
    }
  }

  /**
   * Snapshots pre-buffer, collects 1.5s post-shutter frames, and encodes MP4 clip.
   */
  suspend fun captureClipAsync(onEncoded: suspend (File?) -> Unit) {
    if (!enabled) {
      onEncoded(null)
      return
    }
    val preSnapshot: List<BufferedFrame>
    synchronized(lock) {
      preSnapshot = preBuffer.toList()
      postBuffer.clear()
      capturingPostFrames = true
    }
    _isCapturingLive.value = true

    scope.launch {
      delay(1500L)
      val postSnapshot: List<BufferedFrame>
      synchronized(lock) {
        capturingPostFrames = false
        postSnapshot = postBuffer.toList()
        postBuffer.clear()
      }
      val allFrames = preSnapshot + postSnapshot
      val mp4File = encodeFramesToMp4(allFrames)
      _isCapturingLive.value = false
      onEncoded(mp4File)
    }
  }

  private suspend fun encodeFramesToMp4(frames: List<BufferedFrame>): File? = withContext(Dispatchers.IO) {
    if (frames.size < 4) return@withContext null
    val outFile = File(context.cacheDir, "live_${System.currentTimeMillis()}.mp4")
    if (outFile.exists()) outFile.delete()

    val firstBmp = decodeRotated(frames.first()) ?: return@withContext null
    // H.264 requires even dimensions
    val width = (firstBmp.width / 2) * 2
    val height = (firstBmp.height / 2) * 2
    firstBmp.recycle()
    if (width < 16 || height < 16) return@withContext null

    var codec: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false

    try {
      val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
        setInteger(
          MediaFormat.KEY_COLOR_FORMAT,
          MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
        )
        setInteger(MediaFormat.KEY_BIT_RATE, 4_500_000)
        setInteger(MediaFormat.KEY_FRAME_RATE, 24)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
      }

      codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      codec.start()

      muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      var trackIndex = -1
      val bufferInfo = MediaCodec.BufferInfo()
      val baseTimeMs = frames.first().timestampMs

      fun drainEncoder(endOfStream: Boolean) {
        if (endOfStream) {
          val inIdx = codec.dequeueInputBuffer(10_000)
          if (inIdx >= 0) {
            val ptsUs = ((frames.last().timestampMs - baseTimeMs).coerceAtLeast(100L)) * 1000L
            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
          }
        }
        while (true) {
          val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000)
          when {
            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              if (!muxerStarted) {
                trackIndex = muxer.addTrack(codec.outputFormat)
                muxer.start()
                muxerStarted = true
              }
            }
            outIdx >= 0 -> {
              val encodedData: ByteBuffer? = codec.getOutputBuffer(outIdx)
              if (encodedData != null && bufferInfo.size > 0 &&
                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted
              ) {
                encodedData.position(bufferInfo.offset)
                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
              }
              codec.releaseOutputBuffer(outIdx, false)
              if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
          }
        }
      }

      for ((idx, frame) in frames.withIndex()) {
        val bmp = decodeRotated(frame, width, height) ?: continue
        val nv12 = bitmapToNv12(bmp, width, height)
        bmp.recycle()

        val inIdx = codec.dequeueInputBuffer(20_000)
        if (inIdx >= 0) {
          val inputBuf = codec.getInputBuffer(inIdx)
          inputBuf?.clear()
          inputBuf?.put(nv12)
          val ptsUs = ((frame.timestampMs - baseTimeMs).coerceAtLeast(idx * 41L)) * 1000L
          codec.queueInputBuffer(inIdx, 0, nv12.size, ptsUs, 0)
        }
        drainEncoder(false)
      }
      drainEncoder(true)
      outFile.takeIf { it.exists() && it.length() > 1024 }
    } catch (_: Exception) {
      outFile.delete()
      null
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      if (muxerStarted) runCatching { muxer?.stop() }
      runCatching { muxer?.release() }
    }
  }

  private fun decodeRotated(
    frame: BufferedFrame,
    targetW: Int? = null,
    targetH: Int? = null,
  ): Bitmap? {
    val raw = BitmapFactory.decodeByteArray(frame.jpegBytes, 0, frame.jpegBytes.size) ?: return null
    val rotated = if (frame.rotationDeg != 0) {
      val m = Matrix().apply { postRotate(frame.rotationDeg.toFloat()) }
      Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
        if (it != raw) raw.recycle()
      }
    } else {
      raw
    }
    return if (targetW != null && targetH != null && (rotated.width != targetW || rotated.height != targetH)) {
      Bitmap.createScaledBitmap(rotated, targetW, targetH, true).also {
        if (it != rotated) rotated.recycle()
      }
    } else {
      rotated
    }
  }

  private fun imageProxyToFastJpeg(image: ImageProxy, maxDim: Int, quality: Int): ByteArray? {
    return runCatching {
      val yBuffer = image.planes[0].buffer
      val uBuffer = image.planes[1].buffer
      val vBuffer = image.planes[2].buffer
      val ySize = yBuffer.remaining()
      val uSize = uBuffer.remaining()
      val vSize = vBuffer.remaining()
      val nv21 = ByteArray(ySize + uSize + vSize)
      yBuffer.get(nv21, 0, ySize)
      vBuffer.get(nv21, ySize, vSize)
      uBuffer.get(nv21, ySize + vSize, uSize)

      val yuv = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
      val out = ByteArrayOutputStream()
      yuv.compressToJpeg(Rect(0, 0, image.width, image.height), quality, out)
      val rawBytes = out.toByteArray()

      val maxSide = maxOf(image.width, image.height)
      if (maxSide <= maxDim) return@runCatching rawBytes

      val scale = maxDim.toFloat() / maxSide
      val opts = BitmapFactory.Options().apply {
        inSampleSize = if (scale <= 0.5f) 2 else 1
      }
      val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return@runCatching rawBytes
      val scaled = Bitmap.createScaledBitmap(
        bmp,
        (bmp.width * scale).toInt().coerceAtLeast(16),
        (bmp.height * scale).toInt().coerceAtLeast(16),
        true,
      )
      if (scaled != bmp) bmp.recycle()
      val scaledOut = ByteArrayOutputStream()
      scaled.compress(Bitmap.CompressFormat.JPEG, quality, scaledOut)
      scaled.recycle()
      scaledOut.toByteArray()
    }.getOrNull()
  }

  private fun bitmapToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
    val argb = IntArray(width * height)
    bitmap.getPixels(argb, 0, width, 0, 0, width, height)
    val yuv = ByteArray(width * height * 3 / 2)
    var yIndex = 0
    var uvIndex = width * height
    for (j in 0 until height) {
      for (i in 0 until width) {
        val c = argb[j * width + i]
        val r = (c shr 16) and 0xff
        val g = (c shr 8) and 0xff
        val b = c and 0xff
        val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
        yuv[yIndex++] = y.coerceIn(0, 255).toByte()
        if (j % 2 == 0 && i % 2 == 0 && uvIndex + 1 < yuv.size) {
          val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
          val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
          yuv[uvIndex++] = u.coerceIn(0, 255).toByte()
          yuv[uvIndex++] = v.coerceIn(0, 255).toByte()
        }
      }
    }
    return yuv
  }
}
