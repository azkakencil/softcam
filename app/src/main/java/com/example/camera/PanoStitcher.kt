package com.example.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stitches sequential horizontal panorama strips with soft overlap feathering.
 */
@Singleton
class PanoStitcher @Inject constructor() {

  fun stitchHorizontal(frames: List<Bitmap>): Bitmap? {
    if (frames.isEmpty()) return null
    if (frames.size == 1) return frames.first()

    val frameHeight = frames.minOf { it.height }
    val normalized = frames.map { bmp ->
      if (bmp.height == frameHeight) bmp
      else Bitmap.createScaledBitmap(
        bmp,
        (bmp.width * (frameHeight.toFloat() / bmp.height)).toInt().coerceAtLeast(1),
        frameHeight,
        true,
      )
    }

    val overlapPx = (normalized.first().width * 0.24f).toInt().coerceAtLeast(12)
    val totalWidth = normalized.sumOf { it.width } - overlapPx * (normalized.size - 1)
    val out = Bitmap.createBitmap(totalWidth.coerceAtLeast(1), frameHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)

    var cursorX = 0
    normalized.forEachIndexed { index, frame ->
      if (index == 0) {
        canvas.drawBitmap(frame, 0f, 0f, null)
        cursorX += frame.width - overlapPx
      } else {
        val feathered = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
        val fCanvas = Canvas(feathered)
        fCanvas.drawBitmap(frame, 0f, 0f, null)

        val alphaPaint = Paint().apply {
          xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
          shader = LinearGradient(
            0f,
            0f,
            overlapPx.toFloat(),
            0f,
            0x00000000,
            0xFF000000.toInt(),
            Shader.TileMode.CLAMP,
          )
        }
        fCanvas.drawRect(0f, 0f, overlapPx.toFloat(), frame.height.toFloat(), alphaPaint)

        val solidPaint = Paint().apply {
          xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER)
        }
        if (frame.width > overlapPx) {
          fCanvas.drawRect(
            overlapPx.toFloat(),
            0f,
            frame.width.toFloat(),
            frame.height.toFloat(),
            solidPaint,
          )
        }

        canvas.drawBitmap(feathered, cursorX.toFloat(), 0f, null)
        feathered.recycle()
        cursorX += frame.width - overlapPx
      }
    }
    return out
  }
}
