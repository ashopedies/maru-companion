package com.example.advisor

import com.example.data.CompanionReflectionTopic

/**
 * What a Campfire reflection may ask Gemini, decided by memory-sharing consent when the payload is built.
 *
 * [notedPrompt] can quote Maru's local observations, memories, gear history and guild notes, so it leaves
 * the device only while sharing is on. Otherwise the request is worded from the topic alone.
 */
class CompanionReflectionPrompt(
    val topic: CompanionReflectionTopic,
    private val notedPrompt: String
) {
    fun textFor(memorySharingAllowed: Boolean): String =
        if (memorySharingAllowed && notedPrompt.isNotBlank() && notedPrompt.length <= MAX_NOTED_PROMPT_CHARS) {
            notedPrompt.replace("<", "‹").replace(">", "›")
        } else {
            topicOnlyText(topic)
        }

    companion object {
        /** Over this, the topic-only wording is sent instead: cutting text could drop its safety instructions. */
        const val MAX_NOTED_PROMPT_CHARS = 2_400

        fun topicOnlyText(topic: CompanionReflectionTopic): String {
            val request = when (topic) {
                CompanionReflectionTopic.MILESTONE ->
                    "Give a brief, warm campfire reflection on where this character stands right now."
                CompanionReflectionTopic.EQUIPMENT_FAREWELL ->
                    "Give a brief, warm campfire reflection on the gear this character is wearing right now."
                CompanionReflectionTopic.MEMORY_RECALL,
                CompanionReflectionTopic.JOURNEY ->
                    "Give a brief, grounded fireside reflection on this character as they are right now."
                CompanionReflectionTopic.WHAT_TODAY ->
                    "Offer a short, practical campfire reflection on what this character might enjoy focusing on today."
            }
            return "$request Use only the current snapshot provided. Don't mention or guess at past events, " +
                "and don't invent prices, gold per hour, drop rates or completion times."
        }
    }
}
