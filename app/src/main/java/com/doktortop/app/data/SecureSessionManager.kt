package com.doktortop.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import java.util.Base64

data class PersistedSession(
    val token: String,
    val user: SessionUser,
    val demoMode: Boolean,
    val remembered: Boolean
)

/**
 * Storage abstraction allowing Android Keystore-backed EncryptedSharedPreferences in production
 * and deterministic in-memory storage in pure JVM unit tests.
 */
interface SessionKeyValueStore {
    fun readString(key: String): String?
    fun writeString(key: String, value: String)
    fun clearAll()
}

class InMemorySessionKeyValueStore : SessionKeyValueStore {
    private val map = LinkedHashMap<String, String>()
    override fun readString(key: String): String? = map[key]
    override fun writeString(key: String, value: String) { map[key] = value }
    override fun clearAll() { map.clear() }
    fun snapshotKeys(): Set<String> = map.keys.toSet()
    fun snapshotValues(): Collection<String> = map.values.toList()
}

/**
 * Android Keystore-backed EncryptedSharedPreferences store (AES256-GCM MasterKey + AES256-SIV keys + AES256-GCM values).
 * Handles key corruption / reinstall mismatches safely by purging corrupted storage and failing closed.
 */
class EncryptedSessionStore(context: Context) : SessionKeyValueStore {
    private val appCtx = context.applicationContext

    companion object {
        const val ENCRYPTED_PREFS_FILE = "doctortop_secure_session_v512"
    }

    private fun openPrefs(): SharedPreferences? {
        return try {
            val masterKey = MasterKey.Builder(appCtx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appCtx,
                ENCRYPTED_PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            // Corrupted encrypted prefs or invalid Keystore key (e.g., backup restore) -> wipe and fail closed
            purgeCorruptedFile()
            null
        }
    }

    private fun purgeCorruptedFile() {
        try {
            appCtx.deleteSharedPreferences(ENCRYPTED_PREFS_FILE)
        } catch (_: Exception) {
            try {
                appCtx.getSharedPreferences(ENCRYPTED_PREFS_FILE, Context.MODE_PRIVATE).edit().clear().apply()
            } catch (_: Exception) {}
        }
    }

    override fun readString(key: String): String? {
        val prefs = openPrefs() ?: return null
        return try {
            prefs.getString(key, null)
        } catch (_: Exception) {
            purgeCorruptedFile()
            null
        }
    }

    override fun writeString(key: String, value: String) {
        val prefs = openPrefs() ?: return
        try {
            prefs.edit().putString(key, value).apply()
        } catch (_: Exception) {
            purgeCorruptedFile()
        }
    }

    override fun clearAll() {
        val prefs = openPrefs()
        if (prefs != null) {
            try {
                prefs.edit().clear().apply()
                return
            } catch (_: Exception) {}
        }
        purgeCorruptedFile()
    }
}

/**
 * Pure JWT structural & expiration checker.
 * Respects the backend's actual JWT `exp` claim (24h TTL on DoctorTop server, no refresh endpoint).
 * Uses a 30-second clock-skew safety buffer so nearly-expired tokens prompt re-authentication cleanly.
 */
object JwtTokenValidator {
    private const val SKEW_BUFFER_MS = 30_000L

    fun extractExpirationMs(token: String): Long? {
        val trimmed = token.trim()
        val parts = trimmed.split(".")
        if (parts.size != 3 || parts.any { it.isBlank() }) return null
        return try {
            val payloadBytes = decodeBase64Url(parts[1])
            val json = JSONObject(String(payloadBytes, Charsets.UTF_8))
            if (!json.has("exp") || json.isNull("exp")) return null
            val expSec = json.getLong("exp")
            if (expSec <= 0L) null else expSec * 1000L
        } catch (_: Exception) {
            null
        }
    }

    fun isTokenValid(token: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (token.isNullOrBlank()) return false
        val expMs = extractExpirationMs(token) ?: return false
        return expMs > (nowMs + SKEW_BUFFER_MS)
    }

    private fun decodeBase64Url(segment: String): ByteArray {
        val normalized = segment.replace('-', '+').replace('_', '/')
        val pad = (4 - (normalized.length % 4)) % 4
        val padded = normalized + "=".repeat(pad)
        return Base64.getDecoder().decode(padded)
    }
}

/**
 * Authoritative session manager for DoctorTop 5.1.2.
 * - Remember Me OFF: session lives strictly in volatile memory; ZERO credentials or tokens written to disk.
 * - Remember Me ON: session (token + user metadata, NEVER password) is encrypted via Android Keystore-backed
 *   EncryptedSharedPreferences and restored across process restarts while the JWT `exp` remains valid.
 * - Expired / invalid / corrupted persisted tokens are automatically purged and require fresh sign-in.
 */
class SecureSessionManager(
    private val store: SessionKeyValueStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()

    @Volatile
    private var memorySession: PersistedSession? = null

    @Volatile
    private var loadedFromDisk: Boolean = false

    @Volatile
    var lastExpiredNoticePending: Boolean = false
        private set

    companion object {
        private const val KEY_SESSION_JSON = "encrypted_session_payload"

        @Volatile
        private var instance: SecureSessionManager? = null

        fun get(ctx: Context): SecureSessionManager {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: SecureSessionManager(EncryptedSessionStore(ctx.applicationContext)).also {
                    instance = it
                }
            }
        }
    }

    fun saveSession(token: String, user: SessionUser, demoMode: Boolean, rememberMe: Boolean) = synchronized(lock) {
        lastExpiredNoticePending = false
        val session = PersistedSession(
            token = token,
            user = user,
            demoMode = demoMode,
            remembered = rememberMe
        )
        memorySession = session
        loadedFromDisk = true
        if (rememberMe && JwtTokenValidator.isTokenValid(token, clock())) {
            store.writeString(KEY_SESSION_JSON, encodeSession(session))
        } else {
            // Remember Me disabled -> guarantee zero persisted tokens remain on disk
            store.clearAll()
        }
    }

    fun updateUser(user: SessionUser) = synchronized(lock) {
        val current = currentSessionLocked() ?: return@synchronized
        val updated = current.copy(user = user)
        memorySession = updated
        if (updated.remembered) {
            store.writeString(KEY_SESSION_JSON, encodeSession(updated))
        }
    }

    fun currentSession(): PersistedSession? = synchronized(lock) {
        currentSessionLocked()
    }

    fun token(): String? = currentSession()?.token

    fun currentUser(): SessionUser? = currentSession()?.user

    fun isRemembered(): Boolean = currentSession()?.remembered == true

    fun consumeExpiredNotice(): Boolean = synchronized(lock) {
        val v = lastExpiredNoticePending
        lastExpiredNoticePending = false
        v
    }

    fun clearSession() = synchronized(lock) {
        memorySession = null
        loadedFromDisk = true
        store.clearAll()
    }

    /** Test-only helper simulating an OS process kill (clears volatile memory while keeping encrypted disk store intact). */
    fun simulateProcessRestartForTest() = synchronized(lock) {
        memorySession = null
        loadedFromDisk = false
    }

    private fun currentSessionLocked(): PersistedSession? {
        val existing = memorySession
        if (existing != null) {
            if (!JwtTokenValidator.isTokenValid(existing.token, clock())) {
                memorySession = null
                store.clearAll()
                lastExpiredNoticePending = true
                return null
            }
            return existing
        }

        if (loadedFromDisk) return null
        loadedFromDisk = true

        val raw = store.readString(KEY_SESSION_JSON) ?: return null
        val decoded = decodeSession(raw)
        if (decoded == null) {
            // Corrupted session JSON -> purge & fail closed
            store.clearAll()
            return null
        }
        if (!decoded.remembered || !JwtTokenValidator.isTokenValid(decoded.token, clock())) {
            store.clearAll()
            if (decoded.remembered) lastExpiredNoticePending = true
            return null
        }
        memorySession = decoded
        return decoded
    }

    private fun encodeSession(s: PersistedSession): String = JSONObject().apply {
        put("token", s.token)
        put("demoMode", s.demoMode)
        put("remembered", s.remembered)
        put("user", JSONObject().apply {
            put("id", s.user.id)
            put("role", s.user.role.name)
            put("fullName", s.user.fullName)
            put("username", s.user.username)
            put("email", s.user.email ?: JSONObject.NULL)
            put("phone", s.user.phone)
            put("phoneVerified", s.user.phoneVerified)
            put("countryCode", s.user.countryCode ?: JSONObject.NULL)
            put("preferredLanguage", s.user.preferredLanguage)
            put("clinicId", s.user.clinicId ?: JSONObject.NULL)
        })
    }.toString()

    private fun decodeSession(raw: String): PersistedSession? {
        return try {
            val root = JSONObject(raw)
            val tok = root.optString("token", "")
            val uObj = root.optJSONObject("user") ?: return null
            val id = uObj.optString("id", "")
            if (tok.isBlank() || id.isBlank()) return null
            val user = SessionUser(
                id = id,
                role = Role.parse(uObj.optString("role", "PATIENT")),
                fullName = uObj.optString("fullName", ""),
                username = uObj.optString("username", ""),
                email = if (uObj.isNull("email")) null else uObj.optString("email"),
                phone = uObj.optString("phone", ""),
                phoneVerified = uObj.optBoolean("phoneVerified", false),
                countryCode = if (uObj.isNull("countryCode")) null else uObj.optString("countryCode"),
                preferredLanguage = uObj.optString("preferredLanguage", "en"),
                clinicId = if (uObj.isNull("clinicId")) null else uObj.optString("clinicId")
            )
            PersistedSession(
                token = tok,
                user = user,
                demoMode = root.optBoolean("demoMode", false),
                remembered = root.optBoolean("remembered", false)
            )
        } catch (_: Exception) {
            null
        }
    }
}
