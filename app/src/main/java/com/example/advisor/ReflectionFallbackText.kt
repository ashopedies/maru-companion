package com.example.advisor

/**
 * Wording for a Campfire reflection that fell back to Maru's local notes after a Gemini failure.
 * The player-facing reason stays friendly; technical detail goes only to [diagnostic].
 */
internal object ReflectionFallbackText {
    private const val LOCAL_SUFFIX = "Showing Maru's local notes instead."

    fun reason(failure: AdvisorRemoteResult.Failure): String {
        val lead = when (failure.kind) {
            // These messages talk about the user's question, which a reflection doesn't have.
            AskMaruErrorKind.BLOCKED_OR_EMPTY,
            AskMaruErrorKind.MALFORMED_RESPONSE,
            AskMaruErrorKind.BAD_REQUEST -> "Gemini couldn't finish this reflection."
            else -> failure.userMessage.trim()
        }
        return if (lead.contains("local notes", ignoreCase = true)) lead else "$lead $LOCAL_SUFFIX"
    }

    /** Safe for state and logs: error kind and HTTP status only, never keys or response bodies. */
    fun diagnostic(failure: AdvisorRemoteResult.Failure): String =
        buildString {
            append(failure.kind.name)
            failure.httpCode?.let { append(" (HTTP ").append(it).append(')') }
        }
}
