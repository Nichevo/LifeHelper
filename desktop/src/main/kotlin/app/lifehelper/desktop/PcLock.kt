package app.lifehelper.desktop

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * An optional PIN for LifeHelper on this PC, asked for when it opens and after it has been in
 * the background a while. The data itself is already sealed to the Windows account; this keeps
 * it private on a PC that is signed in and left open. Only a salted hash of the PIN is kept.
 */
object PcLock {
    const val MIN_LENGTH = 4
    /** Minutes in the background before the PIN is asked for again. */
    const val DEFAULT_MINUTES = 5

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** When the window last went to the background, or 0 while it is in front. */
    @Volatile private var awaySince = 0L
    private var failures = 0

    val isSet: Boolean get() = Prefs.get(HASH_KEY) != null
    val minutes: Int get() = Prefs.get(MINUTES_KEY)?.toIntOrNull() ?: DEFAULT_MINUTES

    /** Locks straight away if a PIN is set, as the app opens. */
    fun start() { _locked.value = isSet }

    fun set(pin: String) {
        require(pin.length >= MIN_LENGTH)
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        Prefs.set(HASH_KEY, b64(salt) + ":" + b64(hash(pin, salt)))
        _locked.value = false
    }

    fun clear() {
        Prefs.set(HASH_KEY, null)
        _locked.value = false
    }

    fun setMinutes(m: Int) = Prefs.set(MINUTES_KEY, m.toString())

    fun matches(pin: String): Boolean {
        val (salt, want) = Prefs.get(HASH_KEY)?.split(':')?.takeIf { it.size == 2 }
            ?.let { Base64.getDecoder().decode(it[0]) to Base64.getDecoder().decode(it[1]) } ?: return true
        return MessageDigest.isEqual(hash(pin, salt), want)
    }

    /** True if [pin] unlocked. After a few wrong tries each new try waits longer, so guessing is slow. */
    fun unlock(pin: String): Boolean {
        if (failures >= 3) Thread.sleep(minOf(30_000L, 1_000L shl (failures - 3)))
        return if (matches(pin)) {
            failures = 0
            _locked.value = false
            true
        } else {
            failures++
            false
        }
    }

    /** Ctrl+L: locks now, if a PIN is set. */
    fun lockNow() { if (isSet) _locked.value = true }

    fun wentAway(now: Long = System.currentTimeMillis()) { if (awaySince == 0L) awaySince = now }

    /** Back in front: locks again if it was away for longer than the set minutes. */
    fun cameBack(now: Long = System.currentTimeMillis()) {
        val since = awaySince
        awaySince = 0L
        if (isSet && since != 0L && now - since >= minutes * 60_000L) _locked.value = true
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 210_000, 256)).encoded

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

    private const val HASH_KEY = "lock.pin"
    private const val MINUTES_KEY = "lock.minutes"
}
