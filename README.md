# umeos

umeos is an Android app for writing and managing notes with a Memos server. You can also use it without a server, keeping notes only on your phone.

It is built with Kotlin and Jetpack Compose. It has a light Markdown editor in Gruvbox colours, adapted from the `mark-main.zip` project.

## App details

| Item | Detail |
| --- | --- |
| Works on | Android 8.0 (API 26) and newer |
| compileSdk and targetSdk | 36 (Android 16) |

## Getting connected

1. In Memos, create a Personal Access Token (PAT). This is a key that lets the app use your account.
2. Open umeos and enter your server address and PAT.
3. Tap **Verify and connect**.

The app checks your token using `GET /api/auth/me`. Your server address and token are kept in AndroidX encrypted storage.

### Which server address to use

| Where Memos is running | Address to use |
| --- | --- |
| On the same Android device (for example, in Termux) | `http://localhost:5230/` (this is the default) |
| On your computer, with the app in an Android emulator | `http://10.0.2.2:5230` |
| On another machine, with the app on a real phone | An HTTPS address, or a local network address |

If you use a local network address, make sure Memos is set to accept connections from your network.

## How your notes are saved

| Situation | What happens |
| --- | --- |
| You are online and the note is under 9 KiB | It is saved straight to Memos |
| You are offline | It is saved on your phone until you tap **Refresh** |
| The note is 9 KiB or larger | It stays on your phone and is never uploaded |

Tapping **Refresh** checks the server and uploads any waiting notes that are small enough.

**Important:** notes of 9 KiB or larger exist only on your phone, so keep your own backup of them.

## What you can do

### Notes

- See your list of notes, create new ones and edit them
- Save with the on-screen button or by pressing Ctrl+S
- Start typing right away when you open a new note
- Export all notes saved on your phone as a ZIP file, using the button at the bottom left (shown only when offline)
- Delete a note by swiping it left and confirming

### Search

Open search from the **Refresh** row. It looks through notes on the server (by content and tags, using CEL filters) and notes saved on your phone.

### Calendar and tags

Tap the **umeos** title to open the sidebar.

- The calendar highlights the days when you created notes
- Tap a date to see only the notes from that day
- See your tags and how many notes each one has

Note dates are saved on your phone for the calendar. Tags and their counts come from Memos.

## The editor

- Switch between editing and preview
- See formatted Markdown, with colours for shell code
- Copy code blocks
- Jump to any heading using the heading picker
- Lists, tasks and quotes continue on their own when you press Enter

The toolbar begins with heading links, code blocks, headings, numbered lists, horizontal lines and quotes. The other Markdown tools come after these.

When you tap on an existing line, the cursor moves there. A new line is added only when you tap below the last line and there is no line under the cursor.

## Attachments

The app first shows only the name and type of each file, so nothing is downloaded until you tap it.

- **Pictures, videos and audio:** tap to download and open them
- **Other files:** tap to open Android's share menu
- **Hold an attachment** (in the editor or in preview) to open a glass menu: **Rename**, **Delete**, or **Select several** to delete a batch at once. These need a server connection.

## What it does not do

- It does not include a folder picker or a manager for Markdown files on your phone
- It does not show pictures inside the note preview yet. The Markdown for the picture is still kept.

## Building the app

This part is for developers.

### With GitHub Actions

1. Upload the project to a GitHub repository.
2. Push to `main` or `master`, open a pull request, or open the **Actions** tab, choose **Build & Release umeos APKs** and tap **Run workflow**.
3. Download the build. It contains three APKs: `arm64`, `armeabi-v7a` and `universal`.

To publish a GitHub Release, push a version tag such as `v1.2.0`. Set up your signing key first.

### On your own computer

You need JDK 17 and Android SDK Platform 36.

On macOS or Linux:

```sh
./gradlew :app:assembleDebug
```

On Windows:

```sh
gradlew.bat :app:assembleDebug
```

You will find the debug APK in `app/build/outputs/apk/`.

## Signing key

Release builds need a signing key. Using the same key every time lets new versions install over old ones.

Add these four secrets to your repository, under the Actions secrets:

| Secret | What to put in it |
| --- | --- |
| `KEYSTORE_BASE64` | Your `.jks` keystore file as Base64 text |
| `KEYSTORE_PASSWORD` | The keystore password |
| `KEY_ALIAS` | The alias you chose when making the key |
| `KEY_PASSWORD` | The key password (can be the same as the keystore password) |

Builds without a version tag use the debug key if these secrets are missing. Debug builds are fine for testing, but you cannot update them to a release build.

### Setting up the secrets from Termux

**1. Install the tools and sign in to GitHub**

```sh
pkg update
pkg install gh openjdk-17
gh auth login
```

**2. Create a new key**

Run this inside your project folder. Enter the same password twice if asked.

```sh
keytool -genkeypair -v -keystore memos-release.jks -alias memos -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 memos-release.jks > memos-release.b64
```

**3. Choose your repository**

You only need this if `gh` cannot find it by itself. Replace `OWNER/REPOSITORY` with your own.

```sh
gh repo set-default OWNER/REPOSITORY
```

**4. Add the secrets**

Commands without `--body` will ask you for the value.

```sh
gh secret set KEYSTORE_BASE64 < memos-release.b64
gh secret set KEYSTORE_PASSWORD
gh secret set KEY_ALIAS --body memos
gh secret set KEY_PASSWORD
```

**5. Delete the temporary file**

```sh
rm memos-release.b64
```

### Keep your key safe

- **Never upload your `.jks` or `.b64` file to the repository.**
- Keep a backup of the `.jks` file somewhere safe and offline. If you lose it, you cannot sign updates with the same key.
- The `mark-main.zip` project came with its own keystore and Base64 key. They are left out of umeos on purpose. Do not use or upload them.

## Documents

The `docs/` folder has the Memos API specification files and the guides for API changes, attachments and tags.

## Licence

The code is released under GPLv3. The icons and branding are not covered by this licence. See [TRADEMARK.md](TRADEMARK.md).

