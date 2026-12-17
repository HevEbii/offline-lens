package io.github.hevebii.offlinelens

/** An AI the app can download and run on the phone. */
data class AiModel(
  val id: String,
  val displayName: String,
  val fileName: String,
  val url: String,
  /** Size in bytes, used to show progress and to check free space before downloading. */
  val sizeBytes: Long,
  /** Phones with less memory than this get a gentle warning before downloading. */
  val recommendedRamGb: Int,
)

object AiModels {
  // Google's Gemma 4 E2B, prepared for LiteRT-LM. Sees photos, open license (Apache 2.0),
  // no sign-in needed. Pinned to one version so every phone gets the same file.
  val GEMMA_4_E2B =
    AiModel(
      id = "gemma-4-e2b",
      displayName = "Gemma 4",
      fileName = "gemma-4-E2B-it.litertlm",
      url =
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/" +
          "7fa1d78473894f7e736a21d920c3aa80f950c0db/gemma-4-E2B-it.litertlm",
      sizeBytes = 2_588_147_712L,
      recommendedRamGb = 6,
    )

  val DEFAULT = GEMMA_4_E2B
  val ALL = listOf(GEMMA_4_E2B)
}
