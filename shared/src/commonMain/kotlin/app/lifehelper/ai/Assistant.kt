package app.lifehelper.ai

import app.lifehelper.core.Journal
import app.lifehelper.core.Memory
import app.lifehelper.core.ModelText
import app.lifehelper.core.Patterns
import app.lifehelper.core.Safety
import app.lifehelper.core.Tagger
import app.lifehelper.core.Variety
import app.lifehelper.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What happens after an entry is saved. The rule-based steps run at once and always;
 * the on-device model, if it is on and ready, then improves tags and the reflection
 * and gives a second safety opinion that can only raise the level.
 */
object Assistant {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _safety = MutableStateFlow(Safety.Level.NONE)
    /** Raised when the model's safety check finds more than the keyword check did. */
    val safety: StateFlow<Safety.Level> = _safety.asStateFlow()
    fun dismissSafety() { _safety.value = Safety.Level.NONE }

    private val _working = MutableStateFlow(false)
    val working: StateFlow<Boolean> = _working.asStateFlow()

    /** The device's model, if it has one. Everything works without it. */
    @Volatile var model: TextModel? = null

    fun start() {
        scope.launch {
            model?.refresh()
            Repo.update { Patterns.apply(it, Repo.byId, Repo.today()) }
        }
    }

    fun modelOn(): Boolean = Repo.state.value.settings.useOnDeviceModel && model?.ready() == true

    /** Asks the model, when it is on and ready. Null otherwise or on any problem. */
    suspend fun generate(prompt: String, maxTokens: Int = 200, temperature: Float = 0.2f): String? =
        if (modelOn()) model?.generate(prompt, maxTokens, temperature) else null

    /** [shownLevel] is what the keyword check already showed the person. */
    fun afterSave(entryId: String, shownLevel: Safety.Level) {
        val state = Repo.state.value
        val entry = state.entries.firstOrNull { it.id == entryId } ?: return
        val item = Repo.byId[entry.promptId]
        // The model should see the question as it was asked: the wording shown, or the follow-up.
        val asked = item?.let { if (entry.followUpOf != null) it.followUp ?: it.text else Variety.text(it, entry.variant) }
        val ruleTags = Tagger.tag(entry, item, state.profile.people, state.profile.tagIgnores)
        Repo.update { s ->
            Patterns.apply(Journal.updateEntry(s, entryId) { it.copy(tags = ruleTags) }, Repo.byId, Repo.today())
        }
        if (!modelOn()) return

        scope.launch {
            _working.value = true
            try {
                val text = listOfNotNull(entry.choice, entry.text).joinToString("\n")
                if (entry.text.isNotBlank()) {
                    val level = ModelText.combineSafety(shownLevel, ModelText.parseSafety(generate(ModelText.safetyPrompt(text), maxTokens = 5, temperature = 0f)))
                    if (level.ordinal > shownLevel.ordinal) _safety.value = level
                }
                val modelTags = if (entry.text.isNotBlank() && item != null) {
                    ModelText.parseTags(generate(ModelText.tagPrompt(asked ?: item.text, entry.choice, entry.text), maxTokens = 120, temperature = 0f))
                } else null
                val tags = ModelText.mergeTags(ruleTags, modelTags, item?.themes ?: emptyList())
                val reflection = if (item != null && entry.followUpOf == null) {
                    val now = Repo.state.value
                    val facts = Memory.relevantFacts(now, item)
                    val memory = Memory.recall(now, Repo.byId, item, entry.day, excludeId = entry.id)
                    ModelText.checkReflection(generate(ModelText.reflectionPrompt(item.copy(text = asked ?: item.text), entry.choice, entry.text, facts, memory), maxTokens = 160, temperature = 0.4f))
                } else null
                Repo.update { s ->
                    val updated = Journal.updateEntry(s, entryId) { e ->
                        e.copy(tags = if (e.tags?.confirmed == true) e.tags else tags, reflection = reflection ?: e.reflection)
                    }
                    Patterns.apply(updated, Repo.byId, Repo.today())
                }
            } finally {
                _working.value = false
            }
        }
    }
}
