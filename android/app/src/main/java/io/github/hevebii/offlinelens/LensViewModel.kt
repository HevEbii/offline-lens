package io.github.hevebii.offlinelens

import android.app.ActivityManager
import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Phase { SETUP, DOWNLOADING, PREPARING, READY }

data class Turn(
  val id: Long,
  val question: String,
  val answer: String? = null,
  val isError: Boolean = false,
  val startedAt: Long = System.currentTimeMillis(),
)

data class UiState(
  val phase: Phase = Phase.SETUP,
  val loaded: Long = 0,
  val total: Long = AiModels.DEFAULT.sizeBytes,
  val waitingForNetwork: Boolean = false,
  val statusText: String = "",
  val setupError: String? = null,
  val photo: Photo? = null,
  val turns: List<Turn> = emptyList(),
  val busy: Boolean = false,
  val usingGpu: Boolean = true,
  val lowMemory: Boolean = false,
  val update: AppUpdate? = null,
  val notice: String? = null,
)

class LensViewModel(app: Application) : AndroidViewModel(app) {
  private val model = AiModels.DEFAULT
  private val downloader = ModelDownloader(app)
  private val engine = AiEngine(app)
  private val _state = MutableStateFlow(UiState(lowMemory = totalRamGb(app) < model.recommendedRamGb))
  val state: StateFlow<UiState> = _state

  private var pollJob: Job? = null
  private var askJob: Job? = null
  private var nextId = 1L

  init {
    when (downloader.state(model)) {
      is ModelDownloader.State.Done -> prepare()
      is ModelDownloader.State.Running -> watchDownload()
      else -> Unit
    }
    viewModelScope.launch {
      val found = UpdateChecker.check(BuildConfig.VERSION_CODE)
      if (found != null) _state.update { it.copy(update = found) }
    }
  }

  // ---------- setup ----------

  fun startDownload() {
    val free = downloader.freeBytes()
    if (!ModelDownloader.hasEnoughSpace(free, model)) {
      val needGb = "%.1f".format((model.sizeBytes + 300L * 1024 * 1024) / 1e9)
      val haveGb = "%.1f".format(free / 1e9)
      _state.update {
        it.copy(setupError = "The AI needs about $needGb GB of free space, and your phone has $haveGb GB free. Free up some space, then try again.")
      }
      return
    }
    downloader.start(model)
    watchDownload()
  }

  fun cancelDownload() {
    pollJob?.cancel()
    downloader.cancel(model)
    _state.update { it.copy(phase = Phase.SETUP, loaded = 0) }
  }

  private fun watchDownload() {
    pollJob?.cancel()
    _state.update { it.copy(phase = Phase.DOWNLOADING, setupError = null) }
    pollJob =
      viewModelScope.launch {
        while (true) {
          when (val s = withContext(Dispatchers.IO) { downloader.state(model) }) {
            is ModelDownloader.State.Running ->
              _state.update { it.copy(loaded = s.loaded, total = s.total, waitingForNetwork = s.waitingForNetwork) }
            is ModelDownloader.State.Done -> {
              _state.update { it.copy(loaded = it.total) }
              prepare()
              return@launch
            }
            is ModelDownloader.State.Failed -> {
              _state.update { it.copy(phase = Phase.SETUP, setupError = s.message) }
              return@launch
            }
            ModelDownloader.State.NotStarted -> {
              _state.update { it.copy(phase = Phase.SETUP) }
              return@launch
            }
          }
          delay(700)
        }
      }
  }

  fun prepare() {
    _state.update { it.copy(phase = Phase.PREPARING, setupError = null, statusText = "Getting the AI ready…") }
    viewModelScope.launch {
      try {
        engine.load(downloader.modelFile(model))
        _state.update { it.copy(phase = Phase.READY, usingGpu = engine.usingGpu) }
      } catch (t: Throwable) {
        Log.e("OfflineLens", "Could not start the AI", t)
        _state.update { it.copy(phase = Phase.SETUP, setupError = friendlyStartError(t)) }
      }
    }
  }

  fun isDownloaded() = downloader.isDownloaded(model)

  fun downloadAgain() {
    viewModelScope.launch {
      engine.close()
      downloader.delete(model)
      startDownload()
    }
  }

  // ---------- photo and questions ----------

  fun usePhoto(uri: Uri) {
    if (_state.value.busy) stop()
    viewModelScope.launch {
      try {
        val photo = withContext(Dispatchers.IO) { Photos.load(getApplication(), uri) }
        engine.resetConversation()
        _state.update { it.copy(photo = photo, turns = emptyList()) }
      } catch (t: Throwable) {
        Log.e("OfflineLens", "Could not read photo", t)
        say("Couldn't read that photo. Try taking a new one or picking a different picture.")
      }
    }
  }

  fun ask(question: String) {
    val q = question.trim()
    if (q.isEmpty() || _state.value.busy) return
    val photo = _state.value.photo
    if (photo == null) {
      say("Take a photo or pick one from your gallery first.")
      return
    }
    val turn = Turn(nextId++, q)
    _state.update { it.copy(turns = it.turns + turn, busy = true) }
    askJob =
      viewModelScope.launch {
        val (answer, isError) =
          try {
            val text = engine.ask(photo.forAi, q)
            (text.ifBlank { if (stopped) "Stopped." else "No answer this time. Try asking in a different way." }) to false
          } catch (t: Throwable) {
            Log.e("OfflineLens", "Answer failed", t)
            friendlyAskError(t) to true
          }
        stopped = false
        _state.update { s ->
          s.copy(
            busy = false,
            usingGpu = engine.usingGpu,
            turns = s.turns.map { if (it.id == turn.id) it.copy(answer = answer, isError = isError) else it },
          )
        }
      }
  }

  private var stopped = false

  fun stop() {
    stopped = true
    engine.cancel()
  }

  fun clear() {
    if (_state.value.busy) stop()
    viewModelScope.launch {
      engine.resetConversation()
      _state.update { it.copy(photo = null, turns = emptyList()) }
    }
  }

  fun say(text: String?) = _state.update { it.copy(notice = text) }

  fun dismissUpdate() = _state.update { it.copy(update = null) }

  override fun onCleared() {
    engine.cancel()
  }

  // ---------- plain-language errors ----------

  private fun friendlyStartError(t: Throwable): String {
    val msg = (t.message ?: t.toString())
    return when {
      t is OutOfMemoryError || Regex("memory|alloc|OOM", RegexOption.IGNORE_CASE).containsMatchIn(msg) ->
        "Your phone ran out of memory starting the AI. Close some other apps, then tap Try again."
      Regex("not found|No such file|open|corrupt|invalid|magic", RegexOption.IGNORE_CASE).containsMatchIn(msg) ->
        "The AI file looks damaged. Tap Download again to get a fresh copy."
      else ->
        "The AI couldn't start on this phone. Close the app, open it again, and tap Try again."
    }
  }

  private fun friendlyAskError(t: Throwable): String {
    val msg = (t.message ?: t.toString())
    return when {
      t is OutOfMemoryError || Regex("memory|alloc|OOM", RegexOption.IGNORE_CASE).containsMatchIn(msg) ->
        "Your phone ran out of memory. Close some other apps, then try again."
      else ->
        "Sorry, the AI had a problem with that. Please try again. If it keeps happening, close the app and open it again."
    }
  }

  companion object {
    fun totalRamGb(app: Application): Double {
      val info = ActivityManager.MemoryInfo()
      app.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
      return info.totalMem / 1e9
    }
  }
}
