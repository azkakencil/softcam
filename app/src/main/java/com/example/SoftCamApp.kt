package com.example

import android.app.Application
import com.example.camera.CameraProviderPreloader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SoftCamApp : Application() {

  @Inject lateinit var cameraProviderPreloader: CameraProviderPreloader

  override fun onCreate() {
    super.onCreate()
    // Preload ProcessCameraProvider asynchronously at app startup for < 600ms camera launch
    cameraProviderPreloader.preload()
  }
}
