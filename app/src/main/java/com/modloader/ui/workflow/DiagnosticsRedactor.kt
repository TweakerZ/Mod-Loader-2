package com.modloader.ui.workflow

/**
 * Removes user-identifying filesystem paths and common credential material from
 * diagnostic text. File basenames are kept so reports stay useful for support;
 * full folder paths, e-mail addresses and explicit secret values are not.
 */
internal object DiagnosticsRedactor {
    private val posixPath = Regex("""(?<![\w.-])/(?:[^\s/]+/)+[A-Za-z0-9._-]*""")
    private val windowsPath = Regex("""(?<![\w.-])[A-Za-z]:\\(?:[^\s\\]+\\)+[A-Za-z0-9._-]*""")
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val bearer = Regex("""(?i)\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]+""")
    private val secret = Regex(
        """(?i)\b(api[_-]?key|access[_-]?token|auth[_-]?token|token|secret|password|passwd|authorization|bearer)\b(\s*[:=]\s*)(\S+)"""
    )

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var result = text
        result = posixPath.replace(result, ::redactedPath)
        result = windowsPath.replace(result, ::redactedPath)
        result = email.replace(result, "<redacted-email>")
        result = bearer.replace(result) { match ->
            "${match.groupValues[1]} <redacted>"
        }
        result = secret.replace(result) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}<redacted>"
        }
        return result
    }

    private fun redactedPath(match: MatchResult): String {
        val value = match.value.trimEnd('/')
        val base = value
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
            .ifBlank { "path" }
        return "<redacted>/$base"
    }
}