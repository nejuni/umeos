# 16 — API Changes: 26.11.1 → 26.11.3

This doc summarizes every API-relevant change found in the two patch series (26.11.1→26.11.2, 26 commits; 26.11.2→26.11.3, 42 commits), read line by line. AI-service and Space-service changes are skipped per request. Web-only, i18n, CI/build, and design-doc changes are also omitted.

## Summary of API-affecting changes

| # | Change | Patch commit | Impact on Android client |
|---|---|---|---|
| 1 | External attachments redirect to their URL | 26.11.2 #05 | `/file/attachments/{uid}` returns 302 for EXTERNAL storage |
| 2 | New `ReorderMemoViews` RPC | 26.11.2 #14 | `POST /api/{parent=users/*}/views:reorder` |
| 3 | Reject nil-body requests | 26.11.2 #15 / 26.11.3 #15 | `UpdateAttachment`, `UpdateUserSetting`, `CreateUserWebhook` now return `INVALID_ARGUMENT` on nil body |
| 4 | Local index.html serving fix | 26.11.2 #18 / 26.11.3 #18 | `/file/attachments/{uid}` serves local HTML as `application/octet-stream` with `Content-Disposition: attachment` |
| 5 | Concurrent same-name upload protection | 26.11.3 #04 | Local storage path reservation is now atomic (`O_EXCL`) |
| 6 | Import validates replaced memo image refs | 26.11.3 #07 | `ImportMemos` with REPLACE validates content references; preexisting attachments survive bind failure |
| 7 | Markdown snippet: nested tight list fix | 26.11.3 #10 | `Memo.snippet` now separates nested tight list items with spaces |
| 8 | `ErrInvalidRefreshToken` sentinel | 26.11.3 #11 | Stale session cookies treated as anonymous (401) instead of 500 on file routes |
| 9 | Markdown snippet: mentions preserved | 26.11.3 #12 | `Memo.snippet` and `Property.title` now include `@mentions`, `#tags`, autolinks, inline math, emails |
| 10 | Config: linked identity / auth invariant | 26.11.3 #13 | Declarative config can't destroy an IDP a linked identity still references |
| 11 | **BREAKING**: comments are memos with a `parent` | 26.11.2 #22 | `ListMemoComments`/`CreateMemoComment`/`MemoRelation.COMMENT` removed; use `CreateMemo` with `memo.parent` and `ListMemos` with `filter = parent == …` |
| 12 | Filter: empty scalar `IN []` renders as `1 = 0` | 26.11.2 #19 | `tag in []` returns no memos instead of erroring |
| 13 | Memo export: outgoing relations queried by source memo ID | 26.11.2 #20 | Cross-chunk export relations no longer lost |
| 14 | `Memo.comment_count` field number kept at 18 | 26.11.2 #25 | Additive change; existing fields stay at 13–17 |

---

## 1. External attachments redirect to their reference URL

**Source**: `server/fileserver/fileserver.go` (patch 26.11.2 #05)

### What changed

`GET /file/attachments/{uid}` (and `/file/attachments/{uid}/{filename}`) now returns an HTTP `302 Found` redirect when the attachment has `StorageType_EXTERNAL`.

### Before

External attachments (rows with no blob, only a `Reference` URL) would fall through to the database-blob path and return an empty 200 body.

### After

```http
GET /file/attachments/{uid} HTTP/1.1
Authorization: Bearer <PAT>

HTTP/1.1 302 Found
Location: https://cdn.example.com/linked.png
```

### Rules

- Only `http` and `https` URLs are redirected.
- A reference that is not a valid URL, has no hostname, or uses a different scheme (`javascript:`, `ftp:`, etc.) returns `500 Internal Server Error` with a JSON error body — **no open redirect**.
- `?thumbnail=true` requests also redirect (external attachments have no local thumbnail).
- Access follows the linked memo's visibility (the auth/access check happens before the redirect).

### Android impact

When loading an attachment image, check `Attachment.externalLink` (non-empty string). If set, you can either:
1. Follow the redirect automatically (OkHttp follows redirects by default), or
2. Load the `externalLink` URL directly (no auth header needed — it's a public CDN URL).

```kotlin
val url = if (attachment.externalLink.isNotEmpty()) {
    attachment.externalLink  // Load directly, no auth needed
} else {
    "${baseUrl}/file/attachments/${uid}"  // Needs auth header
}
```

---

## 2. New `ReorderMemoViews` RPC

**Source**: `proto/api/user_service.proto`, `server/api/user_service_memo_views.go`, `store/user_setting.go` (patch 26.11.2 #14)

### New endpoint

```
POST /api/{parent=users/*}/views:reorder
```

### Request

```json
{
  "parent": "users/steven",
  "names": [
    "users/steven/views/inbox",
    "users/steven/views/work",
    "users/steven/views/personal"
  ]
}
```

- `parent` — the user whose views are reordered (must be the caller).
- `names` — **all** of the user's memo view resource names, in the new order. The list must include every view exactly once.

### Response `200 OK`

```json
{
  "memoViews": [
    { "name": "users/steven/views/inbox", "title": "Inbox", "filter": "pinned == false", ... },
    { "name": "users/steven/views/work", "title": "Work", "filter": "\"work\" in tags", ... },
    { "name": "users/steven/views/personal", "title": "Personal", "filter": "...", ... }
  ]
}
```

### Errors

| Code | HTTP | Reason |
|---|---|---|
| `INVALID_ARGUMENT` | 400 | `parent` is malformed; a `name` is outside the parent; a `name` contains `/` after the prefix |
| `FAILED_PRECONDITION` | 400 | The `names` list omits a view, repeats one, names an unknown view, or is empty when the user has views |
| `PERMISSION_DENIED` | 403 | Caller is not the user named in `parent` |
| `NOT_FOUND` | 404 | The user doesn't exist |

### Store behavior

`ReorderUserMemoViews` in `store/user_setting.go`:
1. Loads existing views.
2. If `len(memoViewIDs) != len(existing)` → returns `false` (no write).
3. Walks the requested IDs; each must match an existing view. A repeated ID finds nothing the second time (map `delete`) → `false`.
4. On success, persists the reordered list via `upsertUserMemoViews`.

### Android implementation

```kotlin
suspend fun reorderMemoViews(parent: String, names: List<String>): List<MemoView> {
    val body = buildJsonObject {
        put("parent", parent)
        putJsonArray("names") { names.forEach { add(it) } }
    }.toString()
    val req = Request.Builder()
        .url("$baseUrl/api/${parent}/views:reorder")
        .header("Authorization", "Bearer $pat")
        .post(body.toRequestBody("application/json".toMediaType()))
        .build()
    client.newCall(req).execute().use { resp ->
        val json = resp.body!!.string()
        return parseJson<ReorderResponse>(json).memoViews
    }
}
```

Use optimistic update: swap two items locally, call the API, and revert on failure.

---

## 3. Reject nil-body requests

**Source**: `server/api/attachment_service.go`, `server/api/user_service_settings.go`, `server/api/user_service_webhooks.go` (patch 26.11.2 #15 / 26.11.3 #15)

### What changed

Three RPCs now explicitly reject requests with a nil resource body before any further processing:

| RPC | Check |
|---|---|
| `UpdateAttachment` | `if request.Attachment == nil` → `INVALID_ARGUMENT` |
| `UpdateUserSetting` | `if request.UserSetting == nil` → `INVALID_ARGUMENT` |
| `CreateUserWebhook` | `if request.Webhook == nil` → `INVALID_ARGUMENT` |

### Before

A nil body would cause a nil-pointer dereference (panic → `INTERNAL`).

### After

```json
{ "code": 3, "message": "attachment is required" }
```

### Android impact

Always include the resource body in PATCH/POST requests. Your Kotlin serialization should already do this, but if you ever send a mask-only update (e.g., to toggle a field without sending the full resource), you'll now get a clear `400` instead of a `500`.

---

## 4. Local index.html serving fix

**Source**: `server/fileserver/fileserver.go` (patch 26.11.2 #18 / 26.11.3 #18)

### What changed

`serveLocalFile` now uses `http.ServeContent(w, r, attachment.Filename, info.ModTime(), file)` instead of `http.ServeFile(w, r, path)`.

### Why

`http.ServeFile` redirects directory requests to `index.html` (e.g., `/file/attachments/uid/` → `index.html`), which would cause a 301 redirect loop or a 404 for attachment files named `index.html`. `http.ServeContent` serves the file directly without path-based redirect logic.

### Behavior

- Local files named `index.html` are now served correctly as `application/octet-stream` with `Content-Disposition: attachment; filename="index.html"`.
- Range requests work (`Range: bytes=0-14` → `206 Partial Content`).
- Audio/video files are still streamed with range support.
- Directories at the attachment path return `404 Not Found`.

### Android impact

No client-side change needed. If you were ever getting unexpected redirects for files named `index.html`, they'll now be served directly.

---

## 5. Concurrent same-name local upload protection

**Source**: `server/api/attachment_service_storage.go` (patch 26.11.3 #04)

### What changed

`reserveLocalAttachmentPath` replaces `ensureUniqueLocalAttachmentPath`:

- **Before**: `os.Stat(path)` to check if the path exists, then append `_<uid>` if taken. Two concurrent uploads of the same filename could both see "not exists" and pick the same path.
- **After**: `os.OpenFile(path, O_WRONLY|O_CREATE|O_EXCL, 0644)` atomically claims the path. If it already exists (or was just created by a concurrent upload), falls back to `_<uid>` suffix and tries again with `O_EXCL`.

### Android impact

No API-level change. This is a server-side fix for a race condition in local storage. Your uploads via `POST /api/attachments:upload` will work the same way, but two simultaneous uploads of `photo.png` will no longer overwrite each other.

---

## 6. Import validates replaced memo image refs

**Source**: `server/api/user_service_memo_import.go` (patch 26.11.3 #07)

### What changed

The `ImportMemos` RPC (with `conflict_policy: REPLACE`) now validates managed image references in replacement content:

1. `bindAttachments` now takes a `content` parameter (the new memo content) instead of reading `memo.Content` from the store. This ensures references are validated against the replacement content, not the existing content.
2. `importAttachments` now returns two lists: `toBind` (names for binding) and `created` (only the newly stored attachments). On bind failure, only `created` attachments are discarded — preexisting unlinked attachments survive.
3. If replacement content references a managed image (`/file/attachments/xxx`) that isn't in the imported archive or the existing attachments, the import fails with the memo UID in the error.

### Android impact

If you implement memo import on Android:
- When using `REPLACE` policy, ensure your archive's memo content references only attachments that exist in the archive or are already linked to the existing memo.
- A failed import no longer discards preexisting unlinked attachments — they're safe.
- The `ImportMemosResponse.report.failures` will include the memo UID and the missing attachment UID in the message.

---

## 7. Markdown snippet: nested tight list fix

**Source**: `markdown/markdown.go` (patch 26.11.3 #10)

### What changed

`GenerateSnippet` now includes `gast.KindTextBlock` in the block-element detection switch (both on enter and exit). Previously, nested tight list items (which produce `KindTextBlock` nodes instead of `KindParagraph`) were not separated by spaces.

### Before

```
Content: "- a\n  - b"
Snippet: "ab"  ← items fused
```

### After

```
Content: "- a\n  - b"
Snippet: "a b"  ← items separated
```

### Android impact

`Memo.snippet` (returned by `ListMemos` and `GetMemo`) will now have proper spacing for memos with nested tight lists, nested ordered lists, nested task lists, and quotes inside tight list items. Your UI can display snippets more readably without change.

---

## 8. `ErrInvalidRefreshToken` sentinel error

**Source**: `server/auth/authenticator.go`, `server/fileserver/fileserver.go` (patch 26.11.3 #11)

### What changed

A new sentinel error `ErrInvalidRefreshToken` is defined in `server/auth/authenticator.go`. All refresh-token rejection paths now wrap it:

| Rejection reason | Error |
|---|---|
| Malformed JWT | `ErrInvalidRefreshToken` |
| Invalid user ID in token | `ErrInvalidRefreshToken` |
| Token revoked (not in DB) | `ErrInvalidRefreshToken` |
| Token expired | `ErrInvalidRefreshToken` |
| User not found | `ErrInvalidRefreshToken` |
| User archived | `ErrInvalidRefreshToken` |

### File server behavior

`getCurrentUser` in the file server now checks for `ErrInvalidRefreshToken`:

```go
user, err := s.authenticator.AuthenticateToUser(ctx, authHeader, cookieHeader)
if errors.Is(err, auth.ErrInvalidRefreshToken) {
    return nil, nil  // Treat as anonymous, not as a server error
}
return user, err
```

### Before

A stale/revoked refresh-token cookie on a private instance would cause `/file/attachments/{uid}` and `/file/users/{username}/avatar` to return `500 Internal Server Error`.

### After

A stale cookie is treated as anonymous. On a private instance, the request gets `401 Unauthorized` (the normal anonymous response) instead of `500`.

### Android impact

For PAT-based auth (your case), this change doesn't directly affect you — PATs don't use refresh tokens. But if you ever implement browser-style sign-in with cookies, stale session cookies on file routes will now get clean `401` responses instead of `500` errors. Your error handling can treat both the same way.

---

## 9. Markdown snippet: mentions and heading titles

**Source**: `markdown/markdown.go`, `server/api/test/user_notification_test.go` (patch 26.11.3 #12)

### What changed

#### `extractTextFromNode` (used by `ExtractAll` → `Property.title`)

Now handles these node types in addition to plain text:

| Node type | Extraction |
|---|---|
| `gast.Text` | Segment value + space for soft/hard line breaks |
| `gast.AutoLink` | Label (the visible text of the autolink) |
| `mast.TagNode` | Source bytes, or `#` + tag if source is empty |
| `mast.MentionNode` | Source bytes, or `@` + username if source is empty |
| `mast.InlineMathNode` | Source bytes |
| `mast.GFMEmailNode` | Address bytes |

#### `GenerateSnippet` (used by `Memo.snippet`)

Now preserves `@mentions` in the snippet text:

| Content | Old snippet | New snippet |
|---|---|---|
| `@alice` | (empty or broken) | `@alice` |
| `Ask @Alice-2 and @bob about #release` | `Ask  and  about #release` | `Ask @Alice-2 and @bob about #release` |
| `Ping **@alice**\nfor review` | `Ping @alice\nfor review` (mention might be lost) | `Ping @alice for review` |

#### Heading title extraction

`Property.title` now includes mentions, tags, autolinks, inline math, and emails in H1 headings:

| Content | Old title | New title |
|---|---|---|
| `# 1:1 with @Alice-2` | `1:1 with ` (mention lost) | `1:1 with @Alice-2` |
| `# Release #v2 notes` | `Release #v2 notes` (tag already worked) | `Release #v2 notes` |
| `# Review **@alice** on #work/q4` | `Review  on #work/q4` | `Review @alice on #work/q4` |
| `# Docs https://usememos.com` | `Docs https://usememos.com` (autolink already worked) | `Docs https://usememos.com` |

#### Notification snippets

`UserNotification.memoMention.memoSnippet` now includes the mention text:

| Content | Old snippet | New snippet |
|---|---|---|
| `Hello @steven` | `Hello` | `Hello @steven` |

### Android impact

- `Memo.snippet` will now contain `@mentions` — render them as chips/links.
- `Memo.property.title` will now include `@mentions` and `#tags` — display the full title.
- Notification snippets (`UserNotification.MemoMentionPayload.memoSnippet`) now include the mention — show the full context.
- Your Markdown renderer should handle `@mention` syntax (Memos' extension) to display them properly.

---

## 10. Config: linked identity / auth invariant

**Source**: `core/configuration/plan.go` (patch 26.11.3 #13)

### What changed

#### Planning step order

The declarative configuration planner reordered its steps:

```
Old: planIdentityProviders → planInstanceSettings → planUsers → planLinkedIdentities → planUndeclared → checkAuthentication
New: planIdentityProviders → planInstanceSettings → planUsers → planUndeclared → planLinkedIdentities → checkAuthentication
```

`planLinkedIdentities` now runs **after** `planUndeclared`, so it can check whether a `removed` entry would destroy an IDP that a linked identity still references.

### Before

You could destroy an identity provider that a linked identity still depended on; the apply would succeed, leaving an orphaned linked identity.

### After

The plan rejects with an error:

```
users/admin/linkedIdentities/sso: names identity-providers/sso, which would not exist after apply
```

#### `generalAfter` uses post-apply state

`generalAfter` (used by the authentication invariant check) now reads from `op.setting.GetGeneralSetting()` (the planned operation's result) instead of `desiredStore.GetGeneralSetting()` (the raw desired value). This respects `ignoreChanges` lifecycle rules — if `disallowPasswordAuth` is in `ignoreChanges`, the check uses the existing stored value, not the desired value.

### Android impact

None directly. This affects server-side declarative configuration. But if your Memos instance uses config files, this prevents a class of misconfiguration that would break SSO sign-in.

---

## 11. BREAKING: comments are memos with a `parent`

**Source**: `proto/api/memo_service.proto`, `proto/api/user_service.proto`, `server/api/memo_service.go`, `server/api/memo_service_comments.go`, `server/api/memo_relation_service.go`, `server/api/memo_service_converter.go`, `server/api/user_service_stats.go`, `filter/schema.go` (patch 26.11.2 #22). Followed by a field-number fix in patch 26.11.2 #25 (see §14 below).

This is the largest breaking change since 26.10. A comment is no longer a separate resource type with its own RPCs; it is a memo that has `parent` set. The `COMMENT` row in `memo_relation` is still how the link is stored, but the API no longer exposes it as a relation.

### What changed

**Removed** (return `UNIMPLEMENTED` / HTTP 404 on the gateway):

- `MemoService.ListMemoComments` — `GET /api/memos/{memo}/comments`
- `MemoService.CreateMemoComment` — `POST /api/memos/{memo}/comments`
- `ListMemoCommentsRequest`, `ListMemoCommentsResponse`, `CreateMemoCommentRequest` messages
- `MemoRelation.Type.COMMENT` (the enum number `2` is `reserved`)
- The MCP tools `memo_list_memo_comments` and `memo_create_memo_comment`

**Added / changed**:

- `Memo.parent` (field 12) changes from `OUTPUT_ONLY` to `OPTIONAL + IMMUTABLE`. Set it on creation only; it cannot be updated afterwards. Format: `memos/{memo}`.
- `Memo.comment_count` (new, output only) — the number of readable comments directly on this memo. After the #25 fix it is field 18 (see §14).
- `ListMemosRequest.filter` gains two new fields:
  - `parent` — the resource name of the memo this one comments on, or `null` for top-level memos. Supports `==` and comparisons against `null`. `parent != "memos/x"` is rejected (the test would silently drop top-level memos).
  - `name` — the memo's own resource name (`memos/{uid}`). Supports `==` and `in [...]` so a caller can fetch a known set of memos in one call.
- `ListMemos` **no longer excludes comments**. The previous `ExcludeComments: true` default in `store.FindMemo` is gone. Add `parent == null` to `filter` to get the previous behavior.
- `SetMemoRelations` accepts only `REFERENCE` relations; it no longer needs to reject `COMMENT` (the type is gone).
- `MemoService.CreateMemo` now accepts `memo.parent`. The parent is resolved and read-access-checked before any write. The parent must not be archived. A memo cannot comment on itself (`memoUID == parentMemo.UID` → `INVALID_ARGUMENT`).
- `UserService.GetUserStats` and `ListUserStats` now count comments unless `filter` excludes them with `parent == null`. The previous `ExcludeComments: true` flag in `store.FindMemo` is gone for stats too.
- `convertMemoFromStore` now also runs `batchCountMemoComments` for single-memo `GetMemo` calls, so `commentCount` is always populated. `ListMemos` does one `batchCountMemoComments` call for the whole page — no N+1.
- `batchConvertMemoRelations` (used by `ListMemos`) now filters by `Type = MemoRelationReference` in both directions, so a comment's `COMMENT` row no longer leaks through `Memo.relations`. The comment's parent is exposed as `Memo.parent` and counted as `Memo.comment_count` instead.
- Notifications: `createMemoCommentNotification` is still called when `parent` is set on a `CreateMemo`, so the parent's author still gets an in-app notification. `DispatchMemoCommentCreatedWebhook` is still called.
- `prepareMemoRelations` no longer switches on type; `REFERENCE` is the only allowed type, everything else returns `INVALID_ARGUMENT`.

### Before

```http
POST /api/memos/AbCdEf/comments
Content-Type: application/json

{ "comment": { "content": "nice post", "visibility": "PUBLIC" } }
```

```http
GET /api/memos/AbCdEf/comments
```

### After

```http
POST /api/memos
Content-Type: application/json

{
  "memo": {
    "parent": "memos/AbCdEf",
    "content": "nice post",
    "visibility": "PUBLIC"
  }
}
```

```http
GET /api/memos?filter=parent == "memos/AbCdEf"&pageSize=50
```

### Resource shape

```json
{
  "name": "memos/CommentUID",
  "uid": "CommentUID",
  "parent": "memos/AbCdEf",
  "content": "nice post",
  "visibility": "PUBLIC",
  "commentCount": 0,
  "tags": [],
  "createTime": "2026-11-21T09:30:00Z"
}
```

For a top-level memo with three readable comments:

```json
{
  "name": "memos/AbCdEf",
  "uid": "AbCdEf",
  "parent": "",
  "content": "standup notes",
  "commentCount": 3,
  "tags": ["work"]
}
```

`Memo.parent` is an `optional string` so it serializes as `""` (empty) for top-level memos, not `null`. To test for "is a comment", check `parent.isNotEmpty()`.

### Filter grammar additions

| Field | Type | Allowed operators | Examples |
|---|---|---|---|
| `name` | string (resource name) | `==`, `!=`, `in [...]` | `name == "memos/abc"`; `name in ["memos/abc", "memos/def"]` |
| `parent` | string (resource name) or null | `==` only (and `== null` / `!= null`) | `parent == null` (top-level only); `parent == "memos/abc"` (comments on one memo) |

The `parent != "memos/x"` form is rejected at compile time with `operator != not allowed for field "parent"` because the SQL it would produce (`parent_relation IS NOT NULL OR parent_relation != ?`) would silently drop top-level memos.

SQL shape (SQLite shown; MySQL uses `CONCAT`, others use `||`):

```sql
-- name in ["memos/abc", "memos/def"]
('memos/' || memo.uid) IN ('memos/abc', 'memos/def')

-- parent == null
(SELECT … FROM memo_relation AS parent_relation
 JOIN memo AS parent_memo ON parent_memo.id = parent_relation.related_memo_id
 WHERE parent_relation.memo_id = memo.id AND parent_relation.type = 'COMMENT'
 ORDER BY parent_memo.id LIMIT 1) IS NULL

-- parent == "memos/abc"
(SELECT …) == 'memos/abc'
```

The `parent` field is implemented as a correlated subquery rather than a join because a memo has at most one `COMMENT` relation as the source, and adding a join to every memo query would be wasted work.

### Migration guide

1. **Replace `ListMemoComments` calls with `ListMemos` filtered by `parent`**. The page token, page size, and order-by semantics are the same as `ListMemos`. Each comment's own audience is applied — a readable comment is returned even when its parent is not, the same way a direct `GetMemo` of the comment already worked.
2. **Replace `CreateMemoComment` with `CreateMemo`**. Set `memo.parent` to the parent memo's `name` (`"memos/AbCdEf"`). The created memo's `parent` is populated in the response.
3. **Add `parent == null` to every existing `ListMemos` filter** unless you intentionally want comments mixed in. The previous default of excluding comments is no longer the server's behavior.
4. **Add `parent == null` to `GetUserStats` / `ListUserStats` filter** unless you want tags and counts to include comments. Without this, your tag cloud and "memos this month" widget will count comments.
5. **Stop reading `MemoRelation.Type.COMMENT`**. The enum value is reserved. `Memo.relations` will only contain `REFERENCE` entries. To get a memo's comment count, read `Memo.comment_count`. To get a comment's parent, read `Memo.parent`.
6. **Drop the MCP comment tools** if you used them. `memo_list_memos` and `memo_create_memo` cover the same ground.
7. **Regenerate protobuf** if you use binary protobuf encoding. JSON field names are unchanged; only the binary wire format is affected (because `comment_count` is a new field and `tags`/`property`/`snippet`/`create_time`/`update_time` were momentarily moved and then restored — see §14).

### Android implementation

```kotlin
// Before — broken under 26.11.2+:
suspend fun listComments(memoUid: String): List<Memo> =
    client.get("/api/memos/$memoUid/comments").comments

suspend fun createComment(parentUid: String, content: String, visibility: String): Memo =
    client.post("/api/memos/$parentUid/comments",
        body = mapOf("comment" to mapOf("content" to content, "visibility" to visibility)))

// After — works on 26.11.2+:
suspend fun listComments(parentName: String, pageSize: Int = 50, pageToken: String? = null): ListMemosPage {
    val filter = """parent == "$parentName" """      // e.g. parent == "memos/AbCdEf"
    return memoListApi.listMemos(filter = filter, pageSize = pageSize, pageToken = pageToken)
}

suspend fun createComment(parentName: String, content: String, visibility: String): Memo {
    val body = buildJsonObject {
        put("memo", buildJsonObject {
            put("parent", parentName)
            put("content", content)
            put("visibility", visibility)
        })
    }
    return client.post("/api/memos", body)
}

// Top-level memos only — the new default for a "feed":
suspend fun listTopLevelMemos(filter: String? = null): ListMemosPage {
    val full = if (filter.isNullOrBlank()) "parent == null"
               else "($filter) && parent == null"
    return memoListApi.listMemos(filter = full)
}

// User stats excluding comments (matches pre-26.11.2 behavior):
suspend fun userStatsNoComments(user: String): UserStats =
    tagsApi.getUserStats(parent = user, filter = "parent == null")
```

### Behavioral notes

- Deleting a memo still cascades to its comment subtree. The web client's `TestDeleteMemo_DeletesCommentSubtreeOnly` confirms this still works.
- `commentCount` counts only the comments the caller can read, not the absolute count. A `PRIVATE` comment by another user is not counted for you.
- The parent of a comment is shown in lists via the new `MemoParentStripView` in the web client ("a strip above its card"). A mobile client can mimic this with a small `Memoparent →` header on the comment card when `parent` is set and the comment is shown outside its parent's detail view.
- The web client batch-fetches the parents of a page of comments with one `ListMemos?filter=name in ["memos/…", "memos/…", …]` request. The new `name` filter is what makes this efficient.
- Webhooks: `DispatchMemoCommentCreatedWebhook` is still called for `CreateMemo` with `parent`. Existing webhook subscriptions for `memo.comment.created` continue to fire.
- SSE: still emits one `memo.changed` event per comment creation (no double broadcast).
- The MCP `memo_list_memo_comments` and `memo_create_memo_comment` are removed from the catalog. `memo_list_memos` with `parent == "memos/x"` and `memo_create_memo` with `parent` cover them.

### Cross-references

- `Memo.parent` field reference — [14-data-models.md](14-data-models.md)
- `Memo.comment_count` field reference — [14-data-models.md](14-data-models.md)
- Filter grammar for `parent` and `name` — [10-filter-cel-syntax.md](10-filter-cel-syntax.md)
- Tag counts now include comments (use `parent == null` to exclude) — [18-tags-guide.md §18.7.2](18-tags-guide.md)
- API changelog in the proto repo — `proto/api/CHANGELOG.md`

---

## 12. Filter: empty scalar `IN []` renders as `1 = 0`

**Source**: `filter/render.go`, `filter/engine_test.go` (patch 26.11.2 #19).

### What changed

A CEL filter with `field in []` where `field` is a scalar (string, int, bool) used to compile in dialect-specific SQL that would either error or return nothing. It now compiles deterministically to `1 = 0` (false) with no arguments, on every dialect. The same change applies to `field in []` on attachment fields.

### Before

`tag in []` could return:
- `INVALID_ARGUMENT` from the filter engine on some expressions
- a SQL fragment that produced an empty result on others

### After

```sql
-- All dialects, every scalar IN [] case:
1 = 0
```

Negation works as expected:

| Filter | SQL |
|---|---|
| `visibility in []` | `1 = 0` |
| `!(visibility in [])` | `NOT (1 = 0)` |
| `visibility in [] \|\| creator_id == 1` | `1 = 0 OR creator_id = ?` |

### Fields covered

| Schema | Fields |
|---|---|
| Memo | `visibility`, `creator_id`, `creator`, `space`, `content`, `name` |
| Attachment | `filename`, `mime_type`, `creator`, `memo_id`, `space` |

`created_ts in []` and `updated_ts in []` (and `create_time in []` on attachments) are still rejected with `does not support IN() comparisons` because timestamps do not support `IN` in the schema.

### Android impact

Your filter builder can stop special-casing empty tag lists. `tag in []` is now safe to send; it returns no memos. `!(tag in [])` returns all. This is what `TagFilters.forAnyOf([])` in [18-tags-guide.md §18.5.2](18-tags-guide.md) returns.

---

## 13. Memo export: outgoing relations queried by source memo ID

**Source**: `server/api/user_service_memo_export.go` (patch 26.11.2 #20).

### What changed

The export loader builds the user's archive in chunks (default 500 memos per chunk). For each chunk it loads outgoing `REFERENCE` relations. The previous query used `MemoIDList` (which matches either endpoint of a relation), then filtered client-side to keep only the relations whose source was the user's own memo. A relation whose source was another user's memo and whose target was the user's memo (an *incoming* reference) was matched by `MemoIDList` and then dropped — fine — but a relation from the user's memo `first.ID` to `last.ID` where `last.ID` was in a *different* chunk was matched only when the `last.ID` chunk was loaded, then dropped because `first.ID` was not in that chunk. The result: outgoing relations crossing chunk boundaries were silently dropped.

The fix: query by `SourceMemoIDList` instead, so only outgoing relations from the user's own memos are matched in the first place.

### Before

```go
relations, err := s.Store.ListMemoRelations(ctx, &store.FindMemoRelation{
    MemoIDList: chunk,        // matches either endpoint
    Type:       &relationType,
})
for _, relation := range relations {
    if _, own := export.memoUIDs[relation.MemoID]; !own {
        continue              // dropped if source is not in this chunk
    }
    // ... record relation
}
```

### After

```go
relations, err := s.Store.ListMemoRelations(ctx, &store.FindMemoRelation{
    SourceMemoIDList: chunk,  // matches only the source endpoint
    Type:             &relationType,
})
for _, relation := range relations {
    // ... record relation, no filter needed
}
```

### Android impact

None directly. The export endpoint (`/api/users/{user}:exportMemos`) is the only caller. But if you import an exported archive and then re-export it, you will now see all `REFERENCE` relations preserved across the round trip. If you cached an export from before this fix, re-export to pick up the missing relations.

---

## 14. `Memo.comment_count` field number kept at 18

**Source**: `proto/api/memo_service.proto`, `proto/api/CHANGELOG.md` (patch 26.11.2 #25). This is the follow-up to §11.

### What changed

When `Memo.comment_count` was introduced in patch #22, it was inserted at field number 13, and the fields after it (`tags`, `property`, `snippet`, `create_time`, `update_time`) were renumbered 14–18. This broke binary protobuf decoding for any client still running the previous bundle, because the web client uses binary protobuf and a tab still on the old bundle could not decode a memo from the new server (the save was sent twice because the response failed to decode).

The fix: `comment_count` is moved to field 18, and `tags`, `property`, `snippet`, `create_time`, `update_time` return to their original numbers 13–17.

### Final `Memo` field numbers

| Field | Number | Behavior |
|---|---|---|
| `name` | 1 | unchanged |
| `uid` | 2 | unchanged |
| `creator` | 3 | unchanged |
| `create_time` | 16 | unchanged |
| `update_time` | 17 | unchanged |
| `content` | 4 | unchanged |
| `visibility` | 5 | unchanged |
| `pinned` | 8 | unchanged |
| `attachments` | 9 | unchanged |
| `relations` | 10 | unchanged |
| `reactions` | 11 | unchanged |
| `parent` | 12 | changed to OPTIONAL + IMMUTABLE (was OUTPUT_ONLY) |
| `tags` | 13 | unchanged |
| `property` | 14 | unchanged |
| `snippet` | 15 | unchanged |
| `comment_count` | 18 | **NEW** (additive) |

### Before (between #22 and #25, briefly)

```protobuf
int32 comment_count = 13;                          // moved
repeated string tags = 14;                          // was 13
Property property = 15;                             // was 14
string snippet = 16;                                 // was 15
google.protobuf.Timestamp create_time = 17;          // was 16
google.protobuf.Timestamp update_time = 18;          // was 17
```

### After

```protobuf
repeated string tags = 13;                           // restored
Property property = 14;                              // restored
string snippet = 15;                                 // restored
google.protobuf.Timestamp create_time = 16;          // restored
google.protobuf.Timestamp update_time = 17;          // restored
int32 comment_count = 18;                            // additive, new field
```

### Android impact

- **JSON clients**: no impact. JSON field names never changed; the field number is invisible to JSON.
- **Binary protobuf clients**: regenerate from the new schema. The change is now additive — a client built against the pre-26.11.2 schema will still decode a memo from a 26.11.3 server (it will skip the unknown `comment_count` field 18). The reverse is also true.
- **Do not** rely on the field numbers between #22 and #25 — they were never in a tagged release. The 26.11.2 release shipped with the additive (18) form.

---

## Quick reference: new/changed endpoints

| Method | Path | Status | Change |
|---|---|---|---|
| `POST` | `/api/{parent=users/*}/views:reorder` | **NEW** | Reorder saved memo views |
| `GET` | `/file/attachments/{uid}` | Changed | External attachments now return 302 redirect |
| `PATCH` | `/api/attachments/{attachment}` | Changed | Nil body now returns 400 instead of 500 |
| `PATCH` | `/api/{user_setting.name=users/*/settings/*}` | Changed | Nil body now returns 400 instead of 500 |
| `POST` | `/api/{parent=users/*}/webhooks` | Changed | Nil body now returns 400 instead of 500 |
| `POST` | `/api/{name=users/*}:importMemos` | Changed | REPLACE validates image refs; preexisting attachments survive bind failure |
| `GET` | `/file/attachments/{uid}` | Changed | Local index.html served as octet-stream (no redirect loop) |
| `GET` | `/file/attachments/{uid}` | Changed | Stale refresh cookie → anonymous (401) instead of 500 |
| `GET` | `/api/memos/{memo}/comments` | **REMOVED** | Use `GET /api/memos?filter=parent == "memos/{memo}"` |
| `POST` | `/api/memos/{memo}/comments` | **REMOVED** | Use `POST /api/memos` with `memo.parent` set |
| `GET` | `/api/memos` | Changed | Now returns comments too; add `parent == null` to exclude |
| `POST` | `/api/memos` | Changed | Accepts `memo.parent` to create a comment on a memo |
| `GET` | `/api/users/{user}:getStats` | Changed | Tag counts now include comments; pass `filter=parent == null` to exclude |
| `GET` | `/api/users/{parent}/stats` | Changed | Same as above |
| `PATCH` | `/api/{name=memos/*}/relations` | Changed | `COMMENT` relation type rejected (the enum is `reserved` now) |
| — | `Memo.parent` | Changed | `OUTPUT_ONLY` → `OPTIONAL + IMMUTABLE` (settable on creation only) |
| — | `Memo.comment_count` | **NEW** (field 18) | Output only; count of readable comments directly on this memo |
| — | `MemoRelation.Type.COMMENT` | **REMOVED** (reserved 2) | Use `Memo.parent` and `Memo.comment_count` instead |
| — | `ListMemosRequest.filter` | Gained `parent`, `name` | `parent == null`, `parent == "memos/x"`, `name in [...]` |
| — | `Memo.snippet` | Changed | Now includes `@mentions`, properly separates nested tight lists, up to 160 chars with `…` |
| — | `Memo.property.title` | Changed | Now includes `@mentions`, `#tags`, autolinks, inline math, emails |

---

Back to: [README](README.md) · See also: [17 — Attachment display guide](17-attachment-display-guide.md) · [18 — Tags guide](18-tags-guide.md)
