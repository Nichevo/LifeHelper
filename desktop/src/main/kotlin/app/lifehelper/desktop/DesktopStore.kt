package app.lifehelper.desktop

import app.lifehelper.data.TextStore
import com.sun.jna.platform.win32.Crypt32Util
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Where LifeHelper keeps its files on this PC: %APPDATA%\LifeHelper on Windows. The
 * LIFEHELPER_HOME setting (or lifehelper.home, for tests) points it somewhere else.
 */
object DataDir {
    val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)

    val dir: File by lazy {
        val base = (System.getProperty("lifehelper.home") ?: System.getenv("LIFEHELPER_HOME"))?.let(::File)
            ?: if (isWindows) File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "LifeHelper")
            else File(System.getProperty("user.home"), ".lifehelper")
        base.apply { mkdirs() }
    }
}

/** Seals bytes so only this PC's user can open them. */
interface Protector {
    fun seal(plain: ByteArray): ByteArray
    fun open(sealed: ByteArray): ByteArray
}

/**
 * Windows' own data protection (DPAPI): the key belongs to the Windows account, so the files
 * open only when that person is signed in, and no passphrase is needed.
 */
object WindowsProtector : Protector {
    override fun seal(plain: ByteArray): ByteArray = Crypt32Util.cryptProtectData(plain)
    override fun open(sealed: ByteArray): ByteArray = Crypt32Util.cryptUnprotectData(sealed)
}

/**
 * For running on Linux or a Mac while developing: AES-GCM with a key in a file that only this
 * user can read. Weaker than Windows' protection, since the key sits next to the data.
 */
class KeyFileProtector(dir: File) : Protector {
    private val key: SecretKeySpec by lazy {
        val f = File(dir, ".key")
        if (!f.exists()) {
            f.writeBytes(ByteArray(32).also(SecureRandom()::nextBytes))
            runCatching { Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString("rw-------")) }
        }
        SecretKeySpec(f.readBytes(), "AES")
    }

    override fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key)
        return c.iv + c.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
        return c.doFinal(sealed, 12, sealed.size - 12)
    }
}

fun defaultProtector(): Protector = if (DataDir.isWindows) WindowsProtector else KeyFileProtector(DataDir.dir)

/** One sealed document, replaced in a single step so a crash never leaves half a file. */
class DesktopStore(private val dir: File, name: String, private val protector: Protector) : TextStore {
    private val file = File(dir, name)

    override fun read(): String? {
        if (!file.exists()) return null
        val bytes = file.readBytes()
        if (bytes.isEmpty()) return null
        return protector.open(bytes).toString(Charsets.UTF_8)
    }

    override fun write(text: String) {
        val tmp = File(dir, file.name + ".new")
        tmp.writeBytes(protector.seal(text.toByteArray(Charsets.UTF_8)))
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    override fun delete() {
        file.delete()
    }
}
