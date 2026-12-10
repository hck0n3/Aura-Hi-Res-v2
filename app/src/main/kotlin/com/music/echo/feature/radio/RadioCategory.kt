package iad1tya.echo.music.feature.radio

/**
 * Adapted from LUC4N3X/Levyra-deepsound@e9896d6eb642ea86963924f9c63b0218c065d8ab (GPL-3.0)
 * `feature/radio/RadioCategory.kt` — trimmed to the browse chips Aura shows.
 */
enum class RadioCategory(val apiTag: String?) {
    Popular(null),
    Music("music"),
    Rock("rock"),
    Jazz("jazz"),
    News("news"),
    Worldwide(null),
}
