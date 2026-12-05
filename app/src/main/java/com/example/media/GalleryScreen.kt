package com.example.media

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import com.example.settings.GlassChip
import com.example.ui.glass.GlassButton
import com.example.ui.glass.GlassPill
import com.example.ui.glass.GlassSurface
import com.example.ui.icons.SfLivePhotoIcon
import com.example.ui.theme.IosRed
import com.example.ui.theme.IosYellow
import com.example.ui.theme.SoftCamBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.io.File

enum class LiveEffectMode(val label: String) {
  LIVE("Live"),
  LOOP("Loop"),
  BOUNCE("Bounce"),
  LONG_EXPOSURE("Long Exposure"),
}

@Composable
fun GalleryScreen(
  items: List<SoftCamMediaItem>,
  onExtractLiveMp4: suspend (Uri) -> File?,
  onBuildLongExposure: suspend (File) -> Bitmap?,
  onShare: (SoftCamMediaItem) -> Unit,
  onDelete: (SoftCamMediaItem) -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onClose)

  val pagerState = rememberPagerState(pageCount = { items.size.coerceAtLeast(1) })
  val currentItem = items.getOrNull(pagerState.currentPage)

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(SoftCamBlack)
      .testTag("gallery_screen"),
  ) {
    if (items.isEmpty()) {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          SfLivePhotoIcon(active = true, tint = TextSecondary, size = 44.dp)
          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = stringResource(R.string.gallery_empty),
            color = TextSecondary,
            fontSize = 15.sp,
          )
        }
      }
    } else {
      HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
      ) { page ->
        val item = items[page]
        MediaPagerItemView(
          item = item,
          onExtractLiveMp4 = onExtractLiveMp4,
          onBuildLongExposure = onBuildLongExposure,
        )
      }
    }

    // Top bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .align(Alignment.TopCenter),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      GlassButton(onClick = onClose, modifier = Modifier.testTag("gallery_back_button")) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_close),
          tint = TextPrimary,
        )
      }

      GlassPill {
        Text(
          text = currentItem?.displayName ?: stringResource(R.string.gallery_title),
          color = TextPrimary,
          fontSize = 13.sp,
          fontWeight = FontWeight.Medium,
        )
      }

      Spacer(modifier = Modifier.size(48.dp))
    }

    // Bottom action bar
    if (currentItem != null) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 24.dp, vertical = 18.dp)
          .align(Alignment.BottomCenter),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        GlassButton(onClick = { onShare(currentItem) }, modifier = Modifier.testTag("gallery_share_button")) {
          Icon(
            imageVector = Icons.Rounded.Share,
            contentDescription = stringResource(R.string.cd_share),
            tint = TextPrimary,
          )
        }

        if (currentItem.isMotionPhoto) {
          GlassPill(tintAlpha = 0.45f) {
            SfLivePhotoIcon(active = true, tint = IosYellow, size = 16.dp)
            Text(
              text = stringResource(R.string.gallery_live_hint),
              color = TextPrimary,
              fontSize = 11.sp,
            )
          }
        }

        GlassButton(
          onClick = { onDelete(currentItem) },
          modifier = Modifier.testTag("gallery_delete_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = stringResource(R.string.cd_delete),
            tint = IosRed,
          )
        }
      }
    }
  }
}

@Composable
private fun MediaPagerItemView(
  item: SoftCamMediaItem,
  onExtractLiveMp4: suspend (Uri) -> File?,
  onBuildLongExposure: suspend (File) -> Bitmap?,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var liveMode by remember(item.uri) { mutableStateOf(LiveEffectMode.LIVE) }
  var isPlayingLive by remember(item.uri) { mutableStateOf(false) }
  var extractedMp4 by remember(item.uri) { mutableStateOf<File?>(null) }
  var longExposureBitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }

  LaunchedEffect(item.uri, item.isMotionPhoto) {
    if (item.isMotionPhoto) {
      extractedMp4 = onExtractLiveMp4(item.uri)
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .pointerInput(item.uri, item.isMotionPhoto, liveMode, extractedMp4) {
        detectTapGestures(
          onLongPress = {
            if (item.isMotionPhoto && extractedMp4 != null && liveMode != LiveEffectMode.LONG_EXPOSURE) {
              isPlayingLive = true
            }
          },
          onPress = {
            tryAwaitRelease()
            if (liveMode == LiveEffectMode.LIVE) {
              isPlayingLive = false
            }
          },
        )
      },
    contentAlignment = Alignment.Center,
  ) {
    if (item.isVideo) {
      VideoPlayerSurface(uri = item.uri, isLooping = false)
    } else if (liveMode == LiveEffectMode.LONG_EXPOSURE && longExposureBitmap != null) {
      Image(
        bitmap = longExposureBitmap!!.asImageBitmap(),
        contentDescription = item.displayName,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      AsyncImage(
        model = item.uri,
        contentDescription = item.displayName,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )

      val shouldPlayMotion = item.isMotionPhoto && extractedMp4 != null &&
        (isPlayingLive || liveMode == LiveEffectMode.LOOP || liveMode == LiveEffectMode.BOUNCE)

      AnimatedVisibility(
        visible = shouldPlayMotion,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
      ) {
        extractedMp4?.let { mp4 ->
          VideoPlayerSurface(
            uri = Uri.fromFile(mp4),
            isLooping = liveMode == LiveEffectMode.LOOP || liveMode == LiveEffectMode.BOUNCE,
            playbackSpeed = if (liveMode == LiveEffectMode.BOUNCE) 0.85f else 1.0f,
          )
        }
      }
    }

    if (item.isMotionPhoto) {
      Row(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(bottom = 86.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        LiveEffectMode.entries.forEach { effect ->
          GlassChip(
            label = effect.label,
            selected = liveMode == effect,
            onClick = {
              liveMode = effect
              isPlayingLive = effect == LiveEffectMode.LOOP || effect == LiveEffectMode.BOUNCE
              if (effect == LiveEffectMode.LONG_EXPOSURE && longExposureBitmap == null) {
                scope.launch {
                  val mp4 = extractedMp4 ?: onExtractLiveMp4(item.uri)?.also { extractedMp4 = it }
                  if (mp4 != null) {
                    longExposureBitmap = onBuildLongExposure(mp4)
                  }
                }
              }
            },
          )
        }
      }
    }

    if (item.isVideo) {
      GlassSurface(
        shape = RoundedCornerShape(999.dp),
        tintAlpha = 0.45f,
        modifier = Modifier
          .align(Alignment.TopCenter)
          .statusBarsPadding()
          .padding(top = 66.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = IosYellow, modifier = Modifier.size(16.dp))
          Text("VIDEO", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
private fun VideoPlayerSurface(
  uri: Uri,
  isLooping: Boolean,
  playbackSpeed: Float = 1.0f,
) {
  val context = LocalContext.current
  val mediaPlayer = remember(uri, isLooping, playbackSpeed) { MediaPlayer() }

  DisposableEffect(uri, isLooping, playbackSpeed) {
    onDispose {
      runCatching {
        if (mediaPlayer.isPlaying) mediaPlayer.stop()
        mediaPlayer.release()
      }
    }
  }

  AndroidView(
    factory = { ctx ->
      TextureView(ctx).apply {
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
          override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
            runCatching {
              mediaPlayer.reset()
              mediaPlayer.setDataSource(context, uri)
              mediaPlayer.setSurface(Surface(st))
              mediaPlayer.isLooping = isLooping
              mediaPlayer.setOnPreparedListener { mp ->
                runCatching {
                  mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
                }
                mp.start()
              }
              mediaPlayer.prepareAsync()
            }
          }

          override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
          override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
          override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
      }
    },
    modifier = Modifier.fillMaxSize(),
  )
}
