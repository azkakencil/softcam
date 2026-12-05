package com.example.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.settings.FilterPreset
import com.example.settings.PhotoFormat
import com.example.settings.SmoothPreferencesRepository
import com.example.settings.SmoothSettingsState
import com.example.settings.WatermarkPosition
import com.example.settings.WatermarkStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

data class SoftCamMediaItem(
  val uri: Uri,
  val displayName: String,
  val isVideo: Boolean,
  val isMotionPhoto: Boolean,
  val companionVideoUri: Uri? = null,
  val dateAddedSec: Long = 0L,
)

data class WatermarkRenderConfig(
  val enabled: Boolean,
  val style: WatermarkStyle,
  val text: String,
  val position: WatermarkPosition,
  val showLensBadge: Boolean,
  val showTimestamp: Boolean,
  val glassAlpha: Float,
  val zoomLabel: String,
) {
  companion object {
    fun fromSettings(settings: SmoothSettingsState, zoomLabel: String): WatermarkRenderConfig =
      WatermarkRenderConfig(
        enabled = settings.watermarkEnabled,
        style = settings.watermarkStyle,
        text = settings.watermarkText.ifBlank { "SoftCam" },
        position = settings.watermarkPosition,
        showLensBadge = settings.watermarkShowLensBadge,
        showTimestamp = settings.watermarkShowTimestamp,
        glassAlpha = settings.watermarkGlassAlpha,
        zoomLabel = zoomLabel,
      )
  }
}

@Singleton
class MediaRepository @Inject constructor(
  @ApplicationContext private val context: Context,
  private val preferences: SmoothPreferencesRepository,
) {

  val galleryItemsFlow: Flow<List<SoftCamMediaItem>> =
    preferences.savedMediaUrisFlow.map { uris ->
      withContext(Dispatchers.IO) {
        val loaded = uris.mapNotNull { resolveMediaItem(Uri.parse(it)) }
        if (loaded.isNotEmpty()) loaded else queryOwnedMediaStoreFallback()
      }
    }

  suspend fun saveStillPhoto(
    bitmap: Bitmap,
    format: PhotoFormat,
    filterPreset: FilterPreset,
    displayNamePrefix: String = "IMG",
    watermark: WatermarkRenderConfig? = null,
  ): Uri? = withContext(Dispatchers.IO) {
    val filtered = applyFilterPreset(bitmap, filterPreset)
    val prepared = applyWatermarkIfEnabled(filtered, watermark)
    if (filtered !== bitmap && prepared !== filtered) filtered.recycle()

    val ts = System.currentTimeMillis()
    val useHeif = format == PhotoFormat.HEIF && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    val ext = if (useHeif) "heic" else "jpg"
    val mime = if (useHeif) "image/heic" else "image/jpeg"
    val filename = "${displayNamePrefix}_$ts.$ext"

    val savedUri = if (useHeif) {
      val heicFile = encodeBitmapToHeicFile(prepared, ts)
      if (heicFile != null) {
        insertFileIntoMediaStore(heicFile, filename, mime, isVideo = false).also { heicFile.delete() }
      } else {
        // Graceful fallback to JPEG if device hardware HEVC still encoder is unavailable
        saveJpegBitmap(prepared, "IMG_$ts.jpg")
      }
    } else {
      saveJpegBitmap(prepared, filename)
    }

    if (prepared !== bitmap) prepared.recycle()
    savedUri?.let { preferences.prependMediaUri(it.toString()) }
    savedUri
  }

  /**
   * Saves a Motion Photo JPEG (XMP Container + appended MP4) AND a companion MP4 fallback.
   */
  suspend fun saveMotionPhoto(
    stillBitmap: Bitmap,
    mp4ClipFile: File,
    filterPreset: FilterPreset,
    watermark: WatermarkRenderConfig? = null,
  ): Uri? = withContext(Dispatchers.IO) {
    val filtered = applyFilterPreset(stillBitmap, filterPreset)
    val prepared = applyWatermarkIfEnabled(filtered, watermark)
    if (filtered !== stillBitmap && prepared !== filtered) filtered.recycle()
    val ts = System.currentTimeMillis()

    val jpegOut = ByteArrayOutputStream()
    prepared.compress(Bitmap.CompressFormat.JPEG, 95, jpegOut)
    if (prepared !== stillBitmap) prepared.recycle()
    val jpegBytes = jpegOut.toByteArray()
    val mp4Bytes = runCatching { mp4ClipFile.readBytes() }.getOrNull()

    if (mp4Bytes == null || mp4Bytes.isEmpty()) {
      return@withContext saveStillPhoto(stillBitmap, PhotoFormat.JPEG, filterPreset, watermark = watermark)
    }

    // Write JPEG with XMP MotionPhoto metadata via temp file + ExifInterface, then append MP4 bytes
    val tempMotionFile = File(context.cacheDir, "motion_$ts.jpg")
    FileOutputStream(tempMotionFile).use { it.write(jpegBytes) }

    val xmpXml = buildMotionPhotoXmp(mp4Length = mp4Bytes.size, presentationTimestampUs = 1_500_000L)
    runCatching {
      val exif = ExifInterface(tempMotionFile)
      exif.setAttribute(ExifInterface.TAG_XMP, xmpXml)
      exif.saveAttributes()
    }

    FileOutputStream(tempMotionFile, true).use { out ->
      out.write(mp4Bytes)
    }

    val motionUri = insertFileIntoMediaStore(
      sourceFile = tempMotionFile,
      displayName = "MVIMG_$ts.jpg",
      mimeType = "image/jpeg",
      isVideo = false,
    )
    tempMotionFile.delete()

    // Save companion MP4 fallback in DCIM/SoftCam
    insertFileIntoMediaStore(
      sourceFile = mp4ClipFile,
      displayName = "LIVE_$ts.mp4",
      mimeType = "video/mp4",
      isVideo = true,
    )
    mp4ClipFile.delete()

    motionUri?.let { preferences.prependMediaUri(it.toString()) }
    motionUri
  }

  suspend fun saveRawDngBytes(dngBytes: ByteArray): Uri? = withContext(Dispatchers.IO) {
    val ts = System.currentTimeMillis()
    val tmp = File(context.cacheDir, "RAW_$ts.dng")
    FileOutputStream(tmp).use { it.write(dngBytes) }
    val uri = insertFileIntoMediaStore(tmp, "RAW_$ts.dng", "image/x-adobe-dng", isVideo = false)
    tmp.delete()
    uri?.let { preferences.prependMediaUri(it.toString()) }
    uri
  }

  suspend fun registerVideoUri(uri: Uri) {
    preferences.prependMediaUri(uri.toString())
  }

  suspend fun deleteMedia(uri: Uri): Boolean = withContext(Dispatchers.IO) {
    val deleted = runCatching {
      if (uri.scheme == "content") {
        context.contentResolver.delete(uri, null, null) > 0
      } else {
        File(uri.path ?: "").delete()
      }
    }.getOrDefault(false)
    preferences.removeMediaUri(uri.toString())
    deleted
  }

  fun shareMedia(uri: Uri, isVideo: Boolean) {
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = if (isVideo) "video/mp4" else "image/*"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(Intent.createChooser(intent, "Bagikan dari SoftCam").apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    })
  }

  /**
   * Extracts embedded MP4 from a Motion Photo JPEG into cache for smooth Live Photo playback.
   */
  suspend fun extractEmbeddedMotionMp4(uri: Uri): File? = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
      val mp4Start = findMp4FtypOffset(bytes) ?: return@runCatching null
      val outFile = File(context.cacheDir, "play_live_${uri.hashCode()}.mp4")
      FileOutputStream(outFile).use { it.write(bytes, mp4Start, bytes.size - mp4Start) }
      outFile
    }.getOrNull()
  }

  /**
   * Generates a Long Exposure blended frame from a Motion Photo's embedded MP4 clip.
   */
  suspend fun buildLongExposurePreview(mp4File: File): Bitmap? = withContext(Dispatchers.IO) {
    val retriever = MediaMetadataRetriever()
    runCatching {
      retriever.setDataSource(mp4File.absolutePath)
      val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 2500L
      val sampleCount = 8
      var accBitmap: Bitmap? = null
      val paint = Paint(Paint.ANTI_ALIAS_FLAG)
      for (i in 0 until sampleCount) {
        val timeUs = (durationMs * 1000L * i) / sampleCount
        val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
        val currentAcc = accBitmap
        if (currentAcc == null) {
          accBitmap = frame.copy(Bitmap.Config.ARGB_8888, true)
        } else {
          val canvas = Canvas(currentAcc)
          paint.alpha = (255 / (i + 1)).coerceIn(28, 128)
          canvas.drawBitmap(frame, 0f, 0f, paint)
        }
        frame.recycle()
      }
      accBitmap
    }.also {
      runCatching { retriever.release() }
    }.getOrNull()
  }

  private fun saveJpegBitmap(bitmap: Bitmap, filename: String): Uri? {
    val tmp = File(context.cacheDir, filename)
    FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    val uri = insertFileIntoMediaStore(tmp, filename, "image/jpeg", isVideo = false)
    tmp.delete()
    return uri
  }

  private fun insertFileIntoMediaStore(
    sourceFile: File,
    displayName: String,
    mimeType: String,
    isVideo: Boolean,
  ): Uri? {
    val collection = if (isVideo) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
      } else {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
      }
    } else {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
      } else {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
      }
    }

    val values = ContentValues().apply {
      put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
      put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/SoftCam")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }
    }

    val resolver = context.contentResolver
    val inserted = runCatching { resolver.insert(collection, values) }.getOrNull()
    if (inserted != null) {
      runCatching {
        resolver.openOutputStream(inserted)?.use { out ->
          sourceFile.inputStream().use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
          resolver.update(inserted, done, null, null)
        }
        return inserted
      }
    }

    // Fallback for API 26-28 without WRITE_EXTERNAL_STORAGE permission
    return runCatching {
      val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DCIM), "SoftCam").apply { mkdirs() }
      val dest = File(dir, displayName)
      sourceFile.copyTo(dest, overwrite = true)
      FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
    }.getOrNull()
  }

  private fun resolveMediaItem(uri: Uri): SoftCamMediaItem? {
    return runCatching {
      val resolver = context.contentResolver
      val mime = resolver.getType(uri) ?: ""
      val isVideo = mime.startsWith("video/") || uri.toString().endsWith(".mp4")
      var displayName = uri.lastPathSegment ?: "SoftCam"
      var dateSec = 0L
      resolver.query(
        uri,
        arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED),
        null,
        null,
        null,
      )?.use { cursor ->
        if (!cursor.moveToFirst()) return null
        val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
        val dateIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
        if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
        if (dateIdx >= 0) dateSec = cursor.getLong(dateIdx)
      }
      val isMotion = !isVideo && (displayName.startsWith("MVIMG_") || hasEmbeddedMotionMp4(uri))
      SoftCamMediaItem(
        uri = uri,
        displayName = displayName,
        isVideo = isVideo,
        isMotionPhoto = isMotion,
        dateAddedSec = dateSec,
      )
    }.getOrNull()
  }

  private fun queryOwnedMediaStoreFallback(): List<SoftCamMediaItem> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
    val results = mutableListOf<SoftCamMediaItem>()
    val projection = arrayOf(
      MediaStore.MediaColumns._ID,
      MediaStore.MediaColumns.DISPLAY_NAME,
      MediaStore.MediaColumns.DATE_ADDED,
    )
    val selection = "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?"
    val args = arrayOf(context.packageName)

    runCatching {
      context.contentResolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        projection,
        selection,
        args,
        "${MediaStore.MediaColumns.DATE_ADDED} DESC",
      )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        val dateCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
        while (c.moveToNext()) {
          val id = c.getLong(idCol)
          val name = c.getString(nameCol) ?: "IMG"
          val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
          results += SoftCamMediaItem(
            uri = uri,
            displayName = name,
            isVideo = false,
            isMotionPhoto = name.startsWith("MVIMG_"),
            dateAddedSec = c.getLong(dateCol),
          )
        }
      }
    }
    return results.sortedByDescending { it.dateAddedSec }
  }

  private fun hasEmbeddedMotionMp4(uri: Uri): Boolean {
    return runCatching {
      context.contentResolver.openInputStream(uri)?.use { input ->
        val bytes = input.readBytes()
        findMp4FtypOffset(bytes) != null
      } ?: false
    }.getOrDefault(false)
  }

  private fun findMp4FtypOffset(bytes: ByteArray): Int? {
    // Look for MP4 'ftyp' box header (4-byte size followed by 'ftyp') after JPEG EOI
    for (i in 4 until bytes.size - 8) {
      if (bytes[i] == 'f'.code.toByte() &&
        bytes[i + 1] == 't'.code.toByte() &&
        bytes[i + 2] == 'y'.code.toByte() &&
        bytes[i + 3] == 'p'.code.toByte()
      ) {
        return i - 4
      }
    }
    return null
  }

  private fun buildMotionPhotoXmp(mp4Length: Int, presentationTimestampUs: Long): String {
    return """
      <x:xmpmeta xmlns:x="adobe:ns:meta/">
        <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
          <rdf:Description rdf:about=""
            xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
            xmlns:Container="http://ns.google.com/photos/1.0/container/"
            xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
            GCamera:MotionPhoto="1"
            GCamera:MotionPhotoVersion="1"
            GCamera:MotionPhotoPresentationTimestampUs="$presentationTimestampUs">
            <Container:Directory>
              <rdf:Seq>
                <rdf:li rdf:parseType="Resource">
                  <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/>
                </rdf:li>
                <rdf:li rdf:parseType="Resource">
                  <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$mp4Length" Item:Padding="0"/>
                </rdf:li>
              </rdf:Seq>
            </Container:Directory>
          </rdf:Description>
        </rdf:RDF>
      </x:xmpmeta>
    """.trimIndent()
  }

  private fun encodeBitmapToHeicFile(bitmap: Bitmap, ts: Long): File? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    val outFile = File(context.cacheDir, "heif_$ts.heic")
    val width = (bitmap.width / 2) * 2
    val height = (bitmap.height / 2) * 2
    if (width < 64 || height < 64) return null

    return runCatching {
      val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC)
      val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC, width, height).apply {
        setInteger(
          MediaFormat.KEY_COLOR_FORMAT,
          MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
        )
        setInteger(MediaFormat.KEY_QUALITY, 90)
      }
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      codec.start()

      val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)
      val scaled = if (bitmap.width != width || bitmap.height != height) {
        Bitmap.createScaledBitmap(bitmap, width, height, true)
      } else {
        bitmap
      }
      val nv12 = bitmapToNv12(scaled, width, height)
      if (scaled !== bitmap) scaled.recycle()

      val inIdx = codec.dequeueInputBuffer(20_000)
      if (inIdx >= 0) {
        val inBuf = codec.getInputBuffer(inIdx)
        inBuf?.clear()
        inBuf?.put(nv12)
        codec.queueInputBuffer(inIdx, 0, nv12.size, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
      }

      val info = MediaCodec.BufferInfo()
      var track = -1
      var started = false
      while (true) {
        val outIdx = codec.dequeueOutputBuffer(info, 20_000)
        if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          track = muxer.addTrack(codec.outputFormat)
          muxer.start()
          started = true
        } else if (outIdx >= 0) {
          val outBuf: ByteBuffer? = codec.getOutputBuffer(outIdx)
          if (outBuf != null && info.size > 0 && started) {
            outBuf.position(info.offset)
            outBuf.limit(info.offset + info.size)
            muxer.writeSampleData(track, outBuf, info)
          }
          codec.releaseOutputBuffer(outIdx, false)
          if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
        } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
          break
        }
      }
      codec.stop()
      codec.release()
      if (started) muxer.stop()
      muxer.release()
      outFile.takeIf { it.exists() && it.length() > 512 }
    }.getOrNull()
  }

  private fun bitmapToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
    val argb = IntArray(width * height)
    bitmap.getPixels(argb, 0, width, 0, 0, width, height)
    val yuv = ByteArray(width * height * 3 / 2)
    var yIdx = 0
    var uvIdx = width * height
    for (j in 0 until height) {
      for (i in 0 until width) {
        val c = argb[j * width + i]
        val r = (c shr 16) and 0xff
        val g = (c shr 8) and 0xff
        val b = c and 0xff
        yuv[yIdx++] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte()
        if (j % 2 == 0 && i % 2 == 0 && uvIdx + 1 < yuv.size) {
          yuv[uvIdx++] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
          yuv[uvIdx++] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
        }
      }
    }
    return yuv
  }

  private fun applyFilterPreset(source: Bitmap, preset: FilterPreset): Bitmap {
    if (preset == FilterPreset.ORIGINAL) return source
    val matrix = when (preset) {
      FilterPreset.ORIGINAL -> return source
      FilterPreset.VIVID -> ColorMatrix().apply { setSaturation(1.32f) }
      FilterPreset.WARM_GLASS -> ColorMatrix(
        floatArrayOf(
          1.08f, 0f, 0f, 0f, 8f,
          0f, 1.02f, 0f, 0f, 2f,
          0f, 0f, 0.90f, 0f, -6f,
          0f, 0f, 0f, 1f, 0f,
        ),
      )
      FilterPreset.MONO -> ColorMatrix().apply { setSaturation(0f) }
      FilterPreset.NOIR -> ColorMatrix().apply {
        setSaturation(0f)
        postConcat(
          ColorMatrix(
            floatArrayOf(
              1.35f, 0f, 0f, 0f, -35f,
              0f, 1.35f, 0f, 0f, -35f,
              0f, 0f, 1.35f, 0f, -35f,
              0f, 0f, 0f, 1f, 0f,
            ),
          ),
        )
      }
    }
    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      colorFilter = ColorMatrixColorFilter(matrix)
    }
    canvas.drawBitmap(source, 0f, 0f, paint)
    return out
  }

  private fun applyWatermarkIfEnabled(source: Bitmap, config: WatermarkRenderConfig?): Bitmap {
    if (config == null || !config.enabled) return source
    val out = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
    val canvas = Canvas(out)
    val minDim = minOf(out.width, out.height).toFloat()
    val margin = (minDim * 0.036f).coerceAtLeast(24f)
    val textSize = (minDim * 0.025f).coerceIn(24f, 64f)
    val subTextSize = textSize * 0.80f

    val primaryText = config.text.ifBlank { "SoftCam" }
    val parts = buildList {
      add(primaryText)
      if (config.showLensBadge) add(config.zoomLabel)
      if (config.showTimestamp) {
        val fmt = SimpleDateFormat("dd MMM • HH:mm", Locale.getDefault())
        add(fmt.format(Date()))
      }
    }
    val labelText = parts.joinToString("  •  ")

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFFFFFF.toInt()
      this.textSize = textSize
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      if (config.style == WatermarkStyle.MINIMAL_TEXT) {
        setShadowLayer(textSize * 0.25f, 0f, textSize * 0.08f, 0xBB000000.toInt())
      }
    }

    val textWidth = textPaint.measureText(labelText)
    val fm = textPaint.fontMetrics
    val textHeight = fm.descent - fm.ascent

    if (config.style == WatermarkStyle.MINIMAL_TEXT) {
      val drawX = when (config.position) {
        WatermarkPosition.BOTTOM_LEFT, WatermarkPosition.TOP_LEFT -> margin
        WatermarkPosition.BOTTOM_CENTER -> (out.width - textWidth) / 2f
        WatermarkPosition.BOTTOM_RIGHT, WatermarkPosition.TOP_RIGHT -> out.width - margin - textWidth
      }
      val drawY = when (config.position) {
        WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT -> margin - fm.ascent
        else -> out.height - margin - fm.descent
      }
      canvas.drawText(labelText, drawX, drawY, textPaint)
      return out
    }

    // Fluid Glass floating capsule watermark
    val iconSize = textSize * 1.15f
    val hPad = textSize * 0.95f
    val vPad = textSize * 0.55f
    val iconGap = textSize * 0.50f
    val pillW = hPad * 2f + iconSize + iconGap + textWidth
    val pillH = textHeight + vPad * 2f
    val radius = pillH / 2f

    val left = when (config.position) {
      WatermarkPosition.BOTTOM_LEFT, WatermarkPosition.TOP_LEFT -> margin
      WatermarkPosition.BOTTOM_CENTER -> (out.width - pillW) / 2f
      WatermarkPosition.BOTTOM_RIGHT, WatermarkPosition.TOP_RIGHT -> out.width - margin - pillW
    }
    val top = when (config.position) {
      WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT -> margin
      else -> out.height - margin - pillH
    }
    val rect = RectF(left, top, left + pillW, top + pillH)

    // Soft ambient shadow + glass body
    val bgAlphaInt = (config.glassAlpha.coerceIn(0.2f, 0.85f) * 255).toInt()
    val glassBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = (bgAlphaInt shl 24) or 0x1C1C1E
      setShadowLayer(pillH * 0.28f, 0f, pillH * 0.12f, 0x66000000)
    }
    canvas.drawRoundRect(rect, radius, radius, glassBgPaint)

    // Top specular glass highlight
    val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = LinearGradient(
        rect.left,
        rect.top,
        rect.left,
        rect.bottom,
        0x36FFFFFF,
        0x00FFFFFF,
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawRoundRect(rect, radius, radius, specularPaint)

    // Specular gradient border (0.35 -> 0.08 alpha)
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = (minDim * 0.0022f).coerceIn(1.5f, 4f)
      shader = LinearGradient(
        rect.left,
        rect.top,
        rect.right,
        rect.bottom,
        0x59FFFFFF,
        0x14FFFFFF,
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawRoundRect(rect, radius, radius, borderPaint)

    // Mini yellow concentric SoftCam Live/Aperture emblem
    val cx = left + hPad + iconSize / 2f
    val cy = top + pillH / 2f
    val emblemStroke = (iconSize * 0.11f).coerceAtLeast(2f)
    val emblemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFFD60A.toInt()
      style = Paint.Style.STROKE
      strokeWidth = emblemStroke
    }
    canvas.drawCircle(cx, cy, iconSize * 0.44f, emblemPaint)
    canvas.drawCircle(cx, cy, iconSize * 0.24f, emblemPaint)
    canvas.drawCircle(cx, cy, iconSize * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFFD60A.toInt()
    })

    // Custom text + optional lens/timestamp
    val textX = left + hPad + iconSize + iconGap
    val baseline = cy - (fm.ascent + fm.descent) / 2f
    canvas.drawText(primaryText, textX, baseline, textPaint)

    val suffixParts = buildList {
      if (config.showLensBadge) add(config.zoomLabel)
      if (config.showTimestamp) {
        val fmt = SimpleDateFormat("dd MMM • HH:mm", Locale.getDefault())
        add(fmt.format(Date()))
      }
    }
    if (suffixParts.isNotEmpty()) {
      val primaryW = textPaint.measureText(primaryText)
      val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFD60A.toInt()
        this.textSize = subTextSize
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      }
      val suffix = "  •  " + suffixParts.joinToString("  •  ")
      canvas.drawText(suffix, textX + primaryW, baseline, subPaint)
    }
    return out
  }
}
