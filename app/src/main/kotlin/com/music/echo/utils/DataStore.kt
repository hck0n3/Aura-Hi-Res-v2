

package iad1tya.echo.music.utils

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.YtmUploadSyncKey
import iad1tya.echo.music.extensions.toEnum
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Collections
import java.util.WeakHashMap
import kotlin.properties.ReadOnlyProperty

private val Context.rawSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

// Guest mode (GuestProfile): the guest's own settings file, never the owner's.
private val Context.rawGuestSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = GuestProfile.GUEST_SETTINGS)
private val Context.rawMemoryGuestSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = GuestProfile.MEMORY_SETTINGS)

// HALLAZGO-013 (2026-08-25): el único punto de entrada al DataStore de ajustes ahora envuelve el
// store real con EncryptedSecretsDataStore, que cifra/descifra las credenciales de forma
// transparente. Los ~560 sitios de lectura/escritura no cambian; el archivo en disco queda
// cifrado con una clave del Keystore ligada al dispositivo. Un solo wrapper por applicationContext
// (el store real ya es un singleton por proceso; el wrapper no tiene estado propio).
private val encryptedDataStores: MutableMap<Context, DataStore<Preferences>> =
    Collections.synchronizedMap(WeakHashMap())

val Context.dataStore: DataStore<Preferences>
    get() = encryptedDataStores.getOrPut(applicationContext) {
        EncryptedSecretsDataStore(
            when {
                !GuestProfile.active -> applicationContext.rawSettingsDataStore
                GuestProfile.remembers -> applicationContext.rawMemoryGuestSettingsDataStore
                else -> applicationContext.rawGuestSettingsDataStore
            },
        )
    }

/**
 * Guest mode: the guest's settings start as the owner's minus [GuestProfile.NOT_COPIED] (stored values copied as they are). The guest
 * with memory keeps their own and gets only what they lack: the marks of the one-time changes the owner has had since. Without them
 * those changes would run again as the guest, and the EQ ones write files both profiles use.
 */
internal suspend fun Context.seedGuestSettings(remember: Boolean) {
    val owner = applicationContext.rawSettingsDataStore.data.first()
    val guest = if (remember) applicationContext.rawMemoryGuestSettingsDataStore else applicationContext.rawGuestSettingsDataStore
    guest.updateData { GuestProfile.guestCopyOf(owner, if (remember) it else null) }
}

/**
 * [AccountProfiles]: writes [session], the account that signed in, into the settings [file] of its own profile, encrypted like the ones in
 * use. A profile without settings yet starts as this phone's, with nothing personal; what the last account let Aura write to YouTube
 * (the upload switch) is not the new one's consent (`App.forgetAccount`).
 */
internal suspend fun Context.prepareAccountSettings(file: File, session: (MutablePreferences) -> Unit) {
    val isNew = !file.exists()
    val current = applicationContext.rawSettingsDataStore.data.first()
    val scope = CoroutineScope(Dispatchers.IO + Job())
    try {
        file.parentFile?.mkdirs()
        val raw = PreferenceDataStoreFactory.create(scope = scope) { file }
        if (isNew) {
            raw.updateData {
                GuestProfile.withoutPersonal(current).also { p ->
                    p.asMap().keys.filter { it.name.startsWith("import_follows_") }.forEach { key ->
                        @Suppress("UNCHECKED_CAST")
                        p.remove(key as Preferences.Key<Any>)
                    }
                    p[YtmUploadSyncKey] = false
                }.toPreferences()
            }
        }
        EncryptedSecretsDataStore(raw).edit { session(it) }
    } finally {
        scope.cancel()
    }
}

/** Guest mode only: whether the owner's profile has a Google account. It is stored encrypted, so only that it is there is read. */
internal suspend fun Context.ownerHasGoogleAccount(): Boolean =
    !applicationContext.rawSettingsDataStore.data.first()[InnerTubeCookieKey].isNullOrEmpty()

/**
 * [googleAccountMissing] with the two cases the decrypted [cookie] cannot tell: a session that is stored but that the Keystore
 * could not open this time (it reads as empty) is still an account, also when it opens again meanwhile, and a guest needs the owner's.
 */
internal suspend fun Context.confirmGoogleAccountMissing(cookie: String?): Boolean = when {
    GuestProfile.active -> !ownerHasGoogleAccount()
    isLoggedCookie(cookie) -> false
    else -> applicationContext.rawSettingsDataStore.data.first()[InnerTubeCookieKey]
        .let { it.isNullOrEmpty() || SecretCrypto.decryptOrNull(it)?.let { opened -> !isLoggedCookie(opened) } == true }
}

// HALLAZGO-060 (diferido de la fila 178) + auditoría de latencia de entrada: snapshot de proceso
// NO BLOQUEANTE del DataStore de ajustes. Un único colector (arrancado en App.onCreate, solo el
// proceso por defecto, en IO) publica aquí cada emisión; las ~640 semillas de rememberPreference y
// las lecturas calientes de MusicService/ViewModels leen el valor SIN el viaje runBlocking por el
// actor del DataStore (que además espera detrás de cualquier edit{} en vuelo). La primera emisión
// tarda unas decenas de ms en el arranque frío (disco + descifrado), así que hasta entonces peek
// devuelve null y los llamadores caen a la lectura bloqueante de siempre: la corrección es idéntica
// a hoy y el bloqueo queda confinado, como mucho, al primer frame del proceso. El snapshot es la
// vista DESCIFRADA memoizada por EncryptedSecretsDataStore (una pasada de descifrado por emisión,
// compartida por todos los lectores — el contrato del HALLAZGO-062 queda intacto).
object PrefsBridge {
    @Volatile
    private var snapshot: Preferences? = null

    fun publish(prefs: Preferences) {
        snapshot = prefs
    }

    val isReady: Boolean
        get() = snapshot != null

    fun <T> peek(key: Preferences.Key<T>): T? = snapshot?.get(key)
}

operator fun <T> DataStore<Preferences>.get(key: Preferences.Key<T>): T? =
    runBlocking {
        data.first()[key]
    }

fun <T> DataStore<Preferences>.get(
    key: Preferences.Key<T>,
    defaultValue: T,
): T =
    runBlocking {
        data.first()[key] ?: defaultValue
    }

// Lectura no bloqueante para rutas del hilo principal: usa el snapshot del proceso si ya llegó la
// primera emisión y solo cae a la lectura bloqueante antes de eso (arranque frío). Sustituto directo
// de get(key, defaultValue) en sitios que corren en Main (composición, onClick, callbacks del player).
fun <T> DataStore<Preferences>.getNonBlocking(
    key: Preferences.Key<T>,
    defaultValue: T,
): T = if (PrefsBridge.isReady) PrefsBridge.peek(key) ?: defaultValue else get(key, defaultValue)

fun <T> preference(
    context: Context,
    key: Preferences.Key<T>,
    defaultValue: T,
) = ReadOnlyProperty<Any?, T> { _, _ -> context.dataStore[key] ?: defaultValue }

inline fun <reified T : Enum<T>> enumPreference(
    context: Context,
    key: Preferences.Key<String>,
    defaultValue: T,
) = ReadOnlyProperty<Any?, T> { _, _ -> context.dataStore[key].toEnum(defaultValue) }

@Composable
fun <T> rememberPreference(
    key: Preferences.Key<T>,
    defaultValue: T,
): MutableState<T> {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // ANR: `context.dataStore[key]` is a runBlocking { data.first() } DataStore read — it goes through
    // the DataStore actor and waits behind any in-flight edit{}. Left un-remembered it ran on EVERY
    // recomposition, and with ~560 call sites app-wide (46 on one settings screen alone) a single frame
    // could stack dozens of blocking disk reads on the main thread. It is only the seed for
    // collectAsState (the flow below drives every later value), so computing it once per composition is
    // semantically identical. Keyed like the flow's own remember (no keys) so both stay in lockstep.
    //
    // HALLAZGO-060 (diferido): la semilla sigue siendo bloqueante aunque esté remember-ada, y cada
    // navegación desecha la composición y la re-paga. getNonBlocking lee el snapshot de proceso
    // (PrefsBridge) sin bloquear; solo cae a la lectura bloqueante antes de la primera emisión.
    val initialValue = remember { context.dataStore.getNonBlocking(key, defaultValue) }
    val state =
        remember {
            context.dataStore.data
                .map { it[key] ?: defaultValue }
                .distinctUntilChanged()
        }.collectAsState(initialValue)

    return remember {
        object : MutableState<T> {
            override var value: T
                get() = state.value
                set(value) {
                    // Row 730: a user-changed switch or choice names its KEY and new value in the shared log (never text).
                    if (value != state.value) {
                        when (value) {
                            is Boolean -> ActionLog.setting(key, value)
                            is Enum<*> -> ActionLog.setting(key, value)
                        }
                    }
                    coroutineScope.launch {
                        context.dataStore.edit {
                            it[key] = value
                        }
                    }
                }

            override fun component1() = value

            override fun component2(): (T) -> Unit = { value = it }
        }
    }
}

@Composable
inline fun <reified T : Enum<T>> rememberEnumPreference(
    key: Preferences.Key<String>,
    defaultValue: T,
): MutableState<T> {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Same blocking-read-per-recomposition fix as rememberPreference above.
    // HALLAZGO-060 (diferido): semilla no bloqueante vía snapshot de proceso (PrefsBridge).
    val initialValue =
        remember {
            (if (PrefsBridge.isReady) PrefsBridge.peek(key) else context.dataStore[key]).toEnum(defaultValue = defaultValue)
        }
    val state =
        remember {
            context.dataStore.data
                .map { it[key].toEnum(defaultValue = defaultValue) }
                .distinctUntilChanged()
        }.collectAsState(initialValue)

    return remember {
        object : MutableState<T> {
            override var value: T
                get() = state.value
                set(value) {
                    if (value != state.value) ActionLog.setting(key, value)
                    coroutineScope.launch {
                        context.dataStore.edit {
                            it[key] = value.name
                        }
                    }
                }

            override fun component1() = value

            override fun component2(): (T) -> Unit = { value = it }
        }
    }
}
