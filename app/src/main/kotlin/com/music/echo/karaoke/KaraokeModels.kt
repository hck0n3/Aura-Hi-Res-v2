package iad1tya.echo.music.karaoke

/**
 * The three vocal-removal models the user can pick (owner 2026-12-02: «añádelos, los que el usuario elija, y advierte al
 * usuario de sus exigencias»). Adapted from limusic `crates/karaoke/src/models.rs` (GPL-3.0): same files, same pinned size
 * and SHA-256, same MDX parameters (UVR's `model_data.json` for each file — another `nFft` puts every frequency in the wrong
 * place). The models are UVR's (Ultimate Vocal Remover, Anjok07 and aufr33, MIT), downloaded only when the user asks.
 *
 * [ramMb] and [desktopSpeed] are limusic's measurements on a desktop processor (i5-8400, 2 threads, 60 s of audio):
 * the RAM the separation takes and its time as a share of the song's length. A phone is slower; the screen says so.
 */
enum class KaraokeModel(
    val key: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    val params: MdxParams,
    /** True when the model's output is the VOCALS (the instrumental is then the mix minus them). */
    val outputsVocals: Boolean,
    val ramMb: Int,
    val desktopSpeed: Float,
) {
    LIGHT(
        key = "light",
        fileName = "UVR_MDXNET_3_9662.onnx",
        url = MODEL_BASE_URL + "UVR_MDXNET_3_9662.onnx",
        sizeBytes = 29_704_436L,
        sha256 = "e02220e80d8253f4c2209f8924298b2b686bbdf2868b788ff5500fb9bd94aadc",
        params = MdxParams(nFft = 6144, hop = 1024, dimF = 2048, dimT = 256, compensate = 1.035f),
        outputsVocals = true,
        ramMb = 1200,
        desktopSpeed = 0.43f,
    ),
    BALANCED(
        key = "balanced",
        fileName = "UVR-MDX-NET-Inst_Main.onnx",
        url = MODEL_BASE_URL + "UVR-MDX-NET-Inst_Main.onnx",
        sizeBytes = 52_786_726L,
        sha256 = "8ab401dfe4a548b87deb64f975294bd56ff946aa32903f53b4b24bb13b2cce1e",
        params = MdxParams(nFft = 5120, hop = 1024, dimF = 2048, dimT = 256, compensate = 1.025f),
        outputsVocals = false,
        ramMb = 1800,
        desktopSpeed = 0.86f,
    ),
    BEST(
        key = "best",
        fileName = "UVR-MDX-NET-Inst_HQ_3.onnx",
        url = MODEL_BASE_URL + "UVR-MDX-NET-Inst_HQ_3.onnx",
        sizeBytes = 66_759_214L,
        sha256 = "317554b07fe1ea5279a77f2b1520a41ea4b93432560c4ffd08792c30fddf9adc",
        params = MdxParams(nFft = 6144, hop = 1024, dimF = 3072, dimT = 256, compensate = 1.022f),
        outputsVocals = false,
        ramMb = 2700,
        desktopSpeed = 1.37f,
    );

    /** The instrumentals a model made are cached under its file, so replacing a model never plays the old one's. */
    val cacheTag: String get() = fileName.removeSuffix(".onnx")

    companion object {
        fun fromKey(key: String?): KaraokeModel? = entries.firstOrNull { it.key == key }
    }
}

/** The official source limusic downloads from: the `all_public_uvr_models` release of TRvlvr/model_repo. */
private const val MODEL_BASE_URL = "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/"

/** The model needs this much RAM free on top of the app: below it the separation is refused instead of crashing. */
fun KaraokeModel.fitsMemory(totalRamMb: Long): Boolean = totalRamMb >= ramMb * 2L
