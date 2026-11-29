# 18 — Tags Guide (Android / Kotlin + Compose)

How to **get tags** from a Memos server in an Android client, end to end: per-memo tags, aggregate tag counts, display rules, and tag filtering. The Memos API does not expose a `TagService`; tags are derived from each memo's content and surfaced through three places:

1. **`Memo.tags`** — `repeated string` on every memo (output-only). Source of truth for "what tags are on this memo".
2. **`UserStats.tag_counts`** — `map<string, int32>` returned by `GetUserStats` / `ListUserStats`. Source of truth for "how many memos use each tag".
3. **`UserSetting` with key `TAGS`** — a `TagsSetting` map of pattern → `TagMetadata`. The user's display rules (color, blur-content) for tags.

There is no `CreateTag` / `DeleteTag` RPC. Tags appear and disappear as memos do, because they are extracted from memo content by the server-side markdown parser. A client that wants a tag cloud calls `GetUserStats`, reads `tag_counts`, and renders. A client that wants per-memo chips reads `Memo.tags`. A client that wants to filter the memo list by tag builds a CEL filter and sends it to `ListMemos`.

This doc covers all three paths with Kotlin code that runs on compile SDK 36 / Android 16, using OkHttp, kotlinx-serialization, and Jetpack Compose. It assumes you have already wired PAT authentication, the base URL, and the `Authorization: Bearer memos_pat_…` header as described in [02-authentication.md](02-authentication.md) and [12-android-quickstart.md](12-android-quickstart.md).

---

## 18.1 Where tags come from

Tags are extracted from the memo's Markdown content by the server, not stored client-side. The grammar is the Memos tag extension to CommonMark:

- A `#` followed by a tag body introduces a tag.
- The body is terminated by whitespace, punctuation, or another `#`.
- Unicode letters, digits, `_`, `-`, `'`, `+`, `/` are allowed inside the body. Examples: `#work`, `#project/alpha`, `#café`, `#O'Brien`.
- A `#` at the start of a heading is **not** a tag (it is an `ATX` heading marker), so `# Release notes` produces no tag. `# Release notes #v2` produces one tag: `v2`.
- Escaped `#` (`\#`) is not a tag introducer.
- Tags are deduplicated per memo, preserving the case of the first occurrence. `#Work #work #WORK` becomes `["Work"]`.

The extraction runs on the server whenever a memo is created or updated, and the result is stored in `Memo.Payload.Tags` (a `repeated string` in the binary protobuf payload, serialized as JSON in `memo.payload.tags`). The `Memo.tags` API field is read from that payload — there is no separate tags table.

### 18.1.1 Tag rules (display rules) vs. tags

Two distinct concepts:

- **Tags** — the actual strings extracted from content. Emitted in `Memo.tags` and counted in `UserStats.tag_counts`.
- **Tag rules** — entries in `UserSetting` (`key = TAGS`) that give a tag a color and/or mark its memos as blurred. A rule's *key* is an anchored regex pattern (`^(?:pattern)$`); an exact key match takes the fast path. The web client calls these "tag rules" in the Settings UI; the API calls them `TagsSetting`.

A tag can exist on memos without having a rule, and a rule can exist without any memo carrying its tag (the rule's regex may match nothing yet). Your client should treat the two independently: read `tag_counts` for "what tags are in use" and `TagsSetting` for "how to display them".

---

## 18.2 Per-memo tags: `Memo.tags`

Every `Memo` returned by `GetMemo`, `ListMemos`, `ListMemos` (comments now included as of 26.11.2 — see [16-api-changes-26.11.2-26.11.3.md](16-api-changes-26.11.2-26.11.3.md) §11), `CreateMemo`, `UpdateMemo`, and `GetMemoByName` includes the `tags` field (output-only, repeated string). You cannot set tags directly; they are derived from `content`.

### 18.2.1 JSON shape

```json
{
  "name": "memos/AbCdEf",
  "uid": "AbCdEf",
  "content": "Standup notes #work #project/alpha\n- shipped v2",
  "tags": ["work", "project/alpha"],
  "snippet": "Standup notes #work #project/alpha - shipped v2…",
  "property": {
    "hasLink": false,
    "hasCode": false,
    "hasTaskList": true,
    "hasIncompleteTasks": true,
    "title": "Standup notes"
  },
  "commentCount": 3,
  "createTime": "2026-11-21T09:30:00Z",
  "updateTime": "2026-11-21T09:31:00Z"
}
```

Notes:

- `tags` is empty (`[]`) when the content has no `#tag` syntax. It is never `null` because `protojson` is generated with `EmitDefaultValues: true`.
- Tags are deduplicated. `#work #work #Work` (mixed case) yields `["work"]` — the first occurrence's case wins.
- The order in `tags` matches the first-occurrence order in `content`.

### 18.2.2 Kotlin model

```kotlin
@Serializable
data class Memo(
    val name: String,
    val uid: String,
    val content: String,
    val tags: List<String> = emptyList(),
    val snippet: String = "",
    val property: MemoProperty? = null,
    val commentCount: Int = 0,
    val createTime: String? = null,
    val updateTime: String? = null,
    // ...see 14-data-models.md for the full set
)

@Serializable
data class MemoProperty(
    val hasLink: Boolean = false,
    val hasCode: Boolean = false,
    val hasTaskList: Boolean = false,
    val hasIncompleteTasks: Boolean = false,
    val title: String = "",
)
```

You do not need a separate `TagsApi`. `Memo.tags` arrives with every memo you already fetch. The work is in displaying and aggregating.

---

## 18.3 Aggregate tag counts: `GetUserStats` / `ListUserStats`

To build a tag cloud, a tag list, or a "tags used by this user" sidebar, call `GetUserStats`. The response includes `tag_counts: map<string, int32>`.

### 18.3.1 Endpoints

| RPC | REST | Who can call |
|---|---|---|
| `GetUserStats` | `GET /api/users/{user}:getStats` | Public; `attachmentStorageBytes` only for the caller's own stats |
| `ListUserStats` | `GET /api/users/-/stats` (all) or `GET /api/users/{user}/stats` (one) | Public; ARCHIVED state only counts the caller's own |

### 18.3.2 Query parameters

| Param | Type | Meaning |
|---|---|---|
| `filter` | string (CEL) | Same grammar as `ListMemos` (see [10-filter-cel-syntax.md](10-filter-cel-syntax.md)). E.g. `visibility == "PUBLIC"` or `parent == null` (top-level memos only). |
| `state` | string | `NORMAL` (default) or `ARCHIVED`. ARCHIVED only counts the caller's own memos. (`GetUserStats` does not take `state`.) |

### 18.3.3 Response

```json
{
  "name": "users/steven/stats",
  "totalMemoCount": 142,
  "memoTypeStats": {
    "linkCount": 12,
    "codeCount": 4,
    "todoCount": 30,
    "undoCount": 8
  },
  "tagCounts": {
    "work": 50,
    "personal": 30,
    "project/alpha": 10,
    "project/beta": 8
  },
  "pinnedMemos": ["memos/AbCdEf", "memos/GhIjKl"],
  "memoCreatedTimestamps": ["2026-11-21T09:30:00Z", ...],
  "memoUpdatedTimestamps": ["2026-11-21T09:31:00Z", ...],
  "attachmentStorageBytes": "12345678"
}
```

Notes:

- `tagCounts` is a JSON object, not an array. Keys are tag strings; values are the number of memos (matching the filter and visible to the caller) carrying that tag.
- `attachmentStorageBytes` is encoded as a string in JSON (it is `int64` in protobuf; JSON has no 64-bit integer type). Parse it with `.toLong()` in Kotlin.
- As of 26.11.2, comments are counted as memos and their tags are included in `tagCounts`. Filter with `parent == null` to count top-level memos only — see [16-api-changes-26.11.2-26.11.3.md](16-api-changes-26.11.2-26.11.3.md) §11 for the breaking change.

### 18.3.4 Kotlin model and request

```kotlin
@Serializable
data class UserStats(
    val name: String,
    val totalMemoCount: Int = 0,
    val memoTypeStats: MemoTypeStats = MemoTypeStats(),
    val tagCounts: Map<String, Int> = emptyMap(),
    val pinnedMemos: List<String> = emptyList(),
    val memoCreatedTimestamps: List<String> = emptyList(),
    val memoUpdatedTimestamps: List<String> = emptyList(),
    // int64 → JSON string. Use @SerialName to map "attachmentStorageBytes"
    // and @Serializable(with = LongAsStringSerializer::class) if you keep it.
    val attachmentStorageBytes: String? = null,
)

@Serializable
data class MemoTypeStats(
    val linkCount: Int = 0,
    val codeCount: Int = 0,
    val todoCount: Int = 0,
    val undoCount: Int = 0,
)

class TagsApi(private val client: MemosHttpClient) {

    /** Returns the caller's own stats. */
    suspend fun getMyStats(
        filter: String? = null,
    ): UserStats = getUserStats(parent = "users/-", filter = filter)

    /** Returns stats for a specific user. `name` is "users/<username>". */
    suspend fun getUserStats(
        parent: String,
        filter: String? = null,
    ): UserStats {
        val params = buildList {
            if (filter != null) add("filter" to filter)
        }
        // REST path is /api/users/{user}:getStats — {user} is everything after "users/"
        val user = parent.removePrefix("users/")
        return client.get("/api/users/$user:getStats", params)
    }

    /** Stats for one user (ListUserStats form). */
    suspend fun listUserStats(
        parent: String,            // "users/-" for all, "users/<user>" for one
        filter: String? = null,
        state: String? = null,
    ): List<UserStats> {
        val params = buildList {
            if (filter != null) add("filter" to filter)
            if (state != null) add("state" to state)
        }
        val path = when (parent) {
            "users/-" -> "/api/users/-/stats"
            else      -> "/api/users/${parent.removePrefix("users/")}/stats"
        }
        val resp: ListUserStatsResponse = client.get(path, params)
        return resp.userStats
    }
}

@Serializable
data class ListUserStatsResponse(
    val userStats: List<UserStats> = emptyList(),
)
```

`MemosHttpClient` is the small wrapper around OkHttp + PAT interceptor described in [12-android-quickstart.md §3](12-android-quickstart.md).

### 18.3.5 Getting *all* tags used on the instance (for discovery)

There is no `ListTags` RPC. To show "all tags in this space" or "tags other users use":

```kotlin
suspend fun listAllTagCounts(scope: String = "users/-"): Map<String, Int> {
    val all = tagsApi.listUserStats(parent = scope)  // users/- = every user
    // Merge per-user counts into a global map without inheriting Object.prototype keys.
    val merged = HashMap<String, Int>()
    for (stats in all) {
        for ((tag, count) in stats.tagCounts) {
            merged.merge(tag, count) { a, b -> a + b }
        }
    }
    return merged
}
```

Filter the call to a single space by passing `filter = """space == "spaces/team" && parent == null"""` to limit the count to top-level memos in that space.

---

## 18.4 Display rules: `UserSetting` with key `TAGS`

The user can give a tag a background color and/or mark its memos as blurred. These rules live in the user's `TAGS` setting, which is one of four `UserSetting` keys (`GENERAL`, `WEBHOOKS`, `TAGS`, `EDITOR`).

### 18.4.1 Endpoints

| RPC | REST | Auth |
|---|---|---|
| `ListUserSettings` | `GET /api/users/{user}/settings` | Only the user |
| `GetUserSetting` | `GET /api/users/{user}/settings/{setting}` | Only the user |
| `UpdateUserSetting` | `PATCH /api/users/{user}/settings/{setting}` | Only the user; only `GENERAL` and `TAGS` can be updated |

`{setting}` is the setting key as text — for tags it is `TAGS`. The full URL is therefore `/api/users/steven/settings/TAGS`.

### 18.4.2 `UserSetting` message

```protobuf
message UserSetting {
  string name = 1;                                    // users/{user}/settings/{setting}
  oneof value {
    GeneralSetting general_setting = 2;
    WebhooksSetting webhooks_setting = 3;
    TagsSetting tags_setting = 4;
    EditorSetting editor_setting = 5;
  }
}

message TagsSetting {
  map<string, TagMetadata> tags = 1;                  // pattern → metadata
}

message TagMetadata {
  google.type.Color background_color = 1;             // optional
  bool blur_content = 2;                                // optional
}
```

### 18.4.3 Pattern semantics

Each key in `TagsSetting.tags` is an **anchored regular expression** `^(?:pattern)$`. The implementation, copied from the web client (`web/src/lib/tag.ts`):

1. If the tag matches a key exactly, use that entry (O(1) fast path).
2. Otherwise iterate every key and test the tag against `^(?:key)$`. First match wins.
3. Invalid regex keys are silently skipped (the cache stores `null`).

So:

| Rule key | Matches `#work` | Matches `#work/email` | Matches `#workflow` |
|---|---|---|---|
| `work` | yes (exact) | no | no |
| `work.*` | no | yes | yes |
| `work/.*` | no | yes | no |
| `work.*|personal` | no | yes | yes |

The web client builds the filter for a tag rule's count with this strategy (`web/src/lib/tag.ts`, `getTagRuleUsage`):

- If the rule has no regex syntax (e.g. `work`), use the exact `tagCounts[rule]` locally — no server call needed.
- If the rule is `prefix.*` and `prefix` has no regex syntax, build `tags.exists(t, t.startsWith("prefix"))` — uses an index-friendly predicate.
- Otherwise iterate every key in `tagCounts`, test each against the rule's regex, and build `tag in ["t1","t2",...]` chained with `||`. The chain is grouped 500 tags at a time to stay under SQLite's expression depth limit. If the resulting filter would exceed `MAX_FILTER_LENGTH` (8192 Unicode code points, matching `filter/engine.go`), no filter is returned — the client must fall back to a `ListMemos`-and-count-locally strategy.

A mobile client should do the same: prefer exact counts, fall back to `startsWith` for `prefix.*` rules, and only build the `tag in [...]` chain for genuine regex rules. For very large tag sets, ship the rule's count by listing memos and deduplicating client-side.

### 18.4.4 Kotlin model

```kotlin
@Serializable
data class UserSetting(
    val name: String,
    @SerialName("generalSetting")  val generalSetting: GeneralSetting? = null,
    @SerialName("webhooksSetting") val webhooksSetting: WebhooksSetting? = null,
    @SerialName("tagsSetting")     val tagsSetting: TagsSetting? = null,
    @SerialName("editorSetting")   val editorSetting: EditorSetting? = null,
)

@Serializable
data class TagsSetting(
    // Map keys are anchored regex patterns; map values are display rules.
    val tags: Map<String, TagMetadata> = emptyMap(),
)

@Serializable
data class TagMetadata(
    @SerialName("backgroundColor") val backgroundColor: ProtoColor? = null,
    @SerialName("blurContent")      val blurContent: Boolean = false,
)

/** Mirrors google.type.Color from proto. RGBA in [0.0, 1.0]. */
@Serializable
data class ProtoColor(
    val red: Float = 0f,
    val green: Float = 0f,
    val blue: Float = 0f,
    // alpha is documented as "the alpha value of the color in [0,1]". Optional
    // in the protobuf message; treat 0 (omitted) as fully transparent, but most
    // callers will store 1.0.
    val alpha: Float = 0f,
)
```

### 18.4.5 Request

```kotlin
class UserSettingsApi(private val client: MemosHttpClient) {

    suspend fun listSettings(user: String = "users/me"): List<UserSetting> {
        val resp: ListUserSettingsResponse =
            client.get("/api/users/${user.removePrefix("users/")}/settings")
        return resp.userSettings
    }

    suspend fun getTagsSetting(user: String = "users/me"): TagsSetting {
        val s: UserSetting =
            client.get("/api/users/${user.removePrefix("users/")}/settings/TAGS")
        return s.tagsSetting ?: TagsSetting()
    }

    /** PATCH /api/users/{user}/settings/TAGS  body = user_setting; update_mask = "tags" */
    suspend fun updateTagsSetting(
        user: String = "users/me",
        tags: TagsSetting,
    ): TagsSetting {
        val body = buildJsonObject {
            put("userSetting", buildJsonObject {
                put("name", "${user}/settings/TAGS")
                put("tagsSetting", buildJsonObject {
                    putJsonObject("tags") {
                        for ((pattern, meta) in tags.tags) {
                            putJsonObject(pattern) {
                                meta.backgroundColor?.let {
                                    putJsonObject("backgroundColor") {
                                        put("red", it.red)
                                        put("green", it.green)
                                        put("blue", it.blue)
                                        put("alpha", it.alpha)
                                    }
                                }
                                put("blurContent", meta.blurContent)
                            }
                        }
                    }
                })
            })
            put("updateMask", "tags")          // relative to the setting value
        }
        val s: UserSetting = client.patch(
            "/api/users/${user.removePrefix("users/")}/settings/TAGS",
            body,
        )
        return s.tagsSetting ?: TagsSetting()
    }
}

@Serializable
data class ListUserSettingsResponse(
    val userSettings: List<UserSetting> = emptyList(),
)
```

`update_mask` for the `TAGS` setting is the field path `tags` (relative to the `TagsSetting` message), not `tags_setting.tags`. The server's gateway unwraps the oneof value and applies the mask there.

---

## 18.5 Filtering memos by tag

Once you have the tag list, you want a "tap tag → see memos" flow. Build a CEL filter and send it to `ListMemos`.

### 18.5.1 CEL grammar for tags

Available in `filter` on `ListMemos`, `ListUserStats`, `GetUserStats` (see [10-filter-cel-syntax.md](10-filter-cel-syntax.md) for the full grammar):

| Form | Meaning | SQL shape (per dialect) |
|---|---|---|
| `"work" in tags` | memo carries the `work` tag | `EXISTS (SELECT 1 FROM json_each(memo.payload, '$.tags') WHERE value = 'work')` |
| `tag == "work"` | alias for the above | same |
| `tag in ["work", "personal"]` | memo carries any listed tag | one `EXISTS` per value, OR-chained |
| `tags.exists(t, t == "urgent")` | explicit macro form | same as `"urgent" in tags` |
| `tags.exists(t, t.startsWith("project/"))` | prefix match | `EXISTS (… WHERE value LIKE 'project/%' ESCAPE '\')` |
| `tags.exists(t, t.matches("^(?:work\|personal)$"))` | regex match | `EXISTS (… WHERE value REGEXP '^(?:work\|personal)$')` — dialect-specific; on SQLite this is the `REGEXP` extension Memos registers |

Notes:

- `tag` is a virtual alias for `tags`. Both compile to the same SQL. `tag == "work"` is sugar for `"work" in tags`.
- `tags` is a `list<string>` in CEL. Use `in` (the membership operator) — do **not** write `tags == ["work"]`; that compares the whole list and will never match because tags is unordered.
- `tags.exists(t, …)` is the CEL macro form. Use it for any predicate beyond equality (`startsWith`, `matches`, `contains`).
- As of 26.11.2, an empty scalar `in []` (e.g. `"work" in []`) compiles to `1 = 0` (false) instead of erroring. So an empty tag list in a tag-in-list filter returns no memos, which is what you want.

### 18.5.2 Building the filter in Kotlin

```kotlin
object TagFilters {

    /** Single tag. Uses the cheapest form the server supports. */
    fun forTag(tag: String): String = "\"${escape(tag)}\" in tags"

    /** Several tags — OR semantics. Groups 500 at a time so SQLite stays under
     *  its expression depth limit (matches web's tag.ts getTagRuleUsage). */
    fun forAnyOf(tags: List<String>): String {
        if (tags.isEmpty()) return "1 = 0"               // matches the new 26.11.2 rule
        val chunks = tags.chunked(500)
        return chunks.joinToString(" || ") { chunk ->
            val list = chunk.joinToString(",", "[", "]") { "\"${escape(it)}\"" }
            "tag in $list"
        }
    }

    /** Prefix rule — index-friendly. Use for `prefix.*` rules. */
    fun forPrefix(prefix: String): String =
        "tags.exists(t, t.startsWith(\"${escape(prefix)}\"))"

    /** Regex rule — anchored by the server. */
    fun forRegex(pattern: String): String =
        "tags.exists(t, t.matches(\"${escape(pattern)}\"))"

    /** Resolve a tag rule (the key from TagsSetting) to a filter. Mirrors
     *  web/src/lib/tag.ts getTagRuleUsage. */
    fun forRule(
        rule: String,
        tagCounts: Map<String, Int>,
        maxFilterLength: Int = 8192,
    ): String? {
        if (!hasRegexSyntax(rule)) {
            // Exact tag — no filter needed; use tagCounts[rule] locally.
            return null
        }
        // `prefix.*` form, prefix has no regex syntax — use startsWith.
        if (rule.endsWith(".*")) {
            val prefix = rule.dropLast(2)
            if (!hasRegexSyntax(prefix)) return forPrefix(prefix)
        }
        // Genuine regex — build a tag-in-list of the tags that currently match.
        val pattern = try { Regex("^(?:$rule)$") } catch (_: Throwable) { return null }
        val matched = tagCounts.keys.filter { it == rule || pattern.matches(it) }.sorted()
        if (matched.isEmpty()) return "1 = 0"
        if (matched.size == 1) return forTag(matched.first())
        val filter = forAnyOf(matched)
        return if (filter.length <= maxFilterLength) filter else null
    }

    private fun hasRegexSyntax(s: String): Boolean =
        s.any { it in ".*+?^\${}()|[]\\" }

    private fun escape(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
}
```

The `forRule` returns `null` when no filter is needed (the count is in `tagCounts` locally), a `1 = 0` string when the rule matches nothing, and a full filter otherwise. If the filter would exceed the server's `MAX_FILTER_LENGTH` (8192 code points), it returns `null` and you must fall back to listing and counting client-side.

### 18.5.3 Sending the filter

```kotlin
class MemoListApi(private val client: MemosHttpClient) {

    suspend fun listMemos(
        filter: String? = null,
        pageSize: Int = 50,
        pageToken: String? = null,
    ): ListMemosPage {
        val params = buildList {
            if (filter != null) add("filter" to filter)
            add("pageSize" to pageSize.toString())
            if (pageToken != null) add("pageToken" to pageToken)
        }
        return client.get("/api/memos", params)
    }
}

@Serializable
data class ListMemosPage(
    val memos: List<Memo> = emptyList(),
    val nextPageToken: String? = null,
)
```

Usage for "show me memos with the `work` tag, top-level only":

```kotlin
val filter = "${TagFilters.forTag("work")} && parent == null"
val page = memoListApi.listMemos(filter = filter, pageSize = 50)
```

Always include `parent == null` when you mean "do not include comments" — as of 26.11.2, `ListMemos` returns comments too. See [16-api-changes-26.11.2-26.11.3.md §11](16-api-changes-26.11.2-26.11.3.md) for the breaking change.

---

## 18.6 End-to-end Android implementation

### 18.6.1 Repository

```kotlin
class TagsRepository(
    private val settingsApi: UserSettingsApi,
    private val statsApi: TagsApi,                     // §18.3
    private val memoListApi: MemoListApi,              // §18.5
) {

    /** In-memory cache; back by DataStore + 30 s TTL for production. */
    private var statsCache: UserStats? = null
    private var settingsCache: TagsSetting? = null
    private var statsAt: Long = 0
    private var settingsAt: Long = 0

    suspend fun tagCounts(filter: String? = null, ttlMs: Long = 30_000): Map<String, Int> {
        val now = System.currentTimeMillis()
        val cached = statsCache
        if (cached != null && filter == null && now - statsAt < ttlMs) {
            return cached.tagCounts
        }
        val stats = statsApi.getMyStats(filter = filter)
        if (filter == null) {
            statsCache = stats
            statsAt = now
        }
        return stats.tagCounts
    }

    suspend fun tagsSetting(ttlMs: Long = 60_000): TagsSetting {
        val now = System.currentTimeMillis()
        val cached = settingsCache
        if (cached != null && now - settingsAt < ttlMs) return cached
        val s = settingsApi.getTagsSetting()
        settingsCache = s
        settingsAt = now
        return s
    }

    /** Resolve display metadata for a tag — exact key first, then anchored regex. */
    suspend fun metadataFor(tag: String): TagMetadata? {
        val setting = tagsSetting()
        // Fast path: exact key match.
        setting.tags[tag]?.let { return it }
        // Regex path: first anchored match wins.
        for ((pattern, meta) in setting.tags) {
            val re = try { Regex("^(?:$pattern)$") } catch (_: Throwable) { null }
            if (re?.matches(tag) == true) return meta
        }
        return null
    }

    /** Memos carrying any of `tags`. `includeComments` defaults to false. */
    suspend fun memosForTags(
        tags: List<String>,
        includeComments: Boolean = false,
        pageSize: Int = 50,
        pageToken: String? = null,
    ): ListMemosPage {
        val parts = mutableListOf(TagFilters.forAnyOf(tags))
        if (!includeComments) parts += "parent == null"
        return memoListApi.listMemos(
            filter = parts.joinToString(" && "),
            pageSize = pageSize,
            pageToken = pageToken,
        )
    }
}
```

### 18.6.2 Compose chips

```kotlin
@Composable
fun TagChip(
    tag: String,
    count: Int? = null,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metadata by produceState<TagMetadata?>(initialValue = null, tag) {
        value = runCatching { tagsRepository.metadataFor(tag) }.getOrNull()
    }
    val bg = metadata?.backgroundColor?.toComposeColor()
        ?: MaterialTheme.colorScheme.secondaryContainer
    val blur = metadata?.blurContent == true

    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable { onClick(tag) },
        color = bg,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("# $tag", style = MaterialTheme.typography.labelMedium)
            if (count != null) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (blur) {
        // Apply a blur to the memo body when rendering it, not to the chip itself.
        // The web client wraps the memo card in a CSS blur; the Compose equivalent
        // is Modifier.blur(radiusX = 8.dp, radiusY = 8.dp) on the memo content.
    }
}

private fun ProtoColor.toComposeColor(): androidx.compose.ui.graphics.Color =
    androidx.compose.ui.graphics.Color(
        red = red, green = green, blue = blue, alpha = if (alpha == 0f) 1f else alpha,
    )
```

### 18.6.3 Tag cloud (a screen that lists every tag)

```kotlin
@Composable
fun TagCloudScreen(
    onTagClick: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        error = null
        try {
            counts = tagsRepository.tagCounts(filter = "parent == null")
        } catch (t: Throwable) {
            error = t.message ?: "Failed to load tags"
        } finally {
            loading = false
        }
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (error != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(error!!)
        }
        return
    }

    val sorted = counts.entries.sortedByDescending { it.value }
    LazyVerticalGrid(
        columns = Adaptive(120.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sorted, key = { it.key }) { (tag, count) ->
            TagChip(tag = tag, count = count, onClick = onTagClick)
        }
    }
}
```

### 18.6.4 Tag detail (filtered memo list)

```kotlin
@Composable
fun TagDetailScreen(tag: String, onBack: () -> Unit) {
    var page by remember { mutableStateOf<ListMemosPage?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tag) {
        loading = true
        error = null
        try {
            page = tagsRepository.memosForTags(listOf(tag), includeComments = false)
        } catch (t: Throwable) {
            error = t.message ?: "Failed to load memos"
        } finally {
            loading = false
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("# $tag") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        })
    }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                error != null -> Text(error!!, Modifier.align(Alignment.Center))
                else -> MemoList(
                    memos = page!!.memos,
                    onLoadMore = { token ->
                        scope.launch {
                            val next = tagsRepository.memoListApi.listMemos(
                                filter = "${TagFilters.forTag(tag)} && parent == null",
                                pageToken = token,
                            )
                            page = page!!.copy(
                                memos = page!!.memos + next.memos,
                                nextPageToken = next.nextPageToken,
                            )
                        }
                    },
                )
            }
        }
    }
}
```

### 18.6.5 Editing tag rules

A "tag settings" screen that lets the user pick a color and a blur flag for a tag is a form over `TagsSetting`. Build the form, then call `UserSettingsApi.updateTagsSetting`. The server accepts the entire `tags` map; send the full map (read-modify-write).

```kotlin
@Composable
fun TagRuleEditor(tag: String) {
    var setting by remember { mutableStateOf<TagsSetting?>(null) }
    LaunchedEffect(Unit) { setting = tagsRepository.tagsSetting() }

    val current = setting?.tags?.get(tag) ?: TagMetadata()
    var color by remember(current) { mutableStateOf(current.backgroundColor) }
    var blur by remember(current) { mutableStateOf(current.blurContent) }

    ColorPicker(value = color, onValueChange = { color = it })
    Switch(checked = blur, onCheckedChange = { blur = it })

    Button(onClick = {
        scope.launch {
            val s = tagsRepository.tagsSetting()
            val updated = s.copy(
                tags = s.tags + (tag to TagMetadata(
                    backgroundColor = color,
                    blurContent = blur,
                ))
            )
            userSettingsApi.updateTagsSetting(user = "users/me", tags = updated)
            tagsRepository.invalidateSettingsCache()
        }
    }) { Text("Save") }
}
```

To delete a rule, send the full map minus the key. There is no per-key delete RPC.

---

## 18.7 Edge cases and pitfalls

### 18.7.1 Tags are case-preserving but compared case-sensitively

`#Work` and `#work` are stored as **two distinct tags**. The server's `extractTags` deduplicates within a memo by exact string, preserving the case of the first occurrence. So:

- `Memo.tags` for `#Work #work` is `["Work"]` (one entry, first-occurrence case).
- `tagCounts` after a memo with `#Work` and another memo with `#work` is `{"Work": 1, "work": 1}` (two entries).
- The filter `"work" in tags` matches the second memo only.

If you want case-insensitive grouping, do it client-side: lowercase the keys when merging `tagCounts`, but keep the original case for display.

### 18.7.2 Comments are counted as of 26.11.2

`UserStats.tagCounts` now includes tags from comments. Before 26.11.2, comments were excluded by default (the server set `ExcludeComments = true`); after, that flag is gone and comments are memos with a `parent`. Pass `filter = "parent == null"` to `GetUserStats` to count top-level memos only — see [16-api-changes-26.11.2-26.11.3.md §11](16-api-changes-26.11.2-26.11.3.md).

### 18.7.3 Tags are extracted from `content`, not from a separate field

Do not try to `UpdateMemo` with `tags` in `update_mask`. The field is `OUTPUT_ONLY`. To add a tag to a memo, edit the content with a `#tag` token and `UpdateMemo` with `update_mask = "content"`. The server's payload runner rebuilds `tags` from the new content asynchronously; the response includes the new `tags`.

### 18.7.4 Empty `tag in []` matches nothing

As of 26.11.2 (patch #19), an empty scalar `in []` list compiles to `1 = 0` (false) instead of erroring. So `tag in []` returns no memos; `!(tag in [])` returns all. Use this to avoid special-casing empty tag lists in your filter builder.

### 18.7.5 Filter length limit

The server enforces `MAX_FILTER_EXPRESSION_SIZE = 8192` Unicode code points (`filter/engine.go`). If your `tag in [...]` chain exceeds this, the call fails with `INVALID_ARGUMENT`. The web client caps at the same length and falls back to a `ListMemos`-and-count-locally strategy. A mobile client should do the same; chunked fetches with `pageSize = 1000` (the server's max) and a `tags.exists(t, t.startsWith(...))` predicate for `prefix.*` rules covers most cases.

### 18.7.6 `TagsSetting` keys are anchored regex, not globs

A user typing `work.*` in the tag rule UI is typing a regex. `.*` matches `/`, so `work.*` matches `work/email` and `workflow`. To match the `work/` prefix only, the rule should be `work/.*`. The web client refuses to compile nested quantifiers (`(a+)+`) to avoid ReDoS — see `isValidTagPattern` in `web/src/lib/tag.ts`. If you let users author patterns in your client, do the same check before sending.

### 18.7.7 No streaming tag updates

There is no `tag.changed` SSE event. The SSE channel emits `memo.changed` and `space.changed` only (see [11-sse-events.md](11-sse-events.md)). When `memo.changed` fires, refetch `GetUserStats` to refresh `tagCounts`. Do not try to maintain a tag count by diffing `Memo.tags` from every memo you have seen — tags appear and disappear with memos, and the count is authoritative on the server.

### 18.7.8 Spaces affect what you count

`GetUserStats` and `ListUserStats` count only the memos the caller can read. In a multi-space deployment, a user's stats reflect their visible memos across all spaces they are a member of. To restrict the count to one space, pass `filter = "space == \"spaces/team\""` (and `parent == null` if you also want to exclude comments).

### 18.7.9 `Memo.tags` is unordered but stable

The order is first-occurrence in `content`. Do not sort `Memo.tags` for display if you want to preserve the user's writing order; do sort if you want a deterministic chip order. The two are not the same.

### 18.7.10 `name` and `parent` are now filterable

As of 26.11.2 (patch #22), the memo filter gained `name` (a resource name; `==` and `in [...]`) and `parent` (a resource name or null; `==` only). You can fetch a known set of memos in one call with `name in ["memos/a", "memos/b"]`, which is useful when a tag rule references memos by name. See [16-api-changes-26.11.2-26.11.3.md §11](16-api-changes-26.11.2-26.11.3.md).

---

## 18.8 Quick reference

### 18.8.1 Endpoints used to get tags

| Purpose | Method | Path | Auth |
|---|---|---|---|
| Per-memo tags | `GET` | `/api/memos/{memo}` or via `ListMemos` | PAT, read access |
| Aggregate counts for self | `GET` | `/api/users/{user}:getStats?filter=…` | PAT |
| Aggregate counts for many users | `GET` | `/api/users/-/stats?filter=…&state=…` | PAT |
| Tags display rules | `GET` | `/api/users/{user}/settings/TAGS` | PAT, only the user |
| Update tags display rules | `PATCH` | `/api/users/{user}/settings/TAGS` | PAT, only the user |
| Filter memos by tag | `GET` | `/api/memos?filter="work" in tags && parent == null` | PAT, read access |

### 18.8.2 CEL filter cheatsheet

| Goal | Filter |
|---|---|
| Memos with `work` | `"work" in tags` |
| Memos with any of `work`, `personal` | `tag in ["work", "personal"]` |
| Memos with a tag starting `project/` | `tags.exists(t, t.startsWith("project/"))` |
| Memos with a tag matching a regex | `tags.exists(t, t.matches("^(?:work\|personal)$"))` |
| Memos with `work` and no comments | `"work" in tags && parent == null` |
| Memos with `work` in a space | `"work" in tags && space == "spaces/team"` |
| Count of `work` tag for me | `GETUserStats` with no filter, then read `tagCounts["work"]` |

### 18.8.3 Field summary

| Field | Where | Type | Notes |
|---|---|---|---|
| `Memo.tags` | `Memo` | `repeated string` | Output only; case-preserving; first-occurrence order; deduped per memo. |
| `UserStats.tagCounts` | `UserStats` | `map<string, int32>` | Counts comments too as of 26.11.2; use `filter = "parent == null"` to exclude. |
| `UserSetting.tagsSetting` | `UserSetting` (key `TAGS`) | `TagsSetting` | Map of anchored-regex pattern → `TagMetadata`. |
| `TagMetadata.backgroundColor` | `TagMetadata` | `google.type.Color` | RGBA in [0, 1]. Optional. |
| `TagMetadata.blurContent` | `TagMetadata` | `bool` | Optional; if true, the official client blurs the memo body. |

### 18.8.4 Error codes

| Code | HTTP | Cause |
|---|---|---|
| `INVALID_ARGUMENT` | 400 | Filter too long (>8192 chars); filter malformed; `UpdateUserSetting` with nil body (post-26.11.2 #15); `update_mask` does not include `tags`. |
| `PERMISSION_DENIED` | 403 | Reading another user's `TAGS` setting; calling `UpdateUserSetting` as another user. |
| `UNAUTHENTICATED` | 401 | PAT missing or invalid. |
| `FAILED_PRECONDITION` | 412 | Reading `ARCHIVED` stats for another user. |

See [13-error-codes.md](13-error-codes.md) for the full envelope.

---

## 18.9 References

- [04-user-service.md §4.3](04-user-service.md) — `UserSetting` and the `TAGS` key.
- [04-user-service.md §4.4](04-user-service.md) — `GetUserStats` / `ListUserStats` and `tagCounts`.
- [05-memo-service.md](05-memo-service.md) — `Memo.tags` field, `ListMemos` filter.
- [10-filter-cel-syntax.md](10-filter-cel-syntax.md) — full CEL grammar including `tags`, `tag`, `parent`, `name`.
- [11-sse-events.md](11-sse-events.md) — `memo.changed` is the invalidation signal for `tagCounts`.
- [12-android-quickstart.md](12-android-quickstart.md) — OkHttp + PAT interceptor wiring.
- [14-data-models.md](14-data-models.md) — `Memo`, `UserStats`, `UserSetting`, `TagsSetting`, `TagMetadata` message reference.
- [16-api-changes-26.11.2-26.11.3.md §11](16-api-changes-26.11.2-26.11.3.md) — comments are memos with `parent` (breaking change), comments now counted in stats.
