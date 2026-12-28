package app.lifehelper.data

/** One encrypted document on the device: the phone's Keystore file, or a protected file on the PC. */
interface TextStore {
    fun read(): String?
    fun write(text: String)
    fun delete()
}

/** Logging that each platform points at its own log. */
object Logs {
    @Volatile
    var sink: (level: Char, message: String, error: Throwable?) -> Unit = { level, message, error ->
        System.err.println("LifeHelper $level: $message")
        error?.printStackTrace()
    }

    fun e(message: String, error: Throwable? = null) = sink('E', message, error)
    fun w(message: String, error: Throwable? = null) = sink('W', message, error)
    fun i(message: String) = sink('I', message, null)
}
