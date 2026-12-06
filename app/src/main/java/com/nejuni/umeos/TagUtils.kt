package com.nejuni.umeos

import androidx.compose.ui.graphics.Color
import java.util.concurrent.ConcurrentHashMap

internal fun ProtoColor.toComposeColor(): Color = Color(
    red = red.coerceIn(0f, 1f),
    green = green.coerceIn(0f, 1f),
    blue = blue.coerceIn(0f, 1f),
    alpha = if (alpha <= 0f) 1f else alpha.coerceIn(0f, 1f)
)

internal fun Color.toProtoColor(): ProtoColor = ProtoColor(
    red = red,
    green = green,
    blue = blue,
    alpha = alpha
)

/** Rejects nested quantifiers / catastrophic backtracking patterns before sending to server. */
internal fun isValidTagPattern(pattern: String): Boolean {
    if (pattern.isBlank() || pattern.length > 256) return false
    if (Regex("\\([^)]*[+*][^)]*\\)[+*?]").containsMatchIn(pattern)) return false
    return runCatching { Regex("^(?:$pattern)$") }.isSuccess
}

private val regexCache = ConcurrentHashMap<String, Regex?>()

private fun compileAnchoredRegex(pattern: String): Regex? {
    if (regexCache.containsKey(pattern)) return regexCache[pattern]
    val compiled = if (isValidTagPattern(pattern)) runCatching { Regex("^(?:$pattern)$") }.getOrNull() else null
    if (regexCache.size > 256) regexCache.clear()
    regexCache[pattern] = compiled
    return compiled
}

internal fun resolveTagMetadata(tag: String, rules: Map<String, TagMetadata>): TagMetadata? {
    if (rules.isEmpty()) return null
    rules[tag]?.let { return it }
    for ((pattern, meta) in rules) {
        if (compileAnchoredRegex(pattern)?.matches(tag) == true) return meta
    }
    return null
}

internal fun extractInlineTags(content: String): List<String> =
    Regex("(?<![\\w\\\\])#([\\p{L}\\p{N}_'+/-]+)")
        .findAll(content)
        .map { it.groupValues[1] }
        .distinct()
        .toList()

internal fun memoShouldBlur(memo: Memo, rules: Map<String, TagMetadata>): Boolean {
    if (rules.isEmpty()) return false
    val allTags = if (memo.tags.isNotEmpty()) memo.tags else extractInlineTags(memo.content)
    return allTags.any { resolveTagMetadata(it, rules)?.blurContent == true }
}

internal data class HierarchicalTagNode(
    val fullPath: String,
    val segment: String,
    val directCount: Int,
    val totalCount: Int,
    val depth: Int,
    val children: List<HierarchicalTagNode>
)

/**
 * Builds a hierarchical tag tree from flat `a/b/c -> count` entries so `project/alpha`
 * rolls up under `project` even if `project` itself has 0 direct uses.
 */
internal fun buildHierarchicalTags(tagCounts: Map<String, Int>): List<HierarchicalTagNode> {
    class MutableNode(val fullPath: String, val segment: String, var directCount: Int = 0) {
        val children = linkedMapOf<String, MutableNode>()
        fun toImmutable(depth: Int): HierarchicalTagNode {
            val childNodes = children.values.map { it.toImmutable(depth + 1) }
                .sortedWith(compareByDescending<HierarchicalTagNode> { it.totalCount }.thenBy { it.segment })
            val total = maxOf(directCount, directCount + childNodes.sumOf { it.totalCount })
            return HierarchicalTagNode(fullPath, segment, directCount, total, depth, childNodes)
        }
    }

    val roots = linkedMapOf<String, MutableNode>()
    for ((rawTag, count) in tagCounts) {
        val parts = rawTag.split('/').filter { it.isNotBlank() }
        if (parts.isEmpty()) continue
        var map = roots
        var pathSoFar = ""
        var current: MutableNode? = null
        for (part in parts) {
            pathSoFar = if (pathSoFar.isEmpty()) part else "$pathSoFar/$part"
            current = map.getOrPut(part) { MutableNode(pathSoFar, part) }
            map = current.children
        }
        current?.directCount = count
    }
    return roots.values.map { it.toImmutable(0) }
        .sortedWith(compareByDescending<HierarchicalTagNode> { it.totalCount }.thenBy { it.segment })
}

internal object TagFilters {
    fun forTag(tag: String): String = "\"${escapeCel(tag)}\" in tags"

    fun forAnyOf(tags: List<String>): String {
        if (tags.isEmpty()) return "1 = 0"
        return tags.chunked(500).joinToString(" || ") { chunk ->
            val list = chunk.joinToString(",", "[", "]") { "\"${escapeCel(it)}\"" }
            "tag in $list"
        }
    }

    fun forPrefix(prefix: String): String =
        "tags.exists(t, t.startsWith(\"${escapeCel(prefix)}\"))"

    fun forRule(rule: String, tagCounts: Map<String, Int>, maxFilterLength: Int = 8192): String? {
        if (!hasRegexSyntax(rule)) return forTag(rule)
        if (rule.endsWith(".*")) {
            val prefix = rule.dropLast(2)
            if (!hasRegexSyntax(prefix)) return forPrefix(prefix)
        }
        val pattern = compileAnchoredRegex(rule) ?: return null
        val matched = tagCounts.keys.filter { it == rule || pattern.matches(it) }.sorted()
        if (matched.isEmpty()) return "1 = 0"
        if (matched.size == 1) return forTag(matched.first())
        val filter = forAnyOf(matched)
        return if (filter.length <= maxFilterLength) filter else null
    }

    private fun hasRegexSyntax(s: String): Boolean =
        s.any { it in ".*+?^\${}()|[]\\" }
}
