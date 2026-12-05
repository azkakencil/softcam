package com.example.util

import android.view.Choreographer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Monitors UI frame intervals on the main Choreographer loop so glass blur/refraction
 * automatically degrades gracefully if consecutive frame times exceed 16ms.
 */
@Singleton
class FramePerformanceMonitor @Inject constructor() {

  private val _degradedGlass = MutableStateFlow(false)
  val degradedGlass: StateFlow<Boolean> = _degradedGlass.asStateFlow()

  private var lastFrameNanos = 0L
  private var slowFrameStreak = 0
  private var fastFrameStreak = 0
  private var running = false

  private val frameCallback = object : Choreographer.FrameCallback {
    override fun doFrame(frameTimeNanos: Long) {
      if (!running) return
      if (lastFrameNanos > 0L) {
        val deltaMs = (frameTimeNanos - lastFrameNanos) / 1_000_000f
        if (deltaMs > 18.5f) {
          slowFrameStreak++
          fastFrameStreak = 0
          if (slowFrameStreak >= 8 && !_degradedGlass.value) {
            _degradedGlass.value = true
          }
        } else {
          fastFrameStreak++
          slowFrameStreak = 0
          if (fastFrameStreak >= 45 && _degradedGlass.value) {
            _degradedGlass.value = false
          }
        }
      }
      lastFrameNanos = frameTimeNanos
      Choreographer.getInstance().postFrameCallback(this)
    }
  }

  fun start() {
    if (running) return
    running = true
    lastFrameNanos = 0L
    Choreographer.getInstance().postFrameCallback(frameCallback)
  }

  fun stop() {
    running = false
    Choreographer.getInstance().removeFrameCallback(frameCallback)
  }
}
