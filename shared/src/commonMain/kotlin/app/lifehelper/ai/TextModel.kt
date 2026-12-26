package app.lifehelper.ai

/** A language model on the device: Gemini Nano on the phone, Ollama on a PC. Optional everywhere. */
interface TextModel {
    fun ready(): Boolean
    suspend fun refresh()

    /** One prompt in, text out. Null on any problem. */
    suspend fun generate(prompt: String, maxTokens: Int, temperature: Float): String?
}
