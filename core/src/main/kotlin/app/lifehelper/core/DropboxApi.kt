package app.lifehelper.core

import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * The little of Dropbox's HTTP API that sync needs: signing in without an app secret (PKCE,
 * with the code shown on Dropbox's page to paste back), and reading and writing one file at a
 * time in the app's own folder. Paths like "/lifehelper-pc.lhsync" are inside that folder.
 */
class DropboxApi(private val appKey: String, private val http: Http = JvmHttp) {

    fun interface Http {
        fun post(url: String, headers: Map<String, String>, body: ByteArray): Response
    }

    class Response(val code: Int, val body: ByteArray) {
        val text: String get() = body.toString(Charsets.UTF_8)
    }

    /** Access token and when it stops working, in epoch milliseconds. */
    data class Access(val token: String, val expiresAt: Long)

    data class SignIn(val refreshToken: String, val access: Access)

    /** Signed out, or access was taken back: sign in again. */
    class SignedOut(message: String) : Exception(message)

    class Failed(val code: Int, message: String) : Exception(message)

    fun authorizeUrl(challenge: String): String =
        "https://www.dropbox.com/oauth2/authorize?" + form(
            "client_id" to appKey,
            "response_type" to "code",
            "token_access_type" to "offline",
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
        )

    /** Trades the code from Dropbox's page for lasting access. */
    fun signIn(code: String, verifier: String, now: Long): SignIn {
        val body = tokenCall("grant_type" to "authorization_code", "code" to code.trim(), "client_id" to appKey, "code_verifier" to verifier)
        val refresh = body["refresh_token"]?.jsonPrimitive?.content ?: throw Failed(200, "Dropbox gave no lasting access")
        return SignIn(refresh, access(body, now))
    }

    fun refresh(refreshToken: String, now: Long): Access =
        access(tokenCall("grant_type" to "refresh_token", "refresh_token" to refreshToken, "client_id" to appKey), now)

    /** The file's bytes, or null if there is no such file yet. */
    fun download(access: String, path: String): ByteArray? {
        val r = http.post(
            "https://content.dropboxapi.com/2/files/download",
            mapOf(
                "Authorization" to "Bearer $access",
                // The body is empty, but Dropbox refuses the form type Java would otherwise send.
                "Content-Type" to "text/plain",
                "Dropbox-API-Arg" to arg(buildJsonObject { put("path", JsonPrimitive(path)) }),
            ),
            ByteArray(0),
        )
        if (r.code == 409 && r.text.contains("not_found")) return null
        check(r)
        return r.body
    }

    /** Writes the file, replacing any earlier version. */
    fun upload(access: String, path: String, bytes: ByteArray) {
        val r = http.post(
            "https://content.dropboxapi.com/2/files/upload",
            mapOf(
                "Authorization" to "Bearer $access",
                "Content-Type" to "application/octet-stream",
                "Dropbox-API-Arg" to arg(
                    buildJsonObject {
                        put("path", JsonPrimitive(path))
                        put("mode", JsonPrimitive("overwrite"))
                        put("mute", JsonPrimitive(true))
                    },
                ),
            ),
            bytes,
        )
        check(r)
    }

    private fun tokenCall(vararg params: Pair<String, String>): JsonObject {
        val r = http.post(
            "https://api.dropboxapi.com/oauth2/token",
            mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            form(*params).toByteArray(),
        )
        if (r.code == 400 && r.text.contains("invalid_grant")) throw SignedOut("Dropbox access has ended. Connect again.")
        check(r)
        return json.parseToJsonElement(r.text).jsonObject
    }

    private fun access(body: JsonObject, now: Long): Access {
        val token = body["access_token"]?.jsonPrimitive?.content ?: throw Failed(200, "Dropbox gave no access token")
        val seconds = body["expires_in"]?.jsonPrimitive?.long ?: 3600
        return Access(token, now + seconds * 1000)
    }

    private fun check(r: Response) {
        if (r.code in 200..299) return
        if (r.code == 401) throw SignedOut("Dropbox access has ended. Connect again.")
        throw Failed(r.code, "Dropbox said ${r.code}")
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** A fresh secret for one sign-in, kept on the device until the code comes back. */
        fun newVerifier(): String {
            val bytes = ByteArray(48).also(SecureRandom()::nextBytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun challenge(verifier: String): String {
            val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash)
        }

        private fun form(vararg params: Pair<String, String>) =
            params.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }

        /** Dropbox wants this header as ASCII, so anything else is escaped. */
        internal fun arg(o: JsonObject): String = buildString {
            o.toString().forEach { c -> if (c.code < 0x7f) append(c) else append("\\u%04x".format(c.code)) }
        }
    }

    /** Plain JVM networking: works on Android and on a PC. Call it off the main thread. */
    object JvmHttp : Http {
        override fun post(url: String, headers: Map<String, String>, body: ByteArray): Response {
            val c = URI(url).toURL().openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.connectTimeout = 15_000
                c.readTimeout = 60_000
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                return Response(code, stream?.use { it.readBytes() } ?: ByteArray(0))
            } finally {
                c.disconnect()
            }
        }
    }
}
