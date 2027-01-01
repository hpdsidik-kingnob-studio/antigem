package ai.antigem.data.skills

/**
 * Canonicalizes GitHub repository inputs before batch de-duplication.
 *
 * Accepts owner/repo, HTTP(S) GitHub URLs, and GitHub tree/blob paths.
 * Query strings and fragments are intentionally discarded because they do not
 * affect the repository snapshot requested by the bridge.
 */
internal fun normalizeSkillSourceInput(raw: String): String {
    val value = raw.trim().substringBefore('#').substringBefore('?').trimEnd('/')
    if (value.isBlank()) return ""

    val githubUrl = Regex("^https?://(?:www\\.)?github\\.com/(.+)$", RegexOption.IGNORE_CASE)
    val match = githubUrl.matchEntire(value)
    val bare = if (match != null) {
        match.groupValues[1]
    } else {
        val hasScheme = value.contains("://")
        val looksLikeOwnerRepo = Regex("[^/\\s]+/[^/\\s]+(?:/(?:tree|blob)/.+)?", RegexOption.IGNORE_CASE)
            .matches(value)
        if (hasScheme || !looksLikeOwnerRepo) return value.removeSuffix(".git")
        value
    }

    val path = bare.trim('/').removeSuffix(".git")
    if (!Regex("[^/\\s]+/[^/\\s]+(?:/(?:tree|blob)/.+)?", RegexOption.IGNORE_CASE).matches(path)) {
        return value.removeSuffix(".git")
    }
    return "https://github.com/$path"
}
