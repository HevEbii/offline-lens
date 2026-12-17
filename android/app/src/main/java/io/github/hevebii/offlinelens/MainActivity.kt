package io.github.hevebii.offlinelens

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hevebii.offlinelens.ui.LensScreen
import io.github.hevebii.offlinelens.ui.LensTheme
import io.github.hevebii.offlinelens.ui.NoticeToast
import io.github.hevebii.offlinelens.ui.OfflineLensTheme
import io.github.hevebii.offlinelens.ui.PhotoViewer
import io.github.hevebii.offlinelens.ui.SetupScreen
import io.github.hevebii.offlinelens.ui.TopBar
import io.github.hevebii.offlinelens.ui.UpdateBanner
import java.io.File

class MainActivity : ComponentActivity() {
  private val vm: LensViewModel by viewModels()
  private var cameraUri: Uri? = null

  private val takePicture =
    registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
      val uri = cameraUri
      if (ok && uri != null) vm.usePhoto(uri)
    }

  private val pickPhoto =
    registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.usePhoto(uri) }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    cameraUri = savedInstanceState?.getString("cameraUri")?.let(Uri::parse)
    if (savedInstanceState == null) handleShare(intent)

    setContent {
      OfflineLensTheme {
        val s by vm.state.collectAsStateWithLifecycle()
        var viewing by remember { mutableStateOf(false) }
        val c = LensTheme.colors
        Box(Modifier.fillMaxSize().background(c.bg)) {
          Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            val (pill, ok, busy) =
              when (s.phase) {
                Phase.SETUP -> Triple("Not set up", false, false)
                Phase.DOWNLOADING -> Triple("Downloading…", false, true)
                Phase.PREPARING -> Triple("Getting ready…", false, true)
                Phase.READY -> Triple(if (s.busy) "Thinking…" else if (s.usingGpu) "Ready offline" else "Ready offline (safe mode)", !s.busy, s.busy)
              }
            TopBar(pill, ok, busy)
            AnimatedVisibility(s.update != null, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
              s.update?.let { u -> UpdateBanner(u.versionName, onUpdate = { openLink(u.downloadUrl) }, onLater = vm::dismissUpdate) }
            }
            AnimatedContent(s.phase == Phase.READY, modifier = Modifier.weight(1f), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { ready ->
              if (ready) {
                LensScreen(
                  s,
                  onCamera = ::openCamera,
                  onGallery = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                  onClear = vm::clear,
                  onAsk = vm::ask,
                  onStop = vm::stop,
                  onOpenPhoto = { viewing = true },
                  modifier = Modifier.imePadding(),
                )
              } else {
                SetupScreen(
                  s,
                  modelSizeText = "%.1f GB".format(AiModels.DEFAULT.sizeBytes / 1e9),
                  canDownloadAgain = vm.isDownloaded(),
                  onDownload = vm::startDownload,
                  onCancel = vm::cancelDownload,
                  onRetry = vm::prepare,
                  onDownloadAgain = vm::downloadAgain,
                )
              }
            }
          }
          NoticeToast(s.notice, onGone = { vm.say(null) }, modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
          val photo = s.photo
          if (viewing && photo != null) PhotoViewer(photo, onClose = { viewing = false })
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleShare(intent)
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    cameraUri?.let { outState.putString("cameraUri", it.toString()) }
  }

  /** A photo shared to Offline Lens from another app. */
  private fun handleShare(intent: Intent?) {
    if (intent?.action != Intent.ACTION_SEND) return
    @Suppress("DEPRECATION")
    val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return
    vm.usePhoto(uri)
  }

  private fun openCamera() {
    val dir = File(cacheDir, "camera").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    cameraUri = uri
    try {
      takePicture.launch(uri)
    } catch (_: Exception) {
      vm.say("Couldn't open the camera. Try picking a photo from your gallery instead.")
    }
  }

  private fun openLink(url: String) {
    try {
      startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
      vm.say("Couldn't open the download. Visit the Offline Lens page on GitHub to get the new version.")
    }
  }
}
