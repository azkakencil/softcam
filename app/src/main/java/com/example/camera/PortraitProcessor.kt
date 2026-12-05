package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Applies soft optical-style background bokeh for Portrait mode using ML Kit Selfie Segmentation.
 */
@Singleton
class PortraitProcessor @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  private val segmenter by lazy {
    val options = SelfieSegmenterOptions.Builder()
      .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
      .build()
    Segmentation.getClient(options)
  }

  suspend fun applyPortraitBokeh(source: Bitmap): Bitmap {
    val maskBitmap = extractSubjectMask(source) ?: return source
    val blurredBg = fastBlurBitmap(source, 22f)

    val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    canvas.drawBitmap(blurredBg, 0f, 0f, null)

    val maskedSubject = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val subCanvas = Canvas(maskedSubject)
    subCanvas.drawBitmap(source, 0f, 0f, null)
    val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    val scaledMask = Bitmap.createScaledBitmap(maskBitmap, source.width, source.height, true)
    subCanvas.drawBitmap(scaledMask, 0f, 0f, maskPaint)

    canvas.drawBitmap(maskedSubject, 0f, 0f, null)
    if (blurredBg != source) blurredBg.recycle()
    maskedSubject.recycle()
    scaledMask.recycle()
    maskBitmap.recycle()
    return result
  }

  private suspend fun extractSubjectMask(bitmap: Bitmap): Bitmap? =
    suspendCancellableCoroutine { cont ->
      val input = InputImage.fromBitmap(bitmap, 0)
      segmenter.process(input)
        .addOnSuccessListener { mask ->
          val w = mask.width
          val h = mask.height
          val buffer = mask.buffer
          buffer.rewind()
          val pixels = IntArray(w * h)
          for (i in 0 until w * h) {
            val conf = buffer.float
            val alpha = ((conf - 0.35f) / 0.45f).coerceIn(0f, 1f)
            val aInt = (alpha * 255).toInt()
            pixels[i] = (aInt shl 24) or 0x00FFFFFF
          }
          val out = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
          cont.resume(out)
        }
        .addOnFailureListener {
          cont.resume(null)
        }
    }

  @Suppress("DEPRECATION")
  private fun fastBlurBitmap(source: Bitmap, radius: Float): Bitmap {
    val scale = 0.25f
    val w = (source.width * scale).toInt().coerceAtLeast(8)
    val h = (source.height * scale).toInt().coerceAtLeast(8)
    val small = Bitmap.createScaledBitmap(source, w, h, true)
    val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      // Hardware-accelerated fallback using RenderScript or software box blur for bitmap output
      // since RenderEffect operates on RenderNode/HardwareRenderer.
    }
    runCatching {
      val rs = RenderScript.create(context)
      val inputAlloc = Allocation.createFromBitmap(rs, small)
      val outputAlloc = Allocation.createTyped(rs, inputAlloc.type)
      val script = ScriptIntrinsicBlur.create(rs, Element.U8_4(rs))
      script.setRadius(radius.coerceIn(1f, 25f))
      script.setInput(inputAlloc)
      script.forEach(outputAlloc)
      outputAlloc.copyTo(output)
      rs.destroy()
    }.onFailure {
      return source
    }
    val upscaled = Bitmap.createScaledBitmap(output, source.width, source.height, true)
    small.recycle()
    output.recycle()
    return upscaled
  }
}
