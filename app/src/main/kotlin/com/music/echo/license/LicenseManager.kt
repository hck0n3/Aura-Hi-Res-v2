package iad1tya.echo.music.license

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Android-facing orchestrator. Persists [LicenseLogic.State] in SharedPreferences and verifies the
 * subscription online via the backend Worker (which enforces one device per key) on each app open,
 * applying the offline grace window from [LicenseLogic].
 */
object LicenseManager {

    private const val PREFS = "jr_license"
    private const val KEY_SUB = "subscription_key"
    private const val KEY_SUB_SEALED = "subscription_key_sealed"
    private const val KEY_LAST_VERIFIED = "last_verified_at"
    private const val KEY_DEMO_STARTED = "demo_started_at"
    private const val KEY_LAST_SEEN = "last_seen_at"
    private const val KEY_LAST_STATE = "last_state"
    private const val KEY_EMAIL = "purchase_email"
    private const val KEY_EMAIL_SEALED = "purchase_email_sealed"
    private const val KEY_MASTER = "master_key"
    private const val KEY_SHARED = "blocked_by_share"
    private const val KEY_BLOCK = "blocked_why"
    private const val KEY_COUNTED = "master_counted"
    private const val KEY_OWNER = "qr_owner"
    private const val KEY_BY_QR = "came_by_qr"

    /** Last resolved gate state, cached so re-verification can happen in the background without
     *  flashing the "verificando licencia" screen every time the app opens. */
    fun lastResolvedState(context: Context): LicenseLogic.AppState? {
        val p = prefs(context)
        val last = p.getString(KEY_LAST_STATE, null)?.let { runCatching { LicenseLogic.AppState.valueOf(it) }.getOrNull() }
        // A trial noted before the key came in (row 2297) says nothing about a device that has one.
        return last.takeUnless { keyIsStored(p) && it in KEYLESS_STATES }
    }

    private val KEYLESS_STATES =
        setOf(LicenseLogic.AppState.FIRST_RUN, LicenseLogic.AppState.DEMO, LicenseLogic.AppState.DEMO_EXPIRED)

    /** Without opening it. */
    private fun keyIsStored(p: SharedPreferences): Boolean = p.contains(KEY_SUB_SEALED) || p.contains(KEY_SUB)

    /** Set up already, also while the Keystore cannot open its key yet (a TV just turned on). */
    fun hasStoredKey(context: Context): Boolean = keyIsStored(prefs(context))

    private val KEY_RETRY_MS = longArrayOf(500, 1_500, 4_000, 10_000)

    /** The key is stored but did not open: a Keystore still starting is waited for, meanwhile the screen keeps its last state. */
    private suspend fun awaitStoredKey(context: Context) {
        for (wait in KEY_RETRY_MS) {
            if (!hasStoredKey(context) || storedKey(context) != null) return
            delay(wait)
        }
    }

    /** For a device that [playbackBlocked] stopped: activated, only too long offline, so there is nothing to buy or to try. */
    fun blockedOffline(context: Context): Boolean =
        storedKey(context) != null && lastResolvedState(context).let {
            it != LicenseLogic.AppState.SUBSCRIPTION_EXPIRED && it != LicenseLogic.AppState.DEVICE_BLOCKED
        }

    /**
     * Owner 2026-12-01: «cuando termina el periodo de prueba la app la sigue utilizando por medio de la barra de tareas; tiene
     * que quedar inutilizable, y aunque la desinstalen y la vuelvan a instalar no funcione hasta que se ingrese una licencia».
     * The gate only covered the screen; the playback surfaces (notification, Bluetooth, Android Auto, widgets) never asked.
     * Local and cheap (one SharedPreferences read, no network), so the service can ask on every start: playback is refused
     * unless the demo is running or the subscription is active (verified, or inside its offline grace) and was not last seen
     * expired or blocked. A fresh install that never started a demo is refused too: only the gate can start it.
     */
    fun playbackBlocked(context: Context): Boolean {
        if (!iad1tya.echo.music.BuildConfig.REQUIRE_SUBSCRIPTION) return false
        val state = load(context)
        val resolved = LicenseLogic.resolve(state, LicenseLogic.VerifyOutcome.UNVERIFIED, System.currentTimeMillis())
        if (resolved != LicenseLogic.AppState.DEMO && resolved != LicenseLogic.AppState.SUBSCRIPTION_ACTIVE) return true
        val last = lastResolvedState(context)
        return last == LicenseLogic.AppState.SUBSCRIPTION_EXPIRED || last == LicenseLogic.AppState.DEVICE_BLOCKED
    }

    private val _resolvedChanges = MutableStateFlow(0)

    /** Moves when [lastResolvedState] does, so nothing on screen keeps announcing a trial after an activation. */
    val resolvedChanges: StateFlow<Int> = _resolvedChanges

    private fun saveResolved(context: Context, s: LicenseLogic.AppState) {
        val changed = lastResolvedState(context) != s
        prefs(context).edit().putString(KEY_LAST_STATE, s.name).apply()
        if (changed) _resolvedChanges.update { it + 1 }
    }

    private val backend = LicenseBackendClient()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context): LicenseLogic.State {
        val p = prefs(context)
        return LicenseLogic.State(
            subscriptionKey = readKey(p),
            lastVerifiedAt = p.getLong(KEY_LAST_VERIFIED, 0L),
            demoStartedAt = p.getLong(KEY_DEMO_STARTED, 0L),
            lastSeenAt = p.getLong(KEY_LAST_SEEN, 0L),
            // Going offline does not revive one the server refused.
            permanent = p.getBoolean(KEY_MASTER, false) && LicenseLogic.REFUSED.none { it.name == p.getString(KEY_LAST_STATE, null) },
        )
    }

    /** Last sealed value opened and its key, so the Keystore is asked once per process and not on every [load]. */
    private var opened: Pair<String, String>? = null

    @Volatile
    private var vaultIssueLogged = false

    /** Privacy-safe: a fixed sentence plus the failure's class name, never the key. Once per process. */
    private fun logVaultIssue(what: String) {
        if (vaultIssueLogged) return
        vaultIssueLogged = true
        Timber.tag("License").w("$what (${LicenseKeyVault.lastFailure ?: "unknown"})")
    }

    /**
     * Owner order 2026-12-18 («A. Cifrar la clave en el teléfono»): the ONLY reader of the stored key. The sealed copy wins;
     * if it cannot be opened, the plain copy (if any) is used as always; with neither, null, and the gate asks for the key again
     * (FIRST_RUN / DEMO_EXPIRED offer «Ya me suscribí»). A plain key from an older version is sealed here once, and its plain copy
     * is removed only after the sealed value was written and opened back to the same key.
     */
    @Synchronized
    private fun readKey(p: SharedPreferences): String? {
        val plain = p.getString(KEY_SUB, null)?.takeIf { it.isNotBlank() }
        val sealed = p.getString(KEY_SUB_SEALED, null)
        if (sealed != null) {
            val key = opened?.takeIf { it.first == sealed }?.second
                ?: LicenseKeyVault.open(sealed)?.takeIf { it.isNotBlank() }?.also { opened = sealed to it }
            if (key != null) {
                if (plain == key) p.edit().remove(KEY_SUB).apply()
                return key
            }
            logVaultIssue(if (plain != null) "Sealed license key unreadable, using the plain copy" else "Sealed license key unreadable, asking for it again")
            return plain
        }
        if (plain != null) migrateToSealed(p, plain)
        return plain
    }

    private fun migrateToSealed(p: SharedPreferences, plain: String) {
        val sealed = LicenseKeyVault.seal(plain) ?: return logVaultIssue("Keystore unavailable, license key kept as before")
        if (!p.edit().putString(KEY_SUB_SEALED, sealed).commit()) return
        if (p.getString(KEY_SUB_SEALED, null)?.let(LicenseKeyVault::open) != plain) return
        opened = sealed to plain
        p.edit().remove(KEY_SUB).commit()
    }

    /**
     * The ONLY writer of the stored key. A null key writes nothing: nothing ever clears the key on purpose, and a sealed copy
     * that cannot be opened right now must not be erased. When the Keystore cannot seal, the key is kept plain as before.
     */
    @Synchronized
    private fun putKey(p: SharedPreferences, editor: SharedPreferences.Editor, key: String?) {
        if (key == null) return
        if (opened?.let { it.second == key && it.first == p.getString(KEY_SUB_SEALED, null) } == true) return
        val sealed = LicenseKeyVault.seal(key)
        if (sealed != null) {
            editor.putString(KEY_SUB_SEALED, sealed).remove(KEY_SUB)
            opened = sealed to key
        } else {
            editor.putString(KEY_SUB, key).remove(KEY_SUB_SEALED)
            logVaultIssue("Keystore unavailable, license key kept as before")
        }
    }

    /** Key + purchase email when BOTH are stored, else null. Read-only: lets device sync pair the buyer's devices on its own (row 531). */
    fun purchaseIdentity(context: Context): Pair<String, String>? {
        val key = load(context).subscriptionKey ?: return null
        val email = storedEmail(context) ?: return null
        return key to email
    }

    /** Row 851: what device sync may pair by — [purchaseIdentity], except for a master key, which only pairs with a typed code. */
    fun syncIdentity(context: Context): Pair<String, String>? =
        MasterKeyPolicy.syncIdentity(purchaseIdentity(context), isMasterKey(context))

    /** Row 851: the Worker said the stored key is a master key. Never logged. */
    fun isMasterKey(context: Context): Boolean = prefs(context).getBoolean(KEY_MASTER, false)

    /** How many devices of their own this person may use the stored license on. The server is the one that counts. */
    fun ownDeviceLimit(context: Context): Int = if (isMasterKey(context)) LicensePerson.MASTER_DEVICES else LicensePerson.DEVICES

    private fun saveMaster(context: Context, master: Boolean) {
        prefs(context).edit().putBoolean(KEY_MASTER, master).apply()
    }

    /** Why [LicenseLogic.AppState.DEVICE_BLOCKED], for the reasons no purchase email solves; null for the ordinary one. */
    fun blockedWhy(context: Context): LicenseStatus? =
        prefs(context).getString(KEY_BLOCK, null)?.let { runCatching { LicenseStatus.valueOf(it) }.getOrNull() }
            ?: LicenseStatus.DEVICE_SHARED.takeIf { blockedByShare(context) }

    /** Who this phone's license belongs to, for the QR: a license that came by QR keeps its first owner. */
    suspend fun ownerTags(context: Context): List<String> {
        val key = storedKey(context) ?: return emptyList()
        return qrOwner(context).toList().ifEmpty { person(context, key).orEmpty() }
    }

    private fun qrOwner(context: Context): Set<String> = prefs(context).getStringSet(KEY_OWNER, null).orEmpty()

    /**
     * A master key typed by hand follows whoever signs in; read from a QR it stays with the account it came with, or with the first one
     * that signs in here when the phone could not say whose it was. Google does not always give the same names: the ones seen together
     * with a known one are the owner's too.
     */
    private fun heldByAnother(context: Context, person: List<String>?): Boolean {
        val p = prefs(context)
        if (!isMasterKey(context) || !p.getBoolean(KEY_BY_QR, false) || person.isNullOrEmpty()) return false
        val owner = qrOwner(context)
        if (LicensePerson.another(owner, person)) return true
        if (!owner.containsAll(person)) p.edit().putStringSet(KEY_OWNER, owner + person).apply()
        return false
    }

    /** Blocked because two people share the license, each on one device ([DeviceBlockedScreen]). */
    fun blockedByShare(context: Context): Boolean = prefs(context).getBoolean(KEY_SHARED, false)

    /**
     * Whether «Es de otra persona» is offered. Never for a master key (owner 2026-12-26: «los que fueron activados con la licencia
     * Aura Master no pueden compartir a otra persona»; «solo yo, de manera manual con la clave»): that one is only typed by hand.
     * Nor in guest mode: the license is the owner's to share.
     */
    fun mayShare(context: Context): Boolean =
        storedKey(context) != null && !isMasterKey(context) && !iad1tya.echo.music.utils.GuestProfile.active

    /** The account in use as the server counts people, or null for a guest, who is here on the owner's license. */
    private suspend fun person(context: Context, key: String): List<String>? =
        if (iad1tya.echo.music.utils.GuestProfile.active) null else LicensePerson.current(context, key)

    /** Every time another Google account comes in while the app is open. */
    fun accountChanges(context: Context): Flow<List<String>> =
        context.dataStore.data
            .map { prefs -> storedKey(context)?.let { LicensePerson.of(prefs, it) }.orEmpty() }
            .distinctUntilChanged()
            .drop(1)
            .filter { it.isNotEmpty() && !iad1tya.echo.music.utils.GuestProfile.active }
            .flowOn(Dispatchers.IO)

    /** What the server says before sharing: null without an answer it can be decided on. */
    suspend fun shareInfo(context: Context): LicenseBackendClient.Result? = withContext(Dispatchers.IO) {
        val key = storedKey(context) ?: return@withContext null
        verifyStoredDetailed(context, key).takeIf { it.status == LicenseStatus.ACTIVE }
    }

    /**
     * Whether another device could be turned away with what the QR carries: the server has not confirmed a purchase email here. Asked on
     * the phone, so that reading the QR is enough on the other device (owner 2026-12-26). No answer: not asked.
     */
    suspend fun needsPurchaseEmail(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!mayShare(context)) return@withContext false
        val info = shareInfo(context) ?: return@withContext false
        !info.masterKey && !info.emailVerified
    }

    /** Adds the purchase email to the license already here. */
    suspend fun addPurchaseEmail(context: Context, email: String): LicenseStatus {
        val key = storedKey(context) ?: return LicenseStatus.INVALID_KEY
        return activateSubscription(context, key, email, qrOwner(context).toList().takeIf { prefs(context).getBoolean(KEY_BY_QR, false) })
    }

    /** Keeps a place for one more person and lets go of this person's other devices. False: nothing changed, nothing may be sent. */
    suspend fun share(context: Context): Boolean = withContext(Dispatchers.IO) {
        val key = storedKey(context) ?: return@withContext false
        if (!mayShare(context)) return@withContext false
        val email = storedEmail(context) ?: return@withContext false
        backend.verifyDetailed(key, DeviceId.get(context), email, person(context, key), share = true).status == LicenseStatus.ACTIVE
    }

    /** The stored key, to prefill the entry screen when a blocked device is asked for the purchase email. */
    fun storedKey(context: Context): String? = load(context).subscriptionKey

    /** Last sealed email opened and its value, so the Keystore is asked once per process. */
    private var openedEmail: Pair<String, String>? = null

    /**
     * The purchase email typed at activation (row 530), or null. Kept next to the key; never logged. Owner order 2026-12-18
     * («Cifra el correo»): sealed at rest like the key ([readKey]); a plain email from an older version is sealed once and its
     * plain copy removed only after the sealed value opened back to it. If the sealed copy cannot be opened, the plain copy is
     * used, else null (verification then goes by the key alone, as for a key activated before row 530).
     */
    @Synchronized
    private fun storedEmail(context: Context): String? {
        val p = prefs(context)
        val plain = p.getString(KEY_EMAIL, null)?.takeIf { it.isNotBlank() }
        val sealed = p.getString(KEY_EMAIL_SEALED, null)
        if (sealed != null) {
            val email = openedEmail?.takeIf { it.first == sealed }?.second
                ?: LicenseKeyVault.open(sealed)?.takeIf { it.isNotBlank() }?.also { openedEmail = sealed to it }
            if (email != null) {
                if (plain == email) p.edit().remove(KEY_EMAIL).apply()
                return email
            }
            logVaultIssue(if (plain != null) "Sealed purchase email unreadable, using the plain copy" else "Sealed purchase email unreadable")
            return plain
        }
        if (plain != null) {
            val fresh = LicenseKeyVault.seal(plain)
            if (fresh == null) {
                logVaultIssue("Keystore unavailable, purchase email kept as before")
            } else if (p.edit().putString(KEY_EMAIL_SEALED, fresh).commit() &&
                p.getString(KEY_EMAIL_SEALED, null)?.let(LicenseKeyVault::open) == plain
            ) {
                openedEmail = fresh to plain
                p.edit().remove(KEY_EMAIL).commit()
            }
        }
        return plain
    }

    @Synchronized
    private fun saveEmail(context: Context, email: String?) {
        val p = prefs(context)
        val value = email?.trim()?.takeIf { it.isNotEmpty() }
        if (value == null) {
            p.edit().remove(KEY_EMAIL).remove(KEY_EMAIL_SEALED).apply()
            openedEmail = null
            return
        }
        val sealed = LicenseKeyVault.seal(value)
        if (sealed != null) {
            p.edit().putString(KEY_EMAIL_SEALED, sealed).remove(KEY_EMAIL).apply()
            openedEmail = sealed to value
        } else {
            p.edit().putString(KEY_EMAIL, value).remove(KEY_EMAIL_SEALED).apply()
            logVaultIssue("Keystore unavailable, purchase email kept as before")
        }
    }

    /**
     * Verifies with the stored email when there is one. If the Worker says the email no longer matches (the buyer changed the
     * email on Gumroad), fall back to the key alone: the device keeps the ONE-device behavior of always instead of getting
     * locked out for a thing the user cannot see.
     */
    private suspend fun verifyStored(context: Context, key: String): LicenseStatus = verifyStoredDetailed(context, key).status

    private suspend fun verifyStoredDetailed(context: Context, key: String): LicenseBackendClient.Result {
        val email = storedEmail(context)
        val person = person(context, key)
        // Before asking: the server would give one of that other person's places to this device.
        if (heldByAnother(context, person)) {
            return LicenseBackendClient.Result(LicenseStatus.OTHER_ACCOUNT, emailVerified = false).also { saveSharing(context, it) }
        }
        val counted = prefs(context).getBoolean(KEY_COUNTED, false)
        val first = backend.verifyDetailed(key, DeviceId.get(context), email, person, counted = counted)
        val result = if (first.status == LicenseStatus.EMAIL_MISMATCH) backend.verifyDetailed(key, DeviceId.get(context), null, person, counted = counted) else first
        // Row 851: a device that stored an email with a master key before the owner's order stops pairing by it from here on.
        if (result.status == LicenseStatus.ACTIVE) {
            saveMaster(context, MasterKeyPolicy.markAfterActive(isMasterKey(context), result.masterKey, sameKey = true))
        }
        saveSharing(context, result)
        return result
    }

    private fun saveSharing(context: Context, result: LicenseBackendClient.Result) {
        if (result.status == LicenseStatus.NETWORK_ERROR) return
        prefs(context).edit()
            .putBoolean(KEY_SHARED, result.status == LicenseStatus.DEVICE_SHARED)
            .putString(KEY_BLOCK, result.status.name.takeIf { result.status in listOf(LicenseStatus.DEVICE_FULL, LicenseStatus.OTHER_ACCOUNT) })
            .apply()
    }

    private fun save(context: Context, state: LicenseLogic.State) {
        val p = prefs(context)
        p.edit()
            .also { putKey(p, it, state.subscriptionKey) }
            .putLong(KEY_LAST_VERIFIED, state.lastVerifiedAt)
            .putLong(KEY_DEMO_STARTED, state.demoStartedAt)
            .putLong(KEY_LAST_SEEN, state.lastSeenAt)
            .apply()
    }

    /**
     * Writes what [evaluate] concluded starting [from] what was stored. False, and nothing written, when a key was activated, the
     * trial started or the license was confirmed while the server answered: that is newer than this answer.
     */
    @Synchronized
    private fun settle(context: Context, from: LicenseLogic.State, state: LicenseLogic.State, resolved: LicenseLogic.AppState): Boolean {
        val stored = load(context)
        val otherKey = stored.subscriptionKey != null && stored.subscriptionKey != from.subscriptionKey
        if (otherKey || stored.demoStartedAt != from.demoStartedAt || stored.lastVerifiedAt != from.lastVerifiedAt) return false
        save(context, state)
        saveResolved(context, resolved)
        return true
    }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun demoDaysLeft(context: Context): Int =
        LicenseLogic.demoDaysLeft(load(context), System.currentTimeMillis())

    /**
     * Starts the demo, registering it on the server keyed to this device (ANDROID_ID). Requires a
     * connection so the device is recorded — this is what stops "clear data → fresh 3-day demo".
     * Returns false when offline / the server is unreachable (caller should ask the user to connect).
     */
    suspend fun startDemo(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!isOnline(context)) return@withContext false
        val demo = backend.fetchDemo(DeviceId.get(context), start = true) ?: return@withContext false
        if (!demo.hasDemo) return@withContext false
        val now = System.currentTimeMillis()
        val elapsed = (demo.serverTime - demo.startedAt).coerceAtLeast(0L)
        synchronized(this@LicenseManager) {
            save(context, load(context).copy(demoStartedAt = now - elapsed, lastSeenAt = now))
        }
        true
    }

    private fun outcomeOf(status: LicenseStatus): LicenseLogic.VerifyOutcome =
        when (status) {
            LicenseStatus.ACTIVE -> LicenseLogic.VerifyOutcome.ACTIVE
            LicenseStatus.ENDED, LicenseStatus.INVALID_KEY -> LicenseLogic.VerifyOutcome.ENDED
            // Cannot reach here from verifyStored (it falls back to the key alone); if it ever did, the safe reading is
            // the one-device rule, not "unverified" (which would hand out the offline grace window).
            LicenseStatus.EMAIL_MISMATCH -> LicenseLogic.VerifyOutcome.DEVICE_MISMATCH
            LicenseStatus.DEVICE_MISMATCH, LicenseStatus.DEVICE_SHARED, LicenseStatus.DEVICE_FULL, LicenseStatus.OTHER_ACCOUNT ->
                LicenseLogic.VerifyOutcome.DEVICE_MISMATCH
            LicenseStatus.NETWORK_ERROR -> LicenseLogic.VerifyOutcome.UNVERIFIED
        }

    /** Full evaluation used by the gate at startup. Verifies online (Worker) when possible. */
    suspend fun evaluate(context: Context): LicenseLogic.AppState = withContext(Dispatchers.IO) {
        awaitStoredKey(context)
        val now = System.currentTimeMillis()
        val from = synchronized(this@LicenseManager) { LicenseLogic.touch(load(context), now).also { save(context, it) } }
        var state = from

        val key = from.subscriptionKey
        if (key == null) {
            // No subscription → demo path. Sync the demo start from the Worker (keyed to this device)
            // so clearing app data can't restart the 3-day demo. When online we trust the server's
            // start time; offline we keep whatever local state we have (offline grace).
            if (isOnline(context)) {
                val demo = backend.fetchDemo(DeviceId.get(context), start = false)
                if (demo != null && demo.hasDemo) {
                    val elapsed = (demo.serverTime - demo.startedAt).coerceAtLeast(0L)
                    val serverStart = now - elapsed
                    // Floor: once a start is recorded, the demo can never be made *newer* (a server
                    // glitch or a re-register can't extend/restart the 3-day demo). Only earlier wins.
                    val start = if (state.demoStartedAt > 0L) minOf(state.demoStartedAt, serverStart) else serverStart
                    state = state.copy(demoStartedAt = start, lastSeenAt = now)
                }
            }
            val resolved = LicenseLogic.resolve(state, LicenseLogic.VerifyOutcome.UNVERIFIED, now)
            return@withContext if (settle(context, from, state, resolved)) resolved else evaluate(context)
        }

        // Without a connection too: whose license it is needs no server.
        val outcome = if (isOnline(context) || heldByAnother(context, person(context, key))) {
            val status = verifyStored(context, key)
            if (status == LicenseStatus.ACTIVE) state = LicenseLogic.withVerifiedNow(state, now)
            outcomeOf(status)
        } else {
            LicenseLogic.VerifyOutcome.UNVERIFIED
        }
        val resolved = LicenseLogic.keepRefusal(isMasterKey(context), lastResolvedState(context), outcome, LicenseLogic.resolve(state, outcome, now))
        if (settle(context, from, state, resolved)) resolved else evaluate(context)
    }

    /**
     * Called from the "Ya me suscribí" entry screen. Saves the key only when verification is ACTIVE. [qrOwner]: the tags of the
     * account whose phone sent it by QR ([ownerTags]), empty when that phone did not say; null when it was typed here.
     */
    suspend fun activateSubscription(
        context: Context,
        rawKey: String,
        rawEmail: String? = null,
        qrOwner: List<String>? = null,
    ): LicenseStatus =
        withContext(Dispatchers.IO) {
            val key = rawKey.trim()
            if (key.isEmpty()) return@withContext LicenseStatus.INVALID_KEY
            val email = rawEmail?.trim()?.takeIf { it.isNotEmpty() }
            // A device activated before the limit existed is not brought under it by typing the same key again.
            val before = isMasterKey(context) && storedKey(context) == key && !prefs(context).getBoolean(KEY_COUNTED, false)
            val result = backend.verifyDetailed(key, DeviceId.get(context), email, person(context, key), counted = !before)
            if (result.status == LicenseStatus.ACTIVE) synchronized(this@LicenseManager) {
                val now = System.currentTimeMillis()
                val sameKey = load(context).subscriptionKey == key
                val byQr = LicensePerson.tiedByQr(
                    sent = qrOwner != null,
                    knownMaster = sameKey && isMasterKey(context),
                    wasByQr = prefs(context).getBoolean(KEY_BY_QR, false),
                )
                saveMaster(context, MasterKeyPolicy.markAfterActive(isMasterKey(context), result.masterKey, sameKey))
                save(context, LicenseLogic.withSubscriptionKey(load(context), key, now))
                // The email is kept when the Worker confirmed it (`email_ok`) against the Gumroad purchase, or for a master key (row 851:
                // never paired by, only the cloud backup secret). With an old Worker or no email nothing is kept, so nothing pairs by itself.
                // The key alone, sent again by a phone that lacks the email, does not take away the one already here.
                if (email != null || !sameKey) saveEmail(context, MasterKeyPolicy.emailToKeep(email, result.emailVerified, isMasterKey(context)))
                saveSharing(context, result)
                prefs(context).edit().putBoolean(KEY_COUNTED, result.counted)
                    .putBoolean(KEY_BY_QR, byQr)
                    .putStringSet(KEY_OWNER, qrOwner?.toSet()?.takeIf { byQr })
                    .apply()
                // Not every way in goes back through the gate (the QR, Ajustes, the TV's pill).
                saveResolved(context, LicenseLogic.AppState.SUBSCRIPTION_ACTIVE)
            }
            result.status
        }

    /** Re-checks the stored subscription (used by the renew / "ya pagué" screen). */
    suspend fun reverify(context: Context): LicenseStatus =
        withContext(Dispatchers.IO) {
            val key = load(context).subscriptionKey ?: return@withContext LicenseStatus.INVALID_KEY
            val status = verifyStored(context, key)
            if (status == LicenseStatus.ACTIVE) synchronized(this@LicenseManager) {
                val stored = load(context)
                if (stored.subscriptionKey == key) save(context, LicenseLogic.withVerifiedNow(stored, System.currentTimeMillis()))
            }
            status
        }
}
