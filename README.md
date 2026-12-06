# umeos

umeos is a clean, lightweight Android note-taking app built for Memos. You can connect it to your own Memos server, or use it completely offline on your phone without any server at all.

The interface uses warm Gruvbox color themes with translucent glass cards, a full Markdown editor, media viewers, and encrypted credential storage.

---

## Requirements

- Android 8.0 (API 26) or newer
- Target SDK: Android 16 (API 36)

---

## Two Ways to Use umeos

You can switch between server mode and local-only mode at any time from the connection screen or inside Settings.

### Option A: Using umeos with a Memos Server

When you connect umeos to a Memos server, your notes, tags, files, spaces, and preferences stay in sync with your server.

#### 1. Choose Your Server Address

| Where your Memos server runs | Address to enter |
| --- | --- |
| On the same phone (for example, inside Termux) | `http://localhost:5230/` |
| On your computer while testing in an Android emulator | `http://10.0.2.2:5230` |
| On another computer, VPS, or home server | Your `https://...` URL or local Wi-Fi IP |

If you use a local Wi-Fi IP, make sure your Memos server is configured to allow connections from your local network. You can tap **Check server** on the welcome screen to verify the server version and access mode before signing in.

#### 2. Sign In

umeos supports three sign-in methods:

1. **Personal Access Token (PAT):** Paste a token generated in your Memos account (`memos_pat_...`). This is the recommended way for mobile use because tokens stay valid until you revoke them.
2. **Username and Password:** Sign in with your Memos username and password, or create a new account (if registration is open on the server).
3. **SSO (OAuth2):** If your server administrator has configured an identity provider (such as GitHub, Google, or a custom OAuth2 provider), tap the provider button to sign in through your browser and return to the app automatically.

Your server address and credentials are stored in Android encrypted storage (`EncryptedSharedPreferences`). When your access token expires in password/SSO mode, umeos tries to refresh it automatically; if your session is rejected with a 401 error, the app signs you out cleanly and asks you to log in again.

#### 3. Online Sync and the 9 KiB Rule

When connected to a server:

- Notes smaller than 9 KiB are saved directly to Memos.
- If your server is temporarily unreachable, small notes are saved in a private queue on your phone and uploaded the next time you tap **Refresh**.
- Notes that are **9 KiB or larger** stay on your phone as local-only notes and are never uploaded to the server, so make sure to back them up yourself using the offline export feature.

#### 4. What Works Only with a Memos Server

- Uploading and managing attachments (photos, videos, audio, documents, PDFs, links, and EXIF metadata)
- Recording audio voice memos and AI voice transcription (when configured on the server)
- Spaces (team/shared workspaces, member management, and invitations)
- Comments (threaded replies on notes)
- Reactions (emoji responses on notes)
- Memo links (relating one note to another)
- Public share links and viewing someone else's shared note token
- Archive and Restore for notes
- Saved filters (Views) and the advanced CEL filter builder
- Server-synced tag color rules and content blur rules
- Notifications and pending space invitations
- Server-side search, usage quota bars, webhooks, and Memos `.zip` archive import
- Live updates using Server-Sent Events (SSE) with automatic 30-second polling fallback
- Instance administration (for admin accounts)

---

### Option B: Using umeos Offline (Local Only)

If you do not have a Memos server, or just want a private notebook on your phone, tap **Use offline on this device** on the sign-in screen.

#### 1. How Local Storage Works

- All notes are saved directly in app-private storage (`pending_memos` and `pinned_notes`) on your phone.
- Nothing is sent over the network.
- Uninstalling the app or clearing app storage deletes local notes, so use the export option regularly to save backups.

#### 2. What Works Offline

- Creating, reading, editing, and deleting Markdown notes of any size (the 9 KiB server sync limit does not prevent saving locally)
- Switching between Edit mode and formatted Preview mode
- Inline Markdown formatting, code blocks with syntax highlighting, tables, blockquotes, math formulas (`$...$` and `$$...$$`), and heading jump navigation
- Interactive task checkboxes (tapping a checkbox in preview updates the Markdown)
- Local note pinning (swipe a note right or use the long-press menu)
- Searching notes by text or `#tag`
- Filtering notes by creation date using the sidebar calendar
- Browsing the automatic hierarchical tag tree and tag cloud built from `#tags` in your notes
- Customizing themes, glass opacity, and toolbar button order/visibility
- Exporting all local notes into a `.zip` backup file (each note saved as a `.md` file plus an `index.json` index)

#### 3. What You Do Not Have Offline

- Uploading, storing, or viewing new file attachments
- Voice recording transcription
- Spaces, comments, reactions, note relations, share links, and notifications
- Archiving notes, saved views, CEL filters, link previews, and persisted memo locations
- Account profiles, usage stats, webhooks, server `.zip` archive import, and admin controls

---

## How Each Feature Works

### Note List and Quick Actions

- **Tap a note** to open it in preview or editor view.
- **Swipe right** on a note row to pin or unpin it.
- **Swipe left** on a note row to delete it (asks for confirmation first).
- **Long-press a note** to open its quick menu: Pin/Unpin, Archive/Restore, Share links, or Delete.
- **Property indicators** on each row show whether a note is pinned, its visibility (`PRIVATE`, `PROTECTED`, `PUBLIC`, or `SPACE`), whether it contains links, code, tasks, inline images, attachments, a location, comment count, or reactions.
- **Blurred notes:** If a note matches a tag rule that has content blur enabled, its text is hidden behind a blur until you tap it to reveal.

### Markdown Editor and Preview

- **Edit and Preview toggle:** Switch anytime between writing raw Markdown and reading the formatted note.
- **Live toolbar:** Insert bold, italic, strikethrough, headings, links, images, inline/fenced code, tables, quotes, checklists, numbered lists, horizontal rules, and indentation. You can reorder or hide toolbar buttons in Settings.
- **Smart Enter:** Pressing Enter inside lists, task lists, or blockquotes continues the formatting on the next line automatically.
- **Heading jumper:** Open the headings list from the top bar to jump straight to any heading in a long note.
- **Math and code:** Inline math (`$...$`), block math (`$$...$$`), and fenced code blocks render cleanly, with shell syntax highlighting and a one-tap copy button on code blocks.
- **Interactive checklists:** Tapping a task checkbox in Preview toggles `- [ ]` and `- [x]` directly and saves the updated note.
- **Tappable tags and mentions:** Tapping a `#tag` or `@username` inside a note filters the list to matching notes.
- **Inline images and link previews:** Images written in Markdown (`![](file/attachments/...)` or `https://...`) display directly inside Preview. Below the note, any detected URLs show website title/description preview cards fetched through the server.
- **Keyboard shortcut:** Pressing `Ctrl+S` saves the open note.

### Note Metadata (Inside the Editor)

Below the top bar of an open note is a scrollable metadata strip:

- **Visibility:** Choose `PRIVATE`, `PROTECTED` (signed-in users), `PUBLIC`, or `SPACE` (available when a space is selected).
- **Space:** Move a note into a Space or back to your Personal notes.
- **Pin:** Pin or unpin the note on the server (or locally when offline).
- **Location:** Attach latitude, longitude, and a place label to the note.
- **Links (Relations):** Link the current note to other notes and see backlinks from notes that reference it.
- **Share:** Generate time-limited or permanent public share links, copy the share URL, or revoke existing share links.
- **Archive / Restore:** Move a note to the Archived list or bring it back to Active notes.

### Attachments and Media Viewer

- **Adding files:** Tap the add button in the editor (or share files into umeos from another Android app) to upload files in chunks with a progress bar.
- **Automatic Markdown insert:** When enabled in Settings, uploading an attachment automatically inserts `![](file/attachments/<uid>)` into your note text.
- **EXIF metadata:** When enabled in Settings, photo dimensions, camera model, exposure details, capture time, and GPS coordinates are extracted from your image on upload and sent to the server.
- **Attachment strip and photo grid:** Files appear in a bar above the note. If a note has multiple images, you can switch to a 3-column photo grid.
- **Built-in viewers:**
  - **Images:** Pinch-to-zoom, pan, swipe between images, and play Android Motion Photos (`LIVE` video clips using `?motion=true`).
  - **Video and Audio:** Built-in player with play/pause, seek bar, and skip back/forward 10 seconds.
  - **PDF:** Native multi-page PDF page renderer inside the app.
  - **Text and Code files:** Built-in readable text viewer with a copy button.
  - **Other files (archives, spreadsheets, documents):** Downloads with progress and opens Android's share/open-with menu.
- **Manage attachments:** Long-press an attachment in the strip (or open *All attachments* in Settings) to rename it, delete single or multiple attachments in batch, filter by type (All, Unused, Images, Video, Audio, PDF, Text/Code), or replace an attachment file in place while keeping its link intact.

### Comments

Open the comments panel from the top bar of any saved server note to read replies in chronological order or write a new comment attached to that note. Clicking the parent banner on a comment opens the original note.

### Search, Filters, and Saved Views

- **Quick search:** Tap the search button on the bottom bar to search memo text or `#tags`. When online, search queries the server using CEL filters and merges with any local pending notes.
- **Filter builder:** Build structured server filters for pinned notes, visibility, links, code, task lists, incomplete tasks, images, attachments, locations, or custom CEL expressions. You can also save any filter as a **Saved View**.
- **Sidebar navigation:** Tap the **umeos** header to open the sidebar drawer:
  - Switch between **Active** and **Archived** notes.
  - Filter by **All**, **Personal**, or any specific **Space**.
  - Apply any **Saved View**.
  - Tap a date on the **Calendar** to filter notes created on that day (the week start day follows your server setting).
  - Browse **Hierarchical Tags** (such as `work/project` grouped under `work`) or open the full **Tag Cloud**.

### Settings Pane

Inside the sidebar drawer, tap **Settings** to manage everything in one place:

- **Account:** View your username/role, upload or remove your profile avatar, edit display name, email, bio, change password, delete your account, or sign out.
- **Usage and stats:** Check memo count, storage used vs server limits, max upload size, and link/code/task counts.
- **Memos preferences:** Set default memo visibility (`PRIVATE`, `PROTECTED`, `PUBLIC`), toggle Markdown source mode on the server (`EDITOR` setting), toggle sending EXIF metadata on upload, and toggle auto-inserting Markdown after upload.
- **Tags and rules:** Open the tag cloud or create regex-based rules to assign custom background colors or blur protection to sensitive tags.
- **Access tokens (PAT):** List, create (with expiration days), copy, and revoke personal access tokens.
- **Linked identities:** View linked OAuth2/SSO accounts, link a new provider, or unlink existing ones.
- **Notifications and invites:** View unread comment/mention notifications, mark them as read, delete them, or accept/decline pending Space invitations. An unread count indicator appears on the Settings button when new notifications or invites arrive.
- **Spaces:** Create spaces, edit space titles/descriptions/icons, promote/demote or remove members, invite users, revoke invitations, or leave/delete spaces.
- **Saved filters (Views):** Create, edit, reorder, apply, or delete saved CEL views.
- **Webhooks:** Create, edit, reveal signing secrets, and delete user webhooks.
- **All attachments:** Browse all server attachments across memos (including unlinked/unused files), preview them, jump to their parent memo, rename, replace, or delete them.
- **Import, export, and shares:** Upload a Memos export `.zip` archive (with dry-run validation and `SKIP`, `REPLACE`, or `DUPLICATE` conflict policies), export local offline notes to `.zip`, or paste a share token/URL to view a shared memo.
- **Live updates:** Toggle SSE real-time refresh (`/api/sse`) and 30-second polling fallback.
- **Server info and Instance admin:** View server version, access mode, public URL, and admin contact. If signed in as an admin, open the **Instance administration** panel to view database/storage stats, configuration-managed resources, edit instance title, registration/password auth rules, week start day, access mode (`Private`/`Public`), default usage limits, SMTP email settings and test email, SSO identity providers, and manage users (create, promote/demote role, archive/restore, delete, or export any user's memos as a `.zip` archive).
- **Appearance and layout:** Pick a Gruvbox color theme, drag and drop to reorder or hide editor toolbar buttons, and adjust glass panel opacity.

---

## Building the App

### Using GitHub Actions

1. Push the project files to a GitHub repository.
2. Push to `main` / `master`, open a pull request, or manually trigger **Run workflow** in the **Actions** tab.
3. Download the built APKs (`arm64`, `armeabi-v7a`, or `universal`) from the workflow artifacts, or tag a release (for example `v1.0.0`) to publish signed release APKs if signing secrets are configured.

### Building Locally

You need JDK 17+ and Android SDK Platform 36:

```sh
./gradlew :app:assembleRelease
```

On Windows:

```sh
gradlew.bat :app:assembleRelease
```
