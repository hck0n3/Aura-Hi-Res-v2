package iad1tya.echo.music.utils

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Device performance tier derived from CAPABILITY (RAM, CPU cores, the OEM-declared media performance class,
 * the low-RAM flag) — never from brand/model. Used to scale heavy work down on weaker phones (smaller decode
 * buffers, no forced max-bitrate, canvas/visualizer off by default) while leaving capable phones at full.
 */
// Order: weakest -> strongest. ULTRA is a BEHAVIOR-ONLY tier below LOW: compute() never returns it;
// it is surfaced only via PerformanceMode.effectiveTier() when the performance mode is ON. Nothing
// compares DeviceTier by .ordinal, so putting ULTRA first is safe.
enum class DeviceTier { ULTRA, LOW, MID, HIGH }

object DeviceCapabilities {

    @Volatile
    private var cached: DeviceTier? = null

    /** Cached after the first call (capabilities don't change at runtime). */
    fun tier(context: Context): DeviceTier {
        cached?.let { return it }
        return compute(context.applicationContext).also { cached = it }
    }

    private fun compute(context: Context): DeviceTier {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRam = am?.isLowRamDevice == true
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val totalRamMb = runCatching {
            val mi = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            ((mi.totalMem) / (1024L * 1024L)).toInt()
        }.getOrDefault(0) // 0 = unknown → don't penalize on this signal alone
        // Android 12+ vendors may declare a media performance class (0 = none/unknown).
        val perfClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.VERSION.MEDIA_PERFORMANCE_CLASS
        } else {
            0
        }
        return classify(lowRam = lowRam, totalRamMb = totalRamMb, cores = cores, perfClass = perfClass)
    }

    /** Pure, for tests (registry row 898): the tier from the four signals [compute] reads. */
    internal fun classify(lowRam: Boolean, totalRamMb: Int, cores: Int, perfClass: Int): DeviceTier {
        // RAM is the primary signal — but MemoryInfo.totalMem reports PHYSICAL ram minus kernel/reserved
        // carveouts, so a nominal 4 GB phone reports ~3.6–3.9 GB and a 6 GB phone ~5.5–5.8 GB. Thresholds
        // are set against those REPORTED values (not the nominal capacity). Cores are only a fallback when RAM
        // is unknown — availableProcessors() counts ONLINE cores (big cores get parked), so it must never
        // DEMOTE a high-RAM device, or a flagship could lock to MID just because cores were parked at startup.
        return when {
            lowRam -> DeviceTier.LOW
            // Genuinely low-end only (~3 GB and below, reported). A nominal 4 GB phone reports ~3.6-3.9 GB and
            // must land in MID so it keeps the home carousels + full experience (perf-mode is NOT auto-forced on
            // MID). The old 4300 threshold mis-tagged ~4 GB phones as LOW → perf-mode ON → carousels stripped on
            // capable devices ("los carruseles no salen en dispositivos que no son gama baja").
            totalRamMb in 1..3072 -> DeviceTier.LOW           // ~3 GB and below (reported) = genuinely low-end
            totalRamMb in 1..6800 -> DeviceTier.MID           // ~4-6 GB phones
            totalRamMb > 6800 -> DeviceTier.HIGH              // 8 GB+ flagships (RAM is enough on its own)
            // RAM unknown (0): fall back to core count + the OEM media-performance class.
            cores <= 4 -> DeviceTier.LOW
            cores <= 6 || perfClass in 1..30 -> DeviceTier.MID
            else -> DeviceTier.HIGH
        }
    }

    // ── Row 1383: the «light effects» tier (owner 2026-12-16: «la probé en un S10 y va lento… lo más optimizado posible
    // para cualquier dispositivo») ────────────────────────────────────────────────────────────────────────────────────
    // RAM alone puts a 2019 phone with 8 GB (Galaxy S10, Exynos 9820 / Mali-G76) in HIGH next to a 2024 flagship. This is a
    // second, independent reading of the GPU's generation, from two documented signals:
    //  · Build.VERSION.MEDIA_PERFORMANCE_CLASS (API 31+, 0 = not declared): ≥ 31 (S) is a vendor-declared modern device;
    //  · PackageManager.FEATURE_VULKAN_HARDWARE_VERSION ≥ 1.3 (0x403000, VK_MAKE_API_VERSION(0, 1, 3, 0)): a 2022+ GPU driver.
    // A MID / HIGH phone with neither is «light»: the same screens and elements, cheaper rendering (see LeanMode.kt
    // rememberAuraLightEffects and docs/UI_INVENTORY.md, annex 2026-12-16). LOW is left to the Modo alto rendimiento, which
    // it already switches on by itself. Computed once per process, like [tier].

    @Volatile
    private var light: Boolean? = null

    /** True on a MID / HIGH phone whose GPU generation is not proven modern (row 1383). Cached. */
    fun lightEffects(context: Context): Boolean {
        light?.let { return it }
        val app = context.applicationContext
        val perfClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
        val vulkan13 = runCatching {
            app.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, VULKAN_1_3)
        }.getOrDefault(false)
        return classifyLight(tier(app), perfClass, vulkan13).also { light = it }
    }

    /** The cached answer of [lightEffects], false before it was first asked (for draw code with no Context). */
    fun lightEffectsCached(): Boolean = light == true

    /** Pure, for tests (row 1383). */
    internal fun classifyLight(tier: DeviceTier, perfClass: Int, vulkan13: Boolean): Boolean =
        (tier == DeviceTier.MID || tier == DeviceTier.HIGH) && perfClass < Build.VERSION_CODES.S && !vulkan13

    /** VK_MAKE_API_VERSION(0, 1, 3, 0). */
    internal const val VULKAN_1_3 = 0x403000
}
