package io.github.hevebii.offlinelens

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.edit
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Runs the AI on the phone with Google's LiteRT-LM. It tries the graphics chip first (fast) and
 * falls back to the phone's processor if the graphics chip can't run it, remembering what worked.
 *
 * One conversation is kept per photo, so follow-up questions remember earlier answers.
 */
class AiEngine(private val context: Context) {
  private val prefs = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
  // All work with the AI happens on one background thread, one step at a time.
  private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

  private var engine: Engine? = null
  private var modelPath: String? = null
  private var conversation: Conversation? = null
  private var imageSent = false
  @Volatile private var cancelled = false

  /** True when the AI runs on the graphics chip, false on the processor ("safe mode"). */
  var usingGpu = false
    private set

  val isLoaded get() = engine != null

  suspend fun load(model: File) =
    withContext(thread) {
      if (engine != null && modelPath == model.path) return@withContext
      closeAll()
      modelPath = model.path
      val saved = prefs.getString(KEY_BACKEND, null)
      val tries = if (saved == "cpu") listOf(false) else listOf(true, false)
      var last: Throwable? = null
      for (gpu in tries) {
        try {
          val e = createEngine(model, gpu)
          engine = e
          usingGpu = gpu
          // The first time on this phone, ask one tiny question to make sure this way works,
          // so a problem shows up now and not on the first real question.
          if (saved == null) testRun()
          prefs.edit { putString(KEY_BACKEND, if (gpu) "gpu" else "cpu") }
          return@withContext
        } catch (t: Throwable) {
          Log.w(TAG, "Loading on ${if (gpu) "GPU" else "CPU"} failed", t)
          last = t
          closeAll()
        }
      }
      throw last ?: IllegalStateException("The AI could not start")
    }

  private fun createEngine(model: File, gpu: Boolean): Engine {
    val cache = File(context.filesDir, "ai-cache").apply { mkdirs() }
    val config =
      EngineConfig(
        modelPath = model.path,
        backend = if (gpu) Backend.GPU() else Backend.CPU(),
        visionBackend = if (gpu) Backend.GPU() else Backend.CPU(),
        maxNumTokens = MAX_TOKENS,
        cacheDir = cache.path,
      )
    return Engine(config).also { it.initialize() }
  }

  private fun testRun() {
    val tiny = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFC8C8C8.toInt()) }
    val conv = newConversation()
    try {
      conv.sendMessage(
        Contents.of(Content.ImageBytes(Tga.encode(tiny)), Content.Text("Hi")),
        extraContext = NO_THINKING,
        maxOutputToken = 2,
      )
    } finally {
      conv.close()
    }
  }

  private fun newConversation(): Conversation =
    checkNotNull(engine)
      .createConversation(
        ConversationConfig(
          systemInstruction = Contents.of(SYSTEM),
          samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.4),
        )
      )

  /** Forget earlier questions, for example when a new photo is chosen or Clear is tapped. */
  suspend fun resetConversation() =
    withContext(thread) {
      runCatching { conversation?.close() }
      conversation = null
      imageSent = false
    }

  /**
   * Asks a question about [photo] and returns the whole answer. The photo is only sent with the
   * first question; follow-ups continue the same conversation.
   */
  suspend fun ask(photo: Bitmap, question: String): String =
    withContext(thread) {
      cancelled = false
      try {
        askOnce(photo, question)
      } catch (t: Throwable) {
        if (cancelled) return@withContext ""
        Log.w(TAG, "Answer failed (gpu=$usingGpu)", t)
        if (usingGpu) {
          // The graphics chip failed mid-answer: switch to the processor and try again.
          prefs.edit { putString(KEY_BACKEND, "cpu") }
          val path = checkNotNull(modelPath)
          closeAll()
          engine = createEngine(File(path), gpu = false)
          usingGpu = false
          modelPath = path
        } else {
          // Perhaps the conversation got too long: start it fresh with the photo.
          runCatching { conversation?.close() }
          conversation = null
          imageSent = false
        }
        askOnce(photo, question)
      }
    }

  private fun askOnce(photo: Bitmap, question: String): String {
    val conv = conversation ?: newConversation().also { conversation = it }
    val parts = buildList {
      if (!imageSent) add(Content.ImageBytes(Tga.encode(photo)))
      add(Content.Text(question))
    }
    val reply = conv.sendMessage(Contents.of(parts), extraContext = NO_THINKING, maxOutputToken = MAX_ANSWER)
    imageSent = true
    return reply.toString().trim()
  }

  /** Stops the answer being written. Safe to call from any thread. */
  fun cancel() {
    cancelled = true
    runCatching { conversation?.cancelProcess() }
  }

  private fun closeAll() {
    runCatching { conversation?.close() }
    conversation = null
    imageSent = false
    runCatching { engine?.close() }
    engine = null
  }

  suspend fun close() = withContext(thread) { closeAll() }

  companion object {
    private const val TAG = "OfflineLens"
    private const val KEY_BACKEND = "backend"
    private const val MAX_TOKENS = 4096
    private const val MAX_ANSWER = 768
    private val NO_THINKING: Map<String, Any> = mapOf("enable_thinking" to false)

    private const val SYSTEM =
      "You are Offline Lens, a sharp and friendly assistant that looks at the user's photo. " +
        "Look carefully at the whole image, including small details and any text. " +
        "Describe positions exactly as they appear (top, bottom, left, right). " +
        "Only state what you can clearly see. Do not guess names, brands or apps, and only quote " +
        "text you can actually read. Answer the question directly in one to three short " +
        "sentences, in plain text without markdown. If you are not sure, say so. " +
        "Give more detail only if the user asks for it."
  }
}
