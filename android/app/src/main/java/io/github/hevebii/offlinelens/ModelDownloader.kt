package io.github.hevebii.offlinelens

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.core.content.edit
import java.io.File

/**
 * Downloads the AI with Android's own download manager, so it keeps going (and resumes after a
 * dropped connection) even if the app is closed. The file is kept in the app's private folder and
 * is removed if the app is uninstalled.
 */
class ModelDownloader(private val context: Context) {
  private val dm = context.getSystemService(DownloadManager::class.java)
  private val prefs = context.getSharedPreferences("download", Context.MODE_PRIVATE)

  sealed interface State {
    data object NotStarted : State
    data class Running(val loaded: Long, val total: Long, val waitingForNetwork: Boolean) : State
    data object Done : State
    data class Failed(val message: String) : State
  }

  private fun dir(): File =
    File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }

  fun modelFile(model: AiModel) = File(dir(), model.fileName)

  fun isDownloaded(model: AiModel): Boolean {
    val f = modelFile(model)
    return f.exists() && f.length() > 0 && prefs.getBoolean("done_${model.id}", false)
  }

  fun freeBytes(): Long = try { StatFs(dir().path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

  fun start(model: AiModel) {
    cancel(model)
    modelFile(model).delete()
    val request =
      DownloadManager.Request(Uri.parse(model.url))
        .setTitle("Offline Lens AI")
        .setDescription("Downloading ${model.displayName} (one time only)")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        .setDestinationInExternalFilesDir(context, null, "models/${model.fileName}")
        .setAllowedOverMetered(true)
        .setAllowedOverRoaming(false)
    val id = dm.enqueue(request)
    prefs.edit {
      putLong("id_${model.id}", id)
      putBoolean("done_${model.id}", false)
    }
  }

  fun cancel(model: AiModel) {
    val id = prefs.getLong("id_${model.id}", -1)
    if (id >= 0) dm.remove(id)
    prefs.edit { remove("id_${model.id}") }
  }

  fun delete(model: AiModel) {
    cancel(model)
    modelFile(model).delete()
    prefs.edit { putBoolean("done_${model.id}", false) }
  }

  fun state(model: AiModel): State {
    if (isDownloaded(model)) return State.Done
    val id = prefs.getLong("id_${model.id}", -1)
    if (id < 0) return State.NotStarted
    dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
      if (c == null || !c.moveToFirst()) return State.NotStarted
      val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
      val loaded = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
      val total =
        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 }
          ?: model.sizeBytes
      val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
      return when (status) {
        DownloadManager.STATUS_SUCCESSFUL -> {
          prefs.edit { putBoolean("done_${model.id}", true) }
          State.Done
        }
        DownloadManager.STATUS_FAILED -> {
          prefs.edit { remove("id_${model.id}") }
          dm.remove(id)
          State.Failed(failMessage(reason))
        }
        DownloadManager.STATUS_PAUSED -> State.Running(loaded, total, waitingForNetwork = true)
        else -> State.Running(loaded, total, waitingForNetwork = false)
      }
    }
  }

  private fun failMessage(reason: Int): String =
    when (reason) {
      DownloadManager.ERROR_INSUFFICIENT_SPACE ->
        "There isn't enough free space on your phone. Free up some space, then tap Try again."
      DownloadManager.ERROR_DEVICE_NOT_FOUND ->
        "Your phone's storage isn't available right now. Restart the phone, then tap Try again."
      else ->
        "The download stopped. Check that you're on Wi-Fi or mobile data, then tap Try again. " +
          "You only need internet for this first download."
    }

  companion object {
    fun hasEnoughSpace(free: Long, model: AiModel) = free > model.sizeBytes + 300L * 1024 * 1024
  }
}

