package com.restorationai.android.data

/**
 * The daily note written on the phone when no AI is available. It only lists what was logged: an
 * adjuster may read it, so it never states work, equipment or conditions nobody recorded.
 */
object DailyNote {
    fun offline(projectName: String, address: String, notes: String, logged: String): String = buildString {
        appendLine("### Daily note: $projectName")
        appendLine("Address: ${address.ifBlank { "not entered" }}")
        appendLine()
        appendLine("#### Field notes")
        appendLine(notes.ifBlank { "None entered." })
        appendLine()
        appendLine("#### Logged on this job")
        append(logged.ifBlank { "Nothing logged yet." }.trimEnd())
    }

    /** The note without markdown marks, for reading on the phone and pasting into another app. */
    fun plain(note: String): String =
        note.lines().joinToString("\n") { it.replace(Regex("^#+\\s*"), "").replace("**", "") }.trim()

    /** What the AI is told. The same rule applies: only what was logged. */
    fun prompt(projectName: String, address: String, notes: String, logged: String): String = """
Write a daily note for a water damage mitigation job. An insurance adjuster will read it.
Use only the facts below. Do not add equipment, work, containment, water category or class, causes, dates or conclusions that are not listed. If something is missing, leave it out. Do not give arrival or departure times.
Keep it short: what was found, readings, equipment, and anything still to do that is listed.

Job: $projectName
Address: $address
Field notes: ${notes.ifBlank { "none" }}
Logged on this job:
${logged.ifBlank { "nothing logged yet" }}
""".trim()
}
