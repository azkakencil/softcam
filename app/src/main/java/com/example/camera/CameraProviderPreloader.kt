package com.example.camera

import android.content.Context
import androidx.camera.lifecycle.ProcessCameraProvider
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class CameraProviderPreloader @Inject constructor(
  @ApplicationContext private val context: Context,
) {
  @Volatile
  private var future: ListenableFuture<ProcessCameraProvider>? = null

  fun preload() {
    if (future == null) {
      future = ProcessCameraProvider.getInstance(context)
    }
  }

  suspend fun awaitProvider(): ProcessCameraProvider {
    val activeFuture = future ?: ProcessCameraProvider.getInstance(context).also { future = it }
    if (activeFuture.isDone) {
      return activeFuture.get()
    }
    return suspendCancellableCoroutine { cont ->
      activeFuture.addListener(
        {
          try {
            cont.resume(activeFuture.get())
          } catch (e: Exception) {
            cont.resumeWithException(e)
          }
        },
        context.mainExecutor,
      )
    }
  }
}
