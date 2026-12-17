import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.util.Base64
import java.util.Collections
import java.security.KeyStore
import java.security.MessageDigest
import java.net.URL

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(localPropertiesFile.inputStream())
}
plugins {
    id("com.android.application")
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.protobufPlugin)
}

val hasGoogleServicesConfig = file("google-services.json").exists()

if (hasGoogleServicesConfig) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

// ---------------------------------------------------------------------------------------------
// SUPERPOWERED COMMERCIAL LICENCE KEY
//
// Unlike the Last.fm / Tidal / Qobuz values above, this one is a real, paid, per-application
// credential. Superpowered's agreement lets them disable a key they see used by applications with
// no contract — "with or without notice" — and a disabled key does not fail loudly: the engine
// still initializes and still runs, it just quietly stops altering audio. A key pasted into a
// public repository is therefore a single point of failure for EVERY paying customer at once.
//
// So it is NEVER in source. It comes from local.properties (owner's machine) or the
// SUPERPOWERED_LICENSE_KEY environment variable (CI repository secret). A clone gets "" and, at
// runtime, an EQ that is cleanly reported as unavailable instead of a silent placebo.
// ---------------------------------------------------------------------------------------------
val superpoweredLicenseKey: String = run {
    val raw = localProperties.getProperty("SUPERPOWERED_LICENSE_KEY")?.takeIf { it.isNotBlank() }
        ?: System.getenv("SUPERPOWERED_LICENSE_KEY")?.takeIf { it.isNotBlank() }
        ?: ""
    val trimmed = raw.trim()
    // Every Superpowered key is Base64 text. Reject anything that could not survive being written
    // into a generated Java string literal (or reconstructed byte-for-byte at runtime) rather than
    // emitting a BuildConfig that does not compile, or one that compiles into the wrong key.
    if (trimmed.isNotEmpty() && trimmed.any { it.code !in 0x21..0x7E || it == '"' || it == '\\' }) {
        logger.warn(
            "SUPERPOWERED: the configured licence key contains characters outside printable ASCII " +
                "(or a quote/backslash) and was IGNORED. Expected the Base64 key Superpowered issued.",
        )
        ""
    } else {
        trimmed
    }
}

/**
 * SHA-256 (hex, lowercase) of the DER-encoded certificate that will sign RELEASE builds, or null
 * when it cannot be determined at build time.
 *
 * This is the ground truth for the runtime binding: the same bytes Android hands back from
 * `PackageInfo.signingInfo.apkContentsSigners[i].toByteArray()` (see `ApkSignatureVerifier`).
 * Read straight from the keystore that the release signingConfig points at, so it automatically
 * follows whatever key actually signs the build (including the workflow's fallback CI keystore).
 * `SUPERPOWERED_CERT_SHA256` is a manual override for setups where the keystore is not readable
 * during the build.
 */
val releaseSigningCertSha256: String? = run {
    val fromKeystore: String? = runCatching {
        val storeFile = file("keystore/release.keystore")
        if (!storeFile.exists()) return@runCatching null
        val storePassword = (System.getenv("STORE_PASSWORD")
            ?: localProperties.getProperty("STORE_PASSWORD"))?.takeIf { it.isNotBlank() }
            ?: return@runCatching null
        val preferredAlias = (System.getenv("KEY_ALIAS")
            ?: localProperties.getProperty("KEY_ALIAS"))?.takeIf { it.isNotBlank() }
        // JDK 9+ writes PKCS12 by default but older release keystores are JKS; try both.
        var digest: String? = null
        for (type in listOf("PKCS12", "JKS")) {
            digest = runCatching {
                val ks = KeyStore.getInstance(type)
                storeFile.inputStream().use { ks.load(it, storePassword.toCharArray()) }
                val aliases = Collections.list(ks.aliases())
                val alias = preferredAlias?.takeIf { ks.containsAlias(it) && ks.getCertificate(it) != null }
                    ?: aliases.firstOrNull { ks.getCertificate(it) != null }
                    ?: return@runCatching null
                val der = ks.getCertificate(alias)?.encoded ?: return@runCatching null
                MessageDigest.getInstance("SHA-256").digest(der)
                    .joinToString("") { b -> "%02x".format(b) }
            }.getOrNull()
            if (digest != null) break
        }
        digest
    }.getOrNull()

    fromKeystore
        ?: (localProperties.getProperty("SUPERPOWERED_CERT_SHA256") ?: System.getenv("SUPERPOWERED_CERT_SHA256"))
            ?.replace(":", "")?.replace(" ", "")?.trim()?.lowercase()
            ?.takeIf { hex -> hex.length == 64 && hex.all { it in "0123456789abcdef" } }
}

/**
 * XOR the licence key with a keystream derived from the signing certificate's SHA-256.
 *
 * MUST stay byte-for-byte identical to `SuperpoweredLicense.keystream` in
 * `eq/audio/SuperpoweredLicense.kt` — that function is the only thing that can undo this.
 */
fun superpoweredBind(keyBytes: ByteArray, certDigest: ByteArray): ByteArray {
    val out = ByteArray(keyBytes.size)
    var offset = 0
    var counter = 0
    while (offset < keyBytes.size) {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("aura-sp-v1".toByteArray(Charsets.UTF_8))
        md.update(certDigest)
        md.update(
            byteArrayOf(
                (counter ushr 24).toByte(),
                (counter ushr 16).toByte(),
                (counter ushr 8).toByte(),
                counter.toByte(),
            ),
        )
        val block = md.digest()
        var i = 0
        while (i < block.size && offset < keyBytes.size) {
            out[offset] = (keyBytes[offset].toInt() xor block[i].toInt()).toByte()
            offset++
            i++
        }
        counter++
    }
    return out
}

// The transformed blob shipped in RELEASE builds, plus a 32-bit checksum of the ORIGINAL key so the
// runtime can prove it reconstructed the right thing before handing anything to the engine. 32 bits
// of SHA-256 is far too little to recover a key from, and it is never logged.
val superpoweredBoundBlob: String? = run {
    val certHex = releaseSigningCertSha256
    val key = superpoweredLicenseKey
    if (key.isEmpty() || certHex == null) return@run null
    val certDigest = ByteArray(32) { i -> certHex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    Base64.getEncoder().encodeToString(superpoweredBind(key.toByteArray(Charsets.UTF_8), certDigest))
}

val superpoweredKeyChecksum: String =
    if (superpoweredLicenseKey.isEmpty()) {
        ""
    } else {
        MessageDigest.getInstance("SHA-256")
            .digest(superpoweredLicenseKey.toByteArray(Charsets.UTF_8))
            .take(4).joinToString("") { b -> "%02x".format(b) }
    }

// GOLDEN VECTOR. The exact same constants are asserted from the other side by
// `app/src/test/.../SuperpoweredLicenseTest.kt`. `superpoweredBind` above and
// `SuperpoweredLicense.keystream` are two hand-written implementations of one algorithm; if they ever
// drift, every release ships a key that reconstructs into garbage and the ENTIRE user base loses the
// EQ at once, with the app itself unable to tell that anything is wrong. So each side is pinned to
// this vector: break either one and you get a red build, not a silent dead engine.
// Deliberately fails the build (check) — a warning would be read too late.
run {
    val goldenCertHex = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"
    val goldenKey = "AuraGoldenVectorKey-0123456789+/=abcdefgh"
    val goldenBlob = "jtt6qa0FokrPxZizx+797Uuw9+VKqbM6zs3zxiEXCxIE7azZl951bZ8="
    val goldenDigest = ByteArray(32) { i -> goldenCertHex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    val produced = Base64.getEncoder()
        .encodeToString(superpoweredBind(goldenKey.toByteArray(Charsets.UTF_8), goldenDigest))
    check(produced == goldenBlob) {
        "SUPERPOWERED: superpoweredBind no longer matches the golden vector shared with " +
            "SuperpoweredLicenseTest. The app would not be able to reconstruct the licence key it ships. " +
            "Change both sides together or not at all."
    }
}

when {
    superpoweredLicenseKey.isEmpty() -> logger.warn(
        "SUPERPOWERED: no licence key configured (SUPERPOWERED_LICENSE_KEY in local.properties or " +
            "as an environment variable / CI secret). Release builds will ship WITHOUT the DSP engine: " +
            "audio plays untouched and the EQ screen says so. This is expected for forks and clones.",
    )
    superpoweredBoundBlob == null -> logger.warn(
        "SUPERPOWERED: licence key configured but the release signing certificate could not be read " +
            "(app/keystore/release.keystore + STORE_PASSWORD, or SUPERPOWERED_CERT_SHA256). The key will " +
            "be embedded UNBOUND — it still works, but a repackaged clone could reuse it.",
    )
}

android {
    namespace = "iad1tya.echo.music"
    compileSdk = 37
    compileSdkMinor = 1
    ndkVersion = "27.3.13750724"

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.22.1+"
        }
    }


    // Private test build with the subscription gate OFF. Build with `-Pnosub=true` (debug recommended,
    // e.g. `assembleUniversalFossDebug -Pnosub=true`). Gets a distinct applicationId so it installs
    // side-by-side, never checks for updates and is NEVER published as a release — so the public
    // (paid) app's updater never sees it.
    val noSub = project.hasProperty("nosub") && project.property("nosub") == "true"

    defaultConfig {
        // 2026-08-19: renamed from iad1tya.echo.music, kept unchanged since the 0.6.104-era rebrand
        // to "Aura Hi-Res Player". Exhaustive elimination (identical source/deps/build-config/R8-off/
        // signing cert, different account, different network, all still failing) left package-level
        // identity as the only untested variable — and a debug build under a DIFFERENT package name
        // (iad1tya.echo.music.debug) kept resolving streams normally throughout. `namespace` above is
        // deliberately left as iad1tya.echo.music: it only controls the generated R class package,
        // which every .kt file's `package iad1tya.echo.music.*` declaration and R import already
        // matches — renaming it would require touching 100+ files with zero benefit, since nothing
        // external (Google/YouTube's servers, Android's own PackageManager-facing identity) ever sees
        // the Kotlin source package, only applicationId.
        applicationId = if (noSub) "iad1tya.aura.music.dev" else "iad1tya.aura.music"
        if (noSub) versionNameSuffix = "-nosub"
        buildConfigField("Boolean", "REQUIRE_SUBSCRIPTION", (!noSub).toString())
        minSdk = 26
        // Owner decision H18 (docs/plan/DECISIONES_2026-11-24.md): Android 17. Every API 37 behaviour change is listed,
        // affected or not, in registry row 864 (local network permission for the Cast video relay, background audio).
        targetSdk = 37
        // Aura Hi-Res v2 (owner decision, 2026-08-25): fresh public identity 2.0.0 for the new
        // repository/app "Aura Hi-Res v2" — the old published app (iad1tya.echo.music) is frozen
        // and never receives another update. versionCode stays monotonic (never below the last
        // shipped 954) so sideload-install-over-existing keeps working.
        versionCode = 1192
        // BETA 2.0.64-beta3 — SOLO EL DUEÑO (sobre la 2.0.64-beta1 que tiene instalada). Filas 323-328:
        // Pedir música (artista + género, "afro gospel"), cola por patrón con género heredado de la
        // semilla, sonido (protección del altavoz y headroom automático apagados, perfil Aura Hi-Res v3),
        // colores de Aura, canciones no disponibles ocultas/saltadas, batería (captura de audio en
        // segundo plano) y limpieza del registro. Incluye la beta2 preparada y nunca publicada (fila 322)
        // y todo lo de la beta1 (filas 319-321).
        // BETA 2.0.65-beta4 — SOLO EL DUEÑO (sobre la beta3). Filas 380-383: acentos y barra de Ajustes con la portada,
        // pantallas de lista con el ancho real del panel, minirreproductor ancho con «me gusta» y salida de audio.
        // BETA 2.0.65-beta3 — SOLO EL DUEÑO (sobre la beta2). Filas 377-379: barra flotante y reproductor dividido
        // en plegables/tabletas (como Spotify), portada junto a la letra y colores de la portada en Ajustes.
        // BETA 2.0.65-beta2 — SOLO EL DUEÑO (sobre la 2.0.65-beta1 que tiene instalada). Filas 371-376: ancho único
        // de la barra de progreso, Cast y botones que disparaban otra acción, letras con el color de la portada,
        // colores al cambiar de canción (sin parpadeo a la marca, precarga, negro/blanco puros), interfaz Aura en
        // plegable/tableta (riel, panel, héroes, cuadrículas, Inicio) y rotación con el plegable abierto.
        // Incluye todo lo de la beta1 (filas 366-370).
        // BETA 2.0.65-beta11 — SOLO EL DUEÑO (sobre la beta10). Filas 397-401: Cast sigue Canción/Vídeo (vídeo al TV),
        // sin bajón de volumen al cambiar canción↔vídeo, nombre completo en Listas, cola inteligente sin
        // repetidas y descarga con el agente correcto para los enlaces VISIONOS (403 del log).
        // BETA 2.0.65-beta13 — SOLO EL DUEÑO (sobre la beta11). Filas 402-407: ventanas centradas en el plegable,
        // avatar fijo en la cabecera, tarjetas sin hueco, carrusel de Inicio con puntos y «⋯», miniaturas de
        // Biblioteca más grandes en pantalla ancha, borde de portadas más brillante y héroe ancho de
        // álbum/EP/sencillo/lista con la portada entera.
        // BETA 2.0.65-beta14 — SOLO EL DUEÑO (sobre la beta13; incluye las filas 408-421 de la beta13). Filas 422-438: una
        // pausa tuya no la deshace un dispositivo que se conecta, dictado que espera el silencio, Cast con zona táctil de
        // 64 dp, sin conexión con álbumes/listas descargados, ventanas con el color de la portada, listas y carrusel en
        // plegable, «Añadir a lista» legible, sugerencias en listas seguidas, Inicio más personal, Novedades por tu
        // biblioteca, historial borrable, años como rango en Pedir música (comprobado por canción y conservado por la
        // cola), géneros nuevos y subgéneros, segunda opción deslizable y portadas en el listado.
        versionName = "2.0.76-beta7"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true

        // LastFM API keys from GitHub Secrets
//        val lastFmKey = localProperties.getProperty("LASTFM_API_KEY") ?: System.getenv("LASTFM_API_KEY") ?: ""
//        val lastFmSecret = localProperties.getProperty("LASTFM_SECRET") ?: System.getenv("LASTFM_SECRET") ?: ""
        
        // Prefer local.properties / CI secret (keeps keys out of source); fall back to the embedded
        // values so existing release builds keep working. NOTE: a client API key can never be fully
        // hidden from the APK — LastFM keys are designed to be embedded; this is low-severity.
        // takeIf { isNotBlank() } is CRITICAL: the CI workflows set LASTFM_API_KEY=${{ secrets.LASTFM_API_KEY }}.
        // When that GitHub secret is unset/empty, the env var is present but EMPTY (""), and getenv returns ""
        // (not null) — so a plain `?:` would NOT fall through and the released APK shipped an EMPTY Last.fm key
        // → auth.getMobileSession returned error 6 "invalid parameters" → Last.fm login broken for everyone.
        // Treating blank as absent falls through to the embedded working key (Last.fm keys are meant to embed).
        val lastFmKey = localProperties.getProperty("LASTFM_API_KEY")?.takeIf { it.isNotBlank() }
            ?: System.getenv("LASTFM_API_KEY")?.takeIf { it.isNotBlank() }
            ?: "694cbaa17c78202a133eac4656dff651"
        val lastFmSecret = localProperties.getProperty("LASTFM_SECRET")?.takeIf { it.isNotBlank() }
            ?: System.getenv("LASTFM_SECRET")?.takeIf { it.isNotBlank() }
            ?: "a0fdaf6060f19128c4a84f297c71e627"

        buildConfigField("String", "LASTFM_API_KEY", "\"$lastFmKey\"")
        buildConfigField("String", "LASTFM_SECRET", "\"$lastFmSecret\"")

        // Tidal OAuth client id, embedded so the owner never re-pastes it (same pattern as the LastFM
        // keys above). A client id is NOT a secret — Tidal's Open API is PKCE-only (no client secret),
        // so the id is public by design; this is low-severity and consistent with the house rule.
        // Overridable via local.properties / a TIDAL_CLIENT_ID CI secret; blank means "no default, the
        // user pastes their own in the app". takeIf { isNotBlank() } so an empty CI env var falls through.
        // NOTE: this id is tied to the OWNER's developer.tidal.com account and its rate limits — fine for
        // the private beta; revisit (a production Tidal app) before wiring Tidal into a PUBLIC release.
        val tidalClientId = localProperties.getProperty("TIDAL_CLIENT_ID")?.takeIf { it.isNotBlank() }
            ?: System.getenv("TIDAL_CLIENT_ID")?.takeIf { it.isNotBlank() }
            ?: "nNgez049R98ji742"
        buildConfigField("String", "TIDAL_CLIENT_ID", "\"$tidalClientId\"")

        // Qobuz web-player keys, used ONLY to sign the owner's OWN Qobuz subscription requests (the
        // hi-res FLAC path in utils/qobuz + qobuz/*). These are the PUBLIC play.qobuz.com web-player
        // app_id / app_secret ("spoofbuz"), the same values the browser player ships — not a private
        // secret. Blank by default: the owner fills them in local.properties / a CI secret, OR leaves
        // them blank and the app scrapes them from play.qobuz.com bundle.js at login time (see
        // qobuz/QobuzBundleScraper.kt). takeIf { isNotBlank() } so an empty CI env var falls through.
        // A Qobuz app_secret alone streams nothing — every getFileUrl also needs the user's own
        // user_auth_token (their paid login), so shipping these is low-severity and consistent with the
        // LastFM/Tidal house rule.
        val qobuzAppId = localProperties.getProperty("QOBUZ_APP_ID")?.takeIf { it.isNotBlank() }
            ?: System.getenv("QOBUZ_APP_ID")?.takeIf { it.isNotBlank() }
            ?: ""
        val qobuzAppSecret = localProperties.getProperty("QOBUZ_APP_SECRET")?.takeIf { it.isNotBlank() }
            ?: System.getenv("QOBUZ_APP_SECRET")?.takeIf { it.isNotBlank() }
            ?: ""
        buildConfigField("String", "QOBUZ_APP_ID", "\"$qobuzAppId\"")
        buildConfigField("String", "QOBUZ_APP_SECRET", "\"$qobuzAppSecret\"")

        // Superpowered licence, DEFAULT (unbound) form — see the block above the android {} block.
        // This is what DEBUG builds get, and it is deliberate: a debug APK is signed with the Android
        // debug certificate, so the signature binding could never reconstruct anything there. Attempting
        // it would leave the owner without an EQ on every development build. `release` overrides these
        // three fields below with the certificate-bound blob.
        buildConfigField("String", "SUPERPOWERED_LICENSE", "\"$superpoweredLicenseKey\"")
        buildConfigField("boolean", "SUPERPOWERED_LICENSE_BOUND", "false")
        buildConfigField("String", "SUPERPOWERED_LICENSE_CHECK", "\"$superpoweredKeyChecksum\"")

//add nightly build label support
        val isNightly = project.hasProperty("nightly") && project.property("nightly") == "true"
        buildConfigField("Boolean", "IS_NIGHTLY", isNightly.toString())
        
        externalNativeBuild {
            cmake {
                cppFlags("-std=c++17", "-fexceptions", "-frtti")
                arguments("-DANDROID_STL=c++_shared")
            }
        }
    }
    

    flavorDimensions += listOf("abi", "variant")
    productFlavors {
        // FOSS variant (default) - F-Droid compatible, no Google Play Services
        create("foss") {
            dimension = "variant"
            isDefault = true
            buildConfigField("Boolean", "CAST_AVAILABLE", "false")
        }

        // GMS variant - with Google Cast support (requires Google Play Services)
        create("gms") {
            dimension = "variant"
            buildConfigField("Boolean", "CAST_AVAILABLE", "true")
        }
        
        create("universal") {
            dimension = "abi"
            // No abiFilters -> ships every architecture (large, ~200 MB).
            buildConfigField("String", "ARCHITECTURE", "\"universal\"")
        }
        create("arm64") {
            dimension = "abi"
            // arm64-only -> ~1/3 the size; covers virtually all modern phones.
            ndk { abiFilters += "arm64-v8a" }
            buildConfigField("String", "ARCHITECTURE", "\"arm64\"")
        }
        create("armeabi") {
            dimension = "abi"
            ndk { abiFilters += "armeabi-v7a" }
            buildConfigField("String", "ARCHITECTURE", "\"armeabi\"")
        }
        create("x86") {
            dimension = "abi"
            ndk { abiFilters += "x86" }
            buildConfigField("String", "ARCHITECTURE", "\"x86\"")
        }
        create("x86_64") {
            dimension = "abi"
            ndk { abiFilters += "x86_64" }
            buildConfigField("String", "ARCHITECTURE", "\"x86_64\"")
        }
    }

    signingConfigs {
        create("persistentDebug") {
            storeFile = file("persistent-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            storeFile = file("keystore/release.keystore")
            storePassword = (System.getenv("STORE_PASSWORD")
                ?: localProperties.getProperty("STORE_PASSWORD"))?.takeIf { it.isNotBlank() }
            keyAlias = (System.getenv("KEY_ALIAS")
                ?: localProperties.getProperty("KEY_ALIAS"))?.takeIf { it.isNotBlank() }
            keyPassword = (System.getenv("KEY_PASSWORD")
                ?: localProperties.getProperty("KEY_PASSWORD"))?.takeIf { it.isNotBlank() }
        }
        getByName("debug") {
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            storePassword = "android"
            storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
        }
    }

    buildTypes {
        release {
            // 2026-08-19: R8 was disabled for one diagnostic build (0.6.228) to test whether shrinking/
            // obfuscation explained why only a debug build kept resolving streams. The owner confirmed
            // 0.6.228 (R8 off, otherwise a normal signed release) STILL failed — ruling R8 out. R8 stays
            // ON for the real release.
            isMinifyEnabled = true
            isShrinkResources = true
            isCrunchPngs = false
            isDebuggable = false
            // 2026-08-25, HALLAZGO-008 CLOSED via "Aura Hi-Res v2" (owner decision): the sixteenth
            // postmortem (2026-08-19) proved the release certificate "JR MUSIC PRO" itself is what
            // YouTube flags — every release-signed build failed stream resolution while debug-signed
            // builds worked, even on a never-used package name. The fix is NOT to keep shipping the
            // debug key: this v2 app is a brand-new identity with zero installed users, so it gets a
            // brand-new dedicated keystore (CN=Aura Hi-Res v2, alias aurav2 — credentials in
            // local.properties / CI secrets, never in source) and release builds are signed with it
            // again. The flagged "JR MUSIC PRO" keystore is retired with the frozen old app.
            // MANDATORY before any public release: the owner must confirm on-device that THIS
            // certificate resolves streams (BETA-004 test) — a new cert is expected to be clean,
            // but that is verified by playback, not assumed.
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            buildConfigField("String", "ARCHITECTURE", "\"release\"")

            // Superpowered licence, CERTIFICATE-BOUND form. What ships is the key XORed with a keystream
            // derived from the SHA-256 of the certificate that signs this very build; the app undoes it at
            // runtime with the certificate hash Android reports for its own package. A repackaged clone is
            // necessarily signed with a different certificate, so it reconstructs garbage — which the
            // checksum catches before the engine is ever touched, leaving the clone with no DSP.
            // When the certificate is unknown at build time, the fields inherited from defaultConfig stand
            // (unbound key) — never a broken one. A warning is logged at configuration time.
            superpoweredBoundBlob?.let { blob ->
                buildConfigField("String", "SUPERPOWERED_LICENSE", "\"$blob\"")
                buildConfigField("boolean", "SUPERPOWERED_LICENSE_BOUND", "true")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("String", "ARCHITECTURE", "\"debug\"")
        }
        // Baseline profile generation (.github/workflows/baseline-profile.yml): the release without R8, debug-signed, so
        // the profile names the real classes (R8 rewrites them for the release). Only exists when a run asks for it with
        // -PauraBaselineProfile=true; never published, and every other build has no such build type.
        if (project.findProperty("auraBaselineProfile") == "true") {
            create("profiling") {
                initWith(getByName("release"))
                isMinifyEnabled = false
                isShrinkResources = false
                applicationIdSuffix = ".profiling"
                signingConfig = signingConfigs.getByName("debug")
                matchingFallbacks += listOf("release")
            }
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        jvmToolchain(21)
        compilerOptions {
            freeCompilerArgs.add("-Xannotation-default-target=param-property")
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        lintConfig = file("lint.xml")
        warningsAsErrors = false
        abortOnError = false
        checkDependencies = false
        checkReleaseBuilds = false
    }

    androidResources {
        generateLocaleConfig = true
    }

    // Private cloud (plan phase 5.1, row 886): the trimmed rclone executable as lib/<abi>/librclone.so, built from
    // source by scripts/build-rclone-android.sh and never committed. Android 10+ only execs from nativeLibraryDir,
    // hence a "library" (extracted thanks to useLegacyPackaging below). Not built → not packaged, the build still
    // succeeds and the private cloud reports itself unavailable on that device.
    sourceSets.getByName("main").jniLibs.directories.add(rootProject.file("tools/rclone-android/out/jniLibs").path)

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += listOf(
                "**/libandroidx.graphics.path.so",
                "**/libdatastore_shared_counter.so",
                // Already stripped by the Go linker; shipped byte-for-byte as built and verified (row 886).
                "**/librclone.so"
            )
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/NOTICE.md"
            excludes += "META-INF/CONTRIBUTORS.md"
            excludes += "META-INF/LICENSE.md"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            excludes += "META-INF/DEPENDENCIES"
        }
    }
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}"
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                create("java") {
                    option("lite")
                }
                create("kotlin") {
                    option("lite")
                }
            }
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Superpowered SDK 2.8.1 is not stored in this repo: it is fetched from Superpowered's own public
// repository, pinned to one commit, and every file must match its git blob SHA-1 before CMake runs.
// Files already on disk (the owner's PC) are only verified, never downloaded again.
val superpoweredSdkRepo =
    "superpoweredSDK/Low-Latency-Android-iOS-Linux-Windows-tvOS-macOS-Interactive-Audio-Platform"
val superpoweredSdkCommit = "8a715343fb003bce574eefe45774cd2f855e96c4"
val superpoweredSdkFiles: Map<String, Pair<String, String>> = buildMap {
    put("include/Superpowered.h", "Superpowered/Superpowered.h" to "8600b53020590855b47ebf8a31551fee251f198c")
    put("include/Superpowered3BandEQ.h", "Superpowered/Superpowered3BandEQ.h" to "c82de66c37df21b13af7097d3b9ce3939211f10b")
    put("include/SuperpoweredAEC.h", "Superpowered/SuperpoweredAEC.h" to "c8622d516a654d03d3e76719b1481e0b51aa69d2")
    put("include/SuperpoweredAES.h", "Superpowered/SuperpoweredAES.h" to "9ef3eef5b5339965b80323fbf170b78834953d4c")
    put("include/SuperpoweredAdvancedAudioPlayer.h", "Superpowered/SuperpoweredAdvancedAudioPlayer.h" to "2f6ee8421eb2f707fb6fb8baa1aa4e93801f2e6d")
    put("include/SuperpoweredAnalyzer.h", "Superpowered/SuperpoweredAnalyzer.h" to "6b2d659b869f83a6d44d31b6f26cfd7c22004d66")
    put("include/SuperpoweredAndroidUSB.h", "Superpowered/SuperpoweredAndroidUSB.h" to "38bd795c4ae7269b9aa1178bd3c302d6c3cb21fa")
    put("include/SuperpoweredAudioBuffers.h", "Superpowered/SuperpoweredAudioBuffers.h" to "a5037b4924459b615303c7aee69f2f72253d4f85")
    put("include/SuperpoweredAutomaticVocalPitchCorrection.h", "Superpowered/SuperpoweredAutomaticVocalPitchCorrection.h" to "cb7e5666b535516ec32b02a6a40fa9c0161c841e")
    put("include/SuperpoweredBandpassFilterbank.h", "Superpowered/SuperpoweredBandpassFilterbank.h" to "6c3dff08074ebdb8a782df9e8ee8b2e94d88aa37")
    put("include/SuperpoweredBitcrusher.h", "Superpowered/SuperpoweredBitcrusher.h" to "97c1213a0afe115e6007305dda992038d3bce3a4")
    put("include/SuperpoweredCPU.h", "Superpowered/SuperpoweredCPU.h" to "9847a99e5ed79b36dafebcda2efeed44af752cb0")
    put("include/SuperpoweredClipper.h", "Superpowered/SuperpoweredClipper.h" to "9c1448883ade2bb3722e3259db9757388ec05dac")
    put("include/SuperpoweredCompressor.h", "Superpowered/SuperpoweredCompressor.h" to "74784c9a0637861fb7398f6ad336bb94b9c81451")
    put("include/SuperpoweredDecoder.h", "Superpowered/SuperpoweredDecoder.h" to "8496e7a99ad6f0fcbf7290bad9ce284f83115cb8")
    put("include/SuperpoweredDelay.h", "Superpowered/SuperpoweredDelay.h" to "c48aae3da01a674bf5e41ec6630c1ef08590efe2")
    put("include/SuperpoweredEcho.h", "Superpowered/SuperpoweredEcho.h" to "1fcab341ad0848ae164c38d7e7b57ae887c50c94")
    put("include/SuperpoweredFFT.h", "Superpowered/SuperpoweredFFT.h" to "1eb326f57143597903e07369930677ab6f03fd32")
    put("include/SuperpoweredFX.h", "Superpowered/SuperpoweredFX.h" to "23b5b3dbdb1b16e7e026906dc9375a980b85e694")
    put("include/SuperpoweredFilter.h", "Superpowered/SuperpoweredFilter.h" to "5e1a8b72b49a4f553aa5db72183b9f683ef486e4")
    put("include/SuperpoweredFlanger.h", "Superpowered/SuperpoweredFlanger.h" to "030263808d346379a4dd3dead7d0ff5653c997a0")
    put("include/SuperpoweredFrequencyDomain.h", "Superpowered/SuperpoweredFrequencyDomain.h" to "deb23476fab123cba80cbce25e375376b4598cf4")
    put("include/SuperpoweredGate.h", "Superpowered/SuperpoweredGate.h" to "3e8ce057c3dd34bfd5f67c88e33406f06fb00c5f")
    put("include/SuperpoweredGenerator.h", "Superpowered/SuperpoweredGenerator.h" to "c92c732b0379d985eb00e5b63d158172b8a24f96")
    put("include/SuperpoweredGuitarDistortion.h", "Superpowered/SuperpoweredGuitarDistortion.h" to "489d4875b780edc94b304daf29a8594503bc8467")
    put("include/SuperpoweredHTTP.h", "Superpowered/SuperpoweredHTTP.h" to "66558af976107f1b74018b05383e16b115c9b885")
    put("include/SuperpoweredHash.h", "Superpowered/SuperpoweredHash.h" to "b5356ddf3556c55fd27e6a58f97a09c4877fc8fc")
    put("include/SuperpoweredJSON.h", "Superpowered/SuperpoweredJSON.h" to "64f4cf6968b4ead1332966bf7e281c24957c5774")
    put("include/SuperpoweredLimiter.h", "Superpowered/SuperpoweredLimiter.h" to "3e884992bb5a02673ee055dd0aef04a0fc49f388")
    put("include/SuperpoweredMixer.h", "Superpowered/SuperpoweredMixer.h" to "e8cddd159b8a2a4e4f840edb20c0ff1e688103fa")
    put("include/SuperpoweredRSA.h", "Superpowered/SuperpoweredRSA.h" to "d373e9ee347bb6dbd2d5263ac370b63900a51f17")
    put("include/SuperpoweredRecorder.h", "Superpowered/SuperpoweredRecorder.h" to "4d7807c0c14e89cb4c21fdb24ca8402aa5104c48")
    put("include/SuperpoweredResampler.h", "Superpowered/SuperpoweredResampler.h" to "da615d2e971b1c179076a810f2b4dfd3d907ccaa")
    put("include/SuperpoweredReverb.h", "Superpowered/SuperpoweredReverb.h" to "6e7234bf2f966c77d34cba4a7328350064dcba3c")
    put("include/SuperpoweredRoll.h", "Superpowered/SuperpoweredRoll.h" to "b5ab2accba0258b7a7461bdde9b2a7741a3cae6c")
    put("include/SuperpoweredSimple.h", "Superpowered/SuperpoweredSimple.h" to "19145cb49893e55e998b243cacd069be742d3423")
    put("include/SuperpoweredSpatializer.h", "Superpowered/SuperpoweredSpatializer.h" to "5b0ab5913190c71dc9e5b2f1b7c54ca6b3158b04")
    put("include/SuperpoweredTimeStretching.h", "Superpowered/SuperpoweredTimeStretching.h" to "10efa55edb1ffaaeb8a003e97d65a7be0f985fa2")
    put("include/SuperpoweredWhoosh.h", "Superpowered/SuperpoweredWhoosh.h" to "895ff38c14c6fa9e1798e0fbc89abe7dbceecc6c")
    put("lib/arm64-v8a/libSuperpoweredAndroid.a", "Superpowered/libSuperpoweredAndroidarm64-v8a.a" to "488e22ab33f5fe89cd37bce95f7c80212d6e1eeb")
    put("lib/armeabi-v7a/libSuperpoweredAndroid.a", "Superpowered/libSuperpoweredAndroidarmeabi-v7a.a" to "93eed87ed109cb54fad56e65e284a6f05fa3dc31")
    put("lib/x86/libSuperpoweredAndroid.a", "Superpowered/libSuperpoweredAndroidx86.a" to "a44a775f6f592fec52daf3033890102419435acd")
    put("lib/x86_64/libSuperpoweredAndroid.a", "Superpowered/libSuperpoweredAndroidx86_64.a" to "c083264b68a1a7cf79fa8cc513dd8a55dbf82c2c")
}

fun gitBlobSha1(bytes: ByteArray): String {
    val md = MessageDigest.getInstance("SHA-1")
    md.update("blob ${bytes.size}\u0000".toByteArray(Charsets.US_ASCII))
    md.update(bytes)
    return md.digest().joinToString("") { "%02x".format(it) }
}

val fetchSuperpoweredSdk = tasks.register("fetchSuperpoweredSdk") {
    val sdkDir = file("src/main/cpp/superpowered")
    outputs.upToDateWhen { false }
    doLast {
        superpoweredSdkFiles.forEach { (local, remote) ->
            val (remotePath, expectedSha) = remote
            val target = File(sdkDir, local)
            // Headers checked out on Windows with core.autocrlf=true carry CRLF; the blob SHA is of the LF text.
            val onDisk = if (target.isFile) target.readBytes() else null
            val onDiskLf = if (onDisk != null && local.endsWith(".h")) {
                String(onDisk, Charsets.ISO_8859_1).replace("\r\n", "\n").toByteArray(Charsets.ISO_8859_1)
            } else onDisk
            if (onDiskLf != null && gitBlobSha1(onDiskLf) == expectedSha) return@forEach
            val url = "https://raw.githubusercontent.com/$superpoweredSdkRepo/$superpoweredSdkCommit/$remotePath"
            var bytes: ByteArray? = null
            var lastError: Exception? = null
            for (attempt in 1..3) {
                try {
                    val conn = URL(url).openConnection().apply {
                        connectTimeout = 15_000
                        readTimeout = 60_000
                    }
                    val candidate = conn.getInputStream().use { it.readBytes() }
                    val actualSha = gitBlobSha1(candidate)
                    if (actualSha != expectedSha) {
                        throw GradleException("Superpowered SDK: $remotePath has blob $actualSha, expected $expectedSha")
                    }
                    bytes = candidate
                    break
                } catch (e: java.io.IOException) {
                    lastError = e
                    if (attempt < 3) Thread.sleep(2_000L * attempt)
                }
            }
            if (bytes == null) throw GradleException("Superpowered SDK: could not download $remotePath", lastError)
            target.parentFile.mkdirs()
            target.writeBytes(bytes)
        }
    }
}

tasks.configureEach {
    if (name.startsWith("configureCMake") || name.startsWith("buildCMake") ||
        name.startsWith("generateJsonModel") ||
        (name.startsWith("externalNativeBuild") && !name.startsWith("externalNativeBuildClean"))
    ) {
        dependsOn(fetchSuperpoweredSdk)
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=kotlin.RequiresOptIn",
            // Material 3 1.5.0 stable re-marked MaterialShapes, LoadingIndicator and the tooltips as
            // experimental; the app used them as stable APIs under 1.5.0-alpha18 (row 747).
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
        )
        suppressWarnings.set(false)
    }
}

dependencies {
    testImplementation(libs.junit)
    // Real org.json for JVM unit tests: android.jar ships only a throwing stub ("not mocked"),
    // which the Google-translation parsers' catch blocks silently swallowed as null (the spec
    // test caught it). Test classpath ONLY — the app keeps the framework's org.json at runtime.
    testImplementation("org.json:json:20240303")

    // Firebase - GMS flavor only (excluded from F-Droid / FOSS builds)
    "gmsImplementation"(platform("com.google.firebase:firebase-bom:34.19.0"))
    "gmsImplementation"("com.google.firebase:firebase-analytics")
    "gmsImplementation"("com.google.firebase:firebase-crashlytics")

    // REMOVED 2026-09-04 (FASE 3 login audit): play-services-auth + google-api-client-android +
    // google-api-services-drive were declared here with ZERO call sites — the residue of a "Drive
    // Sync" that was never implemented (no GoogleSignIn / com.google.api / drive usage anywhere in
    // app/src). They only bloated the gms APK (~3-5 MB) and misled anyone looking for a "Google
    // sign-in SDK" that does not exist: the app's Google login is the YouTube Music WebView
    // (LoginScreen.kt), which needs none of these. If Drive Sync is ever actually built, restore
    // the dependencies in the same commit as the code that uses them.

    
    implementation(libs.haze)
    implementation(libs.guava)
    implementation(libs.coroutines.guava)
    implementation(libs.concurrent.futures)

    implementation(libs.activity)
    implementation(libs.hilt.navigation)
    implementation(libs.navigation.compose)
    implementation(libs.datastore)

    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material.ripple)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.util)
    // HALLAZGO-025 (FASE 22): ui-tooling arrastraba PreviewActivity exportada al APK release sin
    // ningún uso en producción; solo hace falta en debug para los @Preview del IDE.
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.animation)
    implementation(libs.compose.reorderable)

    implementation(libs.viewmodel)
    implementation(libs.viewmodel.compose)

    implementation(libs.material3)
    implementation(libs.androidx.adaptive)
    implementation(libs.androidx.adaptive.layout)
    implementation(libs.androidx.adaptive.navigation)
    implementation(libs.palette)
    implementation(libs.documentfile)
    implementation(libs.materialKolor)

    implementation(libs.appcompat)

    implementation(libs.coil)
    implementation(libs.coil.network.okhttp)

    implementation(libs.ucrop)

    implementation(libs.shimmer)

    implementation(libs.media3)
    implementation(libs.media3.session)
    implementation(libs.media3.hls)
    implementation(libs.media3.ui)
    implementation(libs.media3.okhttp)

    // Google Cast - only included in GMS flavor (not available in F-Droid/FOSS builds)
    "gmsImplementation"(libs.media3.cast)
    "gmsImplementation"(libs.mediarouter)
    "gmsImplementation"(libs.cast.framework)

    implementation(libs.room.runtime)
    implementation(libs.kuromoji.ipadic)
    implementation(libs.pinyin4j)
    ksp(libs.room.compiler)
    implementation(libs.room.ktx)

    implementation(libs.apache.lang3)

    implementation(libs.hilt)
    implementation(libs.jsoup)
    ksp(libs.hilt.compiler)

    implementation(project(":innertube"))
    // PipePipeExtractor bba8d84453 exposes YoutubeJavaScriptDecoder/YoutubeApiDecoder, which
    // PipePipeLocalCipherDecoder (app) implements as the on-device cipher tier. innertube declares
    // it `implementation` (not api), so the app needs its own declaration to see the interfaces.
    // Same version + same protobuf exclusion as innertube's to keep ONE copy on the classpath.
    implementation(libs.pipepipeextractor) {
        exclude(group = "com.google.protobuf", module = "protobuf-java")
    }
    implementation(project(":migration"))
    // Tidal OAuth tokens at rest (bridge TidalTokenStore). MUST stay on the exact same version the
    // :migration module uses, or two Tink stacks end up on the classpath.
    implementation("androidx.security:security-crypto:1.1.0")
    implementation(project(":kugou"))
    implementation(project(":lrclib"))
    implementation(project(":betterlyrics"))
    implementation(project(":simpmusic"))
    implementation(project(":youlyplus"))
    implementation(project(":canvas"))
    implementation(project(":shazamkit"))
    implementation(project(":artistvideo"))
    implementation(project(":applecanvas"))
    implementation(project(":paxsenixlyrics"))
    implementation(project(":unison"))


    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)
    // Listen Together (SimpMusic port): WebSocket transport + kotlinx-serialization-protobuf for
    // the metroproto wire format (no protoc step — see listentogether/Protocol.kt).
    implementation(libs.ktor.client.websockets)
    implementation(libs.kotlinx.serialization.protobuf)

    // Protobuf-javalite stays: other modules (innertube, PipePipeExtractor bridge) still read
    // protobuf through it. The Listen Together port does NOT use it anymore.
    implementation(libs.protobuf.javalite)
    implementation(libs.protobuf.kotlin.lite)

    coreLibraryDesugaring(libs.desugaring)
    implementation(libs.timber)
    // Row 615: draws the QR of a pairing code / room invite (pure Java, no camera, no Google services).
    implementation(libs.zxing.core)
    // Row 899 (plan phase 7): JankStats frame/jank COUNTS per screen, started in DEBUG builds only (utils/JankReport.kt).
    // NEW dependency: app/gradle.lockfile must be regenerated (test-build.yml with write_locks) before this builds.
    implementation(libs.androidx.metrics.performance)
    // Reliable cold app-restart (used after Google login) — replaces the flaky AlarmManager relaunch.
    implementation("com.jakewharton:process-phoenix:3.0.0")
    // In-app browser (Chrome Custom Tabs) for the in-app Gumroad checkout (no leaving the app).
    implementation("androidx.browser:browser:1.10.0")
    implementation(libs.smoothCorner)
    implementation(libs.lottie.compose)
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.core.splashscreen)
    // BASELINE PROFILE (2026-09-16): NO explicit androidx.profileinstaller dependency here, and that
    // is the correct state, not an oversight. It is ALREADY on this module's runtime classpath as a
    // transitive dependency (gradle.lockfile pins androidx.profileinstaller:profileinstaller:1.4.1 on
    // every *RuntimeClasspath, debug and release alike), which is all the profile needs: its
    // InitializationProvider ships in the merged manifest and writes the packaged profile into ART on
    // first run. Declaring it explicitly put it on the COMPILE classpath too, where the lock does not
    // list it, and the build failed with "not part of the dependency lock state" — a lock this
    // container cannot regenerate, since the proxy blocks Maven. BaselineProfilePackagedTest guards
    // that the transitive never disappears without anyone noticing.
    implementation(libs.ffmpeg.kit.audio)
}
