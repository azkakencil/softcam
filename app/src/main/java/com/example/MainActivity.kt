package com.example

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.camera.CameraViewModel
import com.example.settings.SmoothUiQuality
import com.example.ui.glass.LocalGlassQuality
import com.example.ui.screens.CameraScreen
import com.example.ui.theme.SoftCamTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

  private val viewModel: CameraViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    setContent {
      val state by viewModel.uiState.collectAsStateWithLifecycle()
      val effectiveQuality = when {
        state.settings.smoothUiQuality == SmoothUiQuality.OFF -> SmoothUiQuality.OFF
        state.settings.smoothUiQuality == SmoothUiQuality.REDUCED || state.degradedGlassByPerf ->
          SmoothUiQuality.REDUCED
        else -> SmoothUiQuality.FULL
      }

      SoftCamTheme {
        CompositionLocalProvider(LocalGlassQuality provides effectiveQuality) {
          CameraScreen(viewModel = viewModel, state = state)
        }
      }
    }
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
    return when (keyCode) {
      KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> {
        viewModel.onShutterPressed()
        true
      }
      else -> super.onKeyDown(keyCode, event)
    }
  }
}
