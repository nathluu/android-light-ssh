# Light SSH — System Design

Status: **living document**. This is the source of truth for architecture decisions.
If code and this document disagree, either fix the code or update this document in
the same change; never leave them silently divergent.

Last revised: 2026-12-12

---

## 1. Purpose and scope

Light SSH is a lightweight, single-purpose SSH client for Android. "Lightweight" is a
design constraint, not a slogan: small APK, few dependencies, no analytics, no
network access other than the SSH connections the user opens.

### 1.1 v1 scope (build this)

| Area | Included in v1 |
|---|---|
| Interactive shell | PTY shell over SSH-2, multiple concurrent sessions, xterm-256color terminal |
| Authentication | Password (prompted, or saved per host, Keystore-encrypted, §8.2.1), public key (Ed25519, RSA, ECDSA) |
| Host verification | Trust-on-first-use (TOFU) with a known-hosts store; hard block on key mismatch |
| Saved hosts | Create / edit / delete / reorder host profiles |
| Key management | Generate Ed25519 / RSA keys on device, import OpenSSH/PEM private keys, export/copy public key, delete; private keys encrypted at rest with an Android Keystore wrapping key |
| Background | Sessions survive the app being backgrounded, via a foreground service |
| Terminal UX | Extra-keys row (Esc, Ctrl, Alt, Tab, arrows, etc.), copy/paste, font size, resize handling |

### 1.2 Explicitly out of scope for v1 (future work)

Do not implement these unless the user asks. Keep the architecture open to them.

- Port forwarding (local `-L`, remote `-R`, dynamic SOCKS `-D`)
- SFTP / SCP file browser and transfer
- SSH agent / agent forwarding
- Jump hosts (`ProxyJump`), proxy commands
- Mosh, telnet, serial, local shell
- Import of `~/.ssh/config` files
- Cloud sync / backup of hosts or keys
- Hardware-backed SSH signing (FIDO2 `sk-ssh-ed25519`, Keystore-resident signing keys)
- Tablets / foldables-specific layouts beyond what Compose gives for free

### 1.3 Platform targets

| Setting | Value | Consequence |
|---|---|---|
| `compileSdk` / `targetSdk` | 37 (Android 17) | Must comply with Android 17 behavior changes |
| `minSdk` | 36 (Android 16) | **No `Build.VERSION.SDK_INT` checks are needed for APIs ≤ 36.** Use modern APIs directly |
| Language | Kotlin only (no Java sources, except vendored code — see §6) | |
| JDK / bytecode target | 21 (`jvmToolchain(21)`, source/target `VERSION_21`) | Gradle uses the local JDK 21; no extra toolchain download |
| UI | Jetpack Compose + Material 3; Termux `TerminalView` embedded via `AndroidView` | |
| Package / namespace | `qbase.io.lightssh` | |

---

## 2. Architectural principles

1. **Layered, unidirectional data flow.** UI → ViewModel → domain/services → data. State
   flows up as `StateFlow`; events flow down as function calls. No layer reaches upward.
2. **Sessions outlive screens.** An SSH session is owned by the process-scoped
   `SessionManager`, never by a ViewModel or Composable. Screens *attach* to sessions.
3. **Secrets are never plain at rest and never logged.** Passwords live only in
   `CharArray`s for the duration of the connect call and are zeroed afterwards; a password
   the user chose to remember is stored only through `PasswordStore`, encrypted with the
   Keystore wrapping key (§8.2.1). Private keys are only decrypted in memory, right before
   authentication.
4. **No blocking I/O on the main thread.** All JSch calls happen on `Dispatchers.IO`
   (or a dedicated per-session thread for the read loop).
5. **Manual dependency injection.** A single `AppContainer` built in `LightSshApp.onCreate`
   owns singletons. No Hilt/Dagger/Koin.
6. **Interfaces at the seams.** `SshClient`, repositories and `KeyVault` are interfaces so
   they can be faked in JVM unit tests. JSch, Room and Keystore types must not leak past
   their implementation classes.
7. **Minimal dependencies.** Adding a library requires a reason recorded in §11.

---

## 3. High-level architecture

```
┌──────────────────────────────────────────────────────────────────────────┐
│ UI layer (Compose, Navigation 3)                                         │
│  HostListScreen  HostEditScreen  TerminalScreen  KeyListScreen  Settings │
│        │               │               │               │                 │
│  ViewModels (one per screen, constructed from AppContainer)             │
└────────┼───────────────┼───────────────┼───────────────┼─────────────────┘
         │               │               │               │
┌────────▼───────────────▼───────────────▼───────────────▼─────────────────┐
│ Domain / services                                                        │
│  SessionManager ◄──── SshConnectionService (foreground service)         │
│     │  owns N × TerminalSessionController                                │
│     │        ├─ SshSession (interface)                                   │
│     │        └─ TerminalEmulator (vendored Termux)                       │
│  HostKeyVerifier        KeyManager                                       │
└────────┬──────────────────────┬─────────────────────┬────────────────────┘
         │                      │                     │
┌────────▼─────────┐  ┌─────────▼─────────┐  ┌────────▼──────────────────┐
│ ssh/             │  │ data/ (Room)      │  │ security/                 │
│  SshClient       │  │  HostRepository   │  │  KeyVault (Keystore AES)  │
│  JschSshClient   │  │  KnownHostRepo    │  │  KeyGenerator / Importer  │
│  (JSch)          │  │  KeyRepository    │  │                           │
└──────────────────┘  │  SettingsRepo     │  └───────────────────────────┘
                      │  (DataStore)      │
                      └───────────────────┘
```

---

## 4. Module and package layout

Gradle modules:

| Module | Contents | Why separate |
|---|---|---|
| `:app` | Everything except the terminal engine | Single app module keeps build fast and simple |
| `:terminal` | Vendored Termux `terminal-emulator` + `terminal-view`, patched (see §6) | Third-party code with its own license and style; must not be reformatted or mixed with app code |

Do not split `:app` into more modules unless build time becomes a real problem.

Packages inside `:app` (`app/src/main/kotlin/qbase/io/lightssh/`):

```
qbase.io.lightssh
├── LightSshApp.kt              Application subclass; builds AppContainer
├── AppContainer.kt             Manual DI graph (see §5)
├── MainActivity.kt             Single activity; hosts Compose + Navigation 3
├── Navigation.kt               NavDisplay + entry provider
├── NavigationKeys.kt           @Serializable NavKey objects/classes
│
├── model/                      Pure Kotlin domain types; no Android imports
│   ├── HostProfile.kt
│   ├── AuthMethod.kt
│   ├── KnownHost.kt
│   ├── SshKey.kt               Key metadata (never private material)
│   └── SessionState.kt
│
├── data/                       Persistence
│   ├── db/
│   │   ├── LightSshDatabase.kt Room database
│   │   ├── HostEntity.kt, KnownHostEntity.kt, KeyEntity.kt
│   │   └── Daos.kt             HostDao, KnownHostDao, KeyDao
│   ├── HostRepository.kt       interface + RoomHostRepository
│   ├── KnownHostRepository.kt  interface + RoomKnownHostRepository
│   ├── KeyRepository.kt        interface + RoomKeyRepository (metadata only; no key material)
│   └── SettingsRepository.kt   interface + DataStoreSettingsRepository
│
├── security/
│   ├── KeyVault.kt             Encrypt/decrypt private key blobs with Keystore AES key
│   ├── PasswordStore.kt        Saved SSH passwords per host, encrypted with KeyVault (§8.2.1)
│   ├── KeyGenerator.kt         Generate Ed25519 / RSA key pairs
│   ├── KeyImporter.kt          Parse OpenSSH / PEM / PKCS#8 private keys
│   └── Fingerprints.kt         SHA-256 fingerprint formatting (OpenSSH style)
│
├── ssh/
│   ├── SshClient.kt            interface SshClient, SshSession, Credentials
│   ├── JschSshClient.kt        JSch implementation
│   ├── JschSession.kt          SshSession over a JSch ChannelShell
│   ├── HostKeyVerifier.kt      Bridges JSch HostKeyRepository ↔ KnownHostRepository + UI prompt
│   ├── UserPrompter.kt         Suspending connect-thread ↔ UI prompt bridge (host keys, 2FA, passphrases)
│   ├── ConnectionLog.kt        Per-session diagnostic log of connection steps (§9.1)
│   ├── LocalNetwork.kt         Is a host on the local network? (Android 17 protection, §8.5)
│   └── SshException.kt         Sealed error hierarchy (see §9)
│
├── logging/
│   ├── AppLog.kt               App logger: logcat (tag "LightSSH") + in-memory AppLogBuffer (§9.2)
│   ├── AppLogBuffer.kt         Process-wide bounded log shown on the Log screen
│   ├── CrashStore.kt           Saves the last uncaught crash for the next run (§9.2)
│   └── LogLevel.kt
│
├── session/
│   ├── SessionManager.kt       Process-scoped registry of live sessions
│   ├── LocalNetworkPermission.kt  ACCESS_LOCAL_NETWORK check + app settings intent (§8.5)
│   ├── TerminalSessionController.kt  Glues SshSession ↔ TerminalEmulator
│   └── SshConnectionService.kt Foreground service
│
└── ui/
    ├── theme/
    ├── hosts/                  HostListScreen, HostEditScreen + ViewModels
    ├── terminal/               TerminalScreen, ExtraKeysRow, TerminalViewModel
    ├── keys/                   KeyListScreen, KeyDetailScreen, GenerateKeyDialog
    ├── settings/               SettingsScreen
    ├── log/                    LogScreen + LogViewModel (app log, last crash; §9.2)
    └── common/                 Shared composables, dialogs (PromptHost, SecretDialog, PasswordDialog, LocalNetworkGate)
```

### 4.1 Implementation progress

Update this list as milestones land (one line per milestone).

**Device testing:** the Android emulator must not be run on the development machine (it
crashes it). Verification is JVM unit tests plus end-to-end SSH tests against a Docker sshd.
Instrumented tests in `app/src/androidTest` are written and compiled but **have not run yet**.
Run `./gradlew :app:connectedDebugAndroidTest` on a physical device before release.

- **M1 Foundations — done.** `LightSshApp`/`AppContainer`, models, Room v1 (hosts,
  known_hosts, keys), DataStore settings, host list + host edit screens, Nav3 keys with
  per-entry ViewModel stores. Icons are local vector drawables (no `material-icons` dependency).
- **M2 Keys — done (JVM-tested).** `KeyVault` (Keystore AES-GCM), `KeyCodec` (JSch-based
  generate/import, OpenSSH v1 output), `KeyManager` (encrypted files + metadata), key list,
  generate, import (file/paste, passphrase keep/strip) and key detail screens. Fixture keys
  made with `ssh-keygen` live in `app/src/test/resources/keys/`.
- **M3 SSH layer — done (JVM + Docker E2E tested).** `JschSshClient`/`JschSession`,
  `HostKeyVerifier` (TOFU), `UserPrompter`, `SshException` mapping, algorithm allow-list.
  E2E tests: `tools/test-sshd/run.sh` then `LIGHTSSH_E2E=1 ./gradlew :app:testDebugUnitTest`.
- **M4 Terminal — done (JVM-tested; view untested on device).** `:terminal` vendored at Termux
  v0.118.3 with one patch; `scripts/update-terminal.sh apply|check|diff`;
  `TerminalSessionController` (reader thread → coalesced main-thread appends with 64 KiB
  back-pressure, ordered writer channel, debounced resize, reattach on reconnect); `TerminalPane`
  (TerminalView in `AndroidView`, clipboard, pinch zoom) and `ExtraKeysRow` (sticky one-shot Ctrl/Alt).
- **M5 Sessions — done (JVM + Docker E2E tested; service/notification untested on device).**
  `SessionManager` (open/reconnect/disconnect/close, network loss, key passphrase prompt),
  `SshConnectionService` (`specialUse`, "Disconnect all" action), `ServiceForegroundKeeper`,
  `NetworkMonitor` (1.5 s grace for handovers), `TerminalScreen`, `PromptHost` dialogs, connect flow
  with password prompt and one-time notification permission request, active sessions on the host
  list, and "Forget saved host key" in host settings. `SessionE2ETest` drives the whole stack
  against Docker.
- **M6 Settings + release — done.** Settings screen (font size, scrollback, keep screen on,
  `FLAG_SECURE`), Settings/Keys actions on the host list, R8 + resource shrinking on for release
  (~3.7 MB APK). Checked: JSch's by-name classes are kept, and Bouncy Castle and Termux use no
  reflection, so renaming them is safe.

**Untested until a physical device run:** Keystore vault and `JschAndroidCryptoTest` (Bouncy Castle
on ART), the terminal view (IME, insets, selection, pinch zoom), the foreground service and
notification, `FLAG_SECURE`, the release APK at runtime, and the Room/Compose instrumented tests.

---

## 5. Dependency injection (`AppContainer`)

```kotlin
class AppContainer(context: Context) {
  private val appContext = context.applicationContext
  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  val database: LightSshDatabase by lazy { LightSshDatabase.build(appContext) }

  val hostRepository: HostRepository by lazy { RoomHostRepository(database.hostDao()) }
  val knownHostRepository: KnownHostRepository by lazy { RoomKnownHostRepository(database.knownHostDao()) }
  val keyRepository: KeyRepository by lazy { RoomKeyRepository(database.keyDao()) }   // metadata only
  val settingsRepository: SettingsRepository by lazy { DataStoreSettingsRepository(appContext) }

  val keyVault: KeyVault by lazy { AndroidKeystoreKeyVault() }
  val keyManager: KeyManager by lazy { KeyManager(keyRepository, keyVault, appContext.filesDir) } // owns key files

  val userPrompter = UserPrompter()   // suspending bridge to UI, see §8.3
  val sshClient: SshClient by lazy { JschSshClient(knownHostRepository, userPrompter) }
  val sessionManager: SessionManager by lazy { SessionManager(appContext, sshClient, keyManager, appScope) }
}
```

Rules:

- `LightSshApp.onCreate` creates the one `AppContainer`; access via
  `(context.applicationContext as LightSshApp).container`.
- ViewModels are created with `viewModel { FooViewModel(container.x, container.y) }`
  (the `viewModel(initializer = …)` factory). Never construct repositories inside a ViewModel.
- Tests construct classes directly with fakes; they never touch `AppContainer`.

---

## 6. Terminal subsystem

### 6.1 Choice

We use the Termux **terminal-emulator** (VT100/xterm state machine, screen buffer,
scrollback) and **terminal-view** (Android `View` rendering + input) libraries,
licensed Apache-2.0 (verify the license header when vendoring and keep `NOTICE`).

### 6.2 Why vendored, not a Maven dependency

Upstream `TerminalSession` is `final` and spawns a **local** subprocess through JNI
(`JNI.createSubprocess`). `TerminalView` is hard-wired to `TerminalSession`. Neither fits
a remote byte stream. So:

1. Copy `terminal-emulator` and `terminal-view` sources into `:terminal` at a pinned
   upstream tag (see §6.2.1; never copy by hand). The native `jni/` folder is not copied.
2. One patch (`0001-session-without-local-subprocess.patch`): delete `JNI.java` and turn
   `TerminalSession` into an **abstract**, transport-agnostic class. It keeps its name and every
   method `TerminalView` uses, so **terminal-view needs no patch at all**. Subclasses implement
   `write(byte[],int,int)`, `isRunning()`, `finishIfRunning()` and
   `onSizeChanged(cols, rows, cellW, cellH)`, and feed remote output with
   `appendToEmulator(bytes, len)` on the main thread. The pid, cwd, exit-status and JNI pieces are
   removed.

(The original plan of a `TerminalSessionBase` plus a `TerminalView` patch was dropped in M4: keeping
the class name meant fewer and smaller patches.)

Pinned upstream: **v0.118.3** (`5b657c6`). The module namespace is `com.termux.view`, because the
view code imports `com.termux.view.R`. Upstream's 145 emulator unit tests run as
`:terminal:testDebugUnitTest`.

`:terminal` is the **only** place Java sources are allowed.

### 6.2.1 Maintaining the vendored code (pristine upstream + patch series)

Goal: an upstream update is a mechanical, reviewable operation, and "what did we change
in Termux?" is always answered by reading `terminal/patches/`.

Layout:

```
terminal/
├── UPSTREAM.md        Upstream repo URL, pinned tag + full commit SHA, import date,
│                      list of upstream paths copied, license (Apache-2.0) note
├── UPSTREAM-LICENSE.md  Upstream LICENSE.md verbatim (states terminal-* are Apache-2.0;
│                      upstream ships no separate LICENSE/NOTICE in those folders). Never delete
├── patches/           Our changes, numbered and applied in order, one concern per patch:
│   └── 0001-session-without-local-subprocess.patch
├── build.gradle.kts   Ours (not upstream). Uses the project's compile settings (Java 21)
└── src/               GENERATED: upstream sources at the pinned tag + patches applied.
                       Committed to git, but never edited directly (see rules below)
scripts/update-terminal.sh <tag>
```

`scripts/update-terminal.sh` (implemented in M4) has three subcommands:

- `apply <tag>`: shallow-clones upstream at `<tag>` into a temp dir, replaces `terminal/src/`
  with the vendored paths (emulator + view `src/main/java`, view `res`, emulator `src/test/java`),
  refreshes `UPSTREAM-LICENSE.md`, stages the pristine tree, and applies `patches/*.patch` in order
  with `git apply --3way` (it stops at the first failure and names the patch). It then rewrites
  `UPSTREAM.md` (tag, SHA, date, patch list) and leaves `terminal/` **staged** for review.
- `check`: re-applies the pinned tag and fails if `terminal/src` differs from `HEAD`. This is
  how a session (or CI) proves nobody hand-edited `src/`. Run it after committing.
- `diff`: prints pristine (pinned tag) → current `terminal/src` as one patch. Use it to
  regenerate a patch after resolving conflicts or changing our edit
  (`scripts/update-terminal.sh diff > terminal/patches/0001-….patch`; with more than one patch,
  split the output per concern).

**Updating to a new upstream version:**

1. Check what changed upstream in `terminal-emulator/` and `terminal-view/` since the pinned
   commit (`git log <old>..<new> -- terminal-emulator terminal-view`). Termux releases can
   be watched on GitHub ("Watch → Custom → Releases"). Security or crash fixes in the
   emulator parser are the main reason to update; there's no need to chase every release.
2. Run `scripts/update-terminal.sh <new-tag>`.
3. If every patch applies: review the upstream diff, run unit tests, smoke-test on a device
   (vim, htop, tmux, resizing, Unicode/emoji, a large `cat`), then commit as
   `Update Termux terminal to <tag>`, with the upstream changes summarized in the message.
4. If a patch conflicts: resolve the conflict markers in `terminal/src/`, then **regenerate
   that patch** from the resolved tree, so the next update starts clean. Re-run the script
   with the same tag to confirm it now applies cleanly and produces no diff.

**Changing our patches** (e.g. `TerminalView` needs a new hook):

1. Make the edit in `terminal/src/`.
2. Fold it into the relevant patch, or add a new numbered patch with one concern. Regenerate
   the patch as a diff between pristine upstream and the edited tree.
3. Re-run the script with the pinned tag; it must reproduce `src/` exactly.

**Rules:**

- Never reformat, re-lint, rename or "clean up" vendored code; every unnecessary hunk makes
  future patches conflict. Keep patches as small as possible.
- Anything that doesn't strictly need to touch Termux classes belongs in `:app`
  (`TerminalSessionController`, extra-keys, clipboard, Compose wrapper), not in a patch.
- Don't migrate vendored Java to Kotlin.
- Keep `LICENSE`/`NOTICE` and `UPSTREAM.md` current on every update.
- Rejected alternatives: a git vendor branch (our changes would be spread across merge
  history instead of named patches), and a separate published fork (a second repo and a
  release pipeline, too heavy for about three patches).

### 6.3 `TerminalSessionController` (in `:app`, `session/`)

Extends the (patched, abstract) `TerminalSession` for one SSH session.

```
 remote ──bytes──► JSch ChannelShell.inputStream
                      │  (reader thread, blocking read, 8 KiB buffer)
                      ▼
                 mainHandler.post { emulator.append(buf, n); notifyScreenUpdate() }
                      │
                      ▼
                 TerminalView.onScreenUpdated() → invalidate()

 keypress ──► TerminalView → controller.write(bytes)
                      │
                      ▼
                 outgoing Channel<ByteArray> (unbounded)
                      │  (writer coroutine on Dispatchers.IO)
                      ▼
                 ChannelShell.outputStream.write + flush
```

Threading rules:

- `TerminalEmulator` is **not thread-safe**. Only the main thread may call `append`,
  `resize` or read the screen. The reader thread posts to the main looper.
- Back-pressure: if a post is still pending, the reader coalesces into one buffer (cap
  e.g. 64 KiB) instead of flooding the message queue. This keeps `cat bigfile` from
  freezing the UI.
- Writes never block the main thread; they go through the outgoing channel.
- Resize: `TerminalView` computes cols/rows → controller calls `emulator.resize` (main)
  and `SshSession.resizePty(cols, rows, widthPx, heightPx)` (IO). Debounce ~100 ms.
- Emulator `TerminalOutput` callbacks (`write` for terminal replies such as DSR responses,
  `onBell`, `titleChanged`, `onCopyTextToClipboard`, `onPasteTextFromClipboard`) are
  handled by the controller; clipboard goes through `ClipboardManager`.

### 6.4 Compose integration

`TerminalScreen` hosts `TerminalView` through `AndroidView`. The `TerminalView` instance
is created per screen, then `attachSession(controller)` is called; the controller (and
its emulator and scrollback) lives in `SessionManager`, so rotating the screen or leaving
and coming back re-attaches without losing state. An `ExtraKeysRow` composable sits above
the IME and injects key events through the controller's key handling (with sticky Ctrl/Alt).

Terminal type sent to the server: `xterm-256color`. Charset: UTF-8 only.

**Colors.** The terminal always uses Termux's default dark palette (light text on black),
whatever the app theme; there is no light terminal scheme. Termux's renderer paints only
cells whose background differs from the palette default, so `TerminalPane` sets the
`TerminalView` background to the emulator's current default background
(`mColors.mCurrentColors[COLOR_INDEX_BACKGROUND]`), and updates it in `onColorsChanged`
when the server changes the palette (OSC 4/10/11). Without that, the Compose surface
shows through and colors meant for a dark terminal become unreadable on the light theme.
The top bar and `ExtraKeysRow` follow the app theme.

---

## 7. SSH layer

### 7.1 Library

`com.github.mwiede:jsch` (a maintained JSch fork): pure Java, small, supports modern
algorithms (curve25519, ed25519, chacha20-poly1305, aes-gcm, rsa-sha2-256/512).

**Ed25519 / X25519 on Android (resolved in M2 by inspecting the JSch 2.28.9 jar):** JSch is a
multi-release jar. Its working JCE EdDSA/XDH classes live under `META-INF/versions/15` and `/11`,
which Android's build tools ignore. The base `com.jcraft.jsch.jce.KeyPairGenEdDSA`/`XDH` classes
are stubs that throw `UnsupportedOperationException`. On Android, JSch's `JavaVersion.getVersion()`
returns 8, so JSch maps `keypairgen.eddsa`, `ssh-ed25519` and `xdh` to its `com.jcraft.jsch.bc.*`
classes. Therefore **`org.bouncycastle:bcprov-jdk18on` is a required dependency.** No JSch
config is needed. JVM unit tests run on JDK 21 and use the JCE classes instead, so they don't
cover the Bouncy Castle path. `JschAndroidCryptoTest` (instrumented) does, but it hasn't run yet:
there's no device (see §4.1). R8 keeps only the BC classes that JSch references.

### 7.2 Interfaces (`ssh/SshClient.kt`)

```kotlin
interface SshClient {
  /** Connects, verifies host key, authenticates, opens a PTY shell. Suspends; IO-bound. */
  suspend fun connect(request: ConnectRequest): SshSession
}

data class ConnectRequest(
  val host: HostProfile,
  val credentials: Credentials,
  val pty: PtySpec,                  // term = "xterm-256color", cols, rows, widthPx, heightPx
  val connectTimeout: Duration = 15.seconds,
  val keepAliveInterval: Duration = 30.seconds,
  val keepAliveMaxMissed: Int = 3,
  val log: ConnectionLog = ConnectionLog(),  // §9.1
)

sealed interface Credentials {
  class Password(val value: CharArray) : Credentials           // zeroed by caller after connect
  class PrivateKey(val keyId: String, val decrypted: ByteArray, val passphrase: CharArray?) : Credentials
}

interface SshSession : AutoCloseable {
  val state: StateFlow<SessionState>   // Connecting, Connected, Disconnected(reason)
  val input: InputStream               // remote → local (consumed by the controller's reader thread)
  suspend fun write(data: ByteArray)
  suspend fun resizePty(cols: Int, rows: Int, widthPx: Int, heightPx: Int)
  override fun close()
}
```

`SshSession` exposes a blocking `InputStream` rather than a `Flow<ByteArray>` because
the terminal read loop is a dedicated thread (§6.3); this avoids per-chunk allocation and
coroutine overhead. (The scaffold currently uses `Flow<ByteArray>`; switch when implementing.)

### 7.3 `JschSshClient.connect` sequence

1. `withContext(Dispatchers.IO)`.
2. `JSch()`; set `HostKeyRepository` to our `HostKeyVerifier` adapter (§8.3) and
   `StrictHostKeyChecking=yes`, the strictest mode, so JSch never prompts on its own. The verifier
   asks the user about unknown keys inside `check()` and returns `OK` only after acceptance.
   **Never** set `StrictHostKeyChecking=no`.
3. Create the session: `jsch.getSession(user, host, port)`. Config:
   - `PreferredAuthentications`: `publickey,keyboard-interactive,password` (ordered by
     what the profile has).
   - Algorithm lists (constants in `JschSshClient`): KEX prefers the post-quantum hybrids
     `mlkem768x25519-sha256` / `sntrup761x25519-sha512`, then `curve25519-sha256`, ECDH and DH
     group14/16/18 with SHA-2. Host keys and pubkey signatures: `ssh-ed25519`, ECDSA, `rsa-sha2-512/256`.
     Ciphers: `chacha20-poly1305@openssh.com`, AES-GCM, AES-CTR. MACs: SHA-2 (ETM first). No SHA-1
     anywhere (`ssh-rsa` signatures, group1/group14-sha1), no compression, no `none` auth.
   - `setServerAliveInterval(30s)`, `setServerAliveCountMax(3)`.
4. Add credentials: password via `Session.setPassword(byte[])`, encoded straight from the
   `CharArray` and zeroed after `connect` (no `String`). A single hidden "password" keyboard-interactive
   prompt is answered with the same bytes; JSch converts that one answer to a `String`, which can't be
   zeroed (accepted). Keys go through
   `jsch.addIdentity(name, privateKeyBytes, publicKeyBytes, passphraseBytes)`, with the
   byte arrays zeroed afterwards.
5. `session.connect(timeoutMs)`. Map exceptions to `SshException` (§9).
6. Open a `ChannelShell`: `setPtyType("xterm-256color", cols, rows, wPx, hPx)`,
   `setAgentForwarding(false)`, `connect()`.
7. Return a `JschSession` wrapping session + channel; launch a watcher that flips `state`
   to `Disconnected` when the channel reaches EOF or the session drops.

`keyboard-interactive` prompts (OTP, 2FA) go through the same suspending UI-prompt bridge
used for host keys (§8.3), as `PromptRequest.KeyboardInteractive`.

---

## 8. Security design

### 8.1 Threat model (summary)

| Threat | Mitigation |
|---|---|
| Device theft / other app reads files | Private keys and saved passwords encrypted with Keystore-wrapped AES key; app-private storage only; `allowBackup=false` |
| Someone with the unlocked phone | Accepted risk: a saved password connects with one tap, no biometric gate (user decision, §15). Saving is opt-in per host and can be cleared in HostEdit |
| MITM on first or later connection | TOFU known-hosts; mismatch is a hard, scary block (no "connect anyway" button in v1, only "remove old key" from host details) |
| Secrets in logs / crash reports | No logging of hostnames+usernames at INFO, never of passwords/keys; no third-party crash SDK |
| Weak algorithms | Algorithm allow-list in §7.3 |
| Shoulder surfing / screenshots | Password fields use `KeyboardType.Password`; optional `FLAG_SECURE` setting on terminal |
| Clipboard leakage | Copied private keys are never placed on the clipboard; only public keys are copyable |

### 8.2 Key storage (`security/KeyVault`)

SSH private keys are created and used **in software** (JSch must sign with raw key
material), so Keystore cannot hold the SSH key itself. Instead:

- A single AES-256-GCM **wrapping key** lives in Android Keystore under alias
  `lightssh_key_vault_v1`, created with `KeyGenParameterSpec` (`PURPOSE_ENCRYPT|DECRYPT`,
  `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, `setIsStrongBoxBacked(true)` with fallback
  to TEE on `StrongBoxUnavailableException`).
- Each private key is stored in OpenSSH format, encrypted with that wrapping key, at
  `filesDir/keys/<keyId>.bin` as `[version:1][iv:12][ciphertext+tag]`.
- Room `keys` table stores **metadata only**: id, name, type, bits, public key (OpenSSH
  one-line), SHA-256 fingerprint, createdAt, hasPassphrase.
- Decryption happens right before `addIdentity` and the plaintext `ByteArray` is zeroed
  immediately afterwards.
- Optional v1.x: per-key "require biometric" using a second Keystore key with
  `setUserAuthenticationRequired(true)` + `BiometricPrompt`. Design `KeyVault` so a key
  can name which wrapping key it uses (`wrapAlias` column).

Key generation: Ed25519 (default) and RSA 3072/4096. Import: OpenSSH (`-----BEGIN OPENSSH
PRIVATE KEY-----`), PEM PKCS#1/PKCS#8, with or without passphrase. On import, if the key
has a passphrase, ask whether to keep it (prompt per connect) or strip it (rely on Keystore
wrapping only).

### 8.2.1 Saved passwords (`security/PasswordStore`)

Opt-in per host. The password is UTF-8 encoded straight from the `CharArray`, encrypted with
the same `KeyVault` wrapping key as private keys (`lightssh_key_vault_v1`; no
user-authentication requirement) and written to `filesDir/passwords/<hostId>.bin` in the
same `[version][iv][ciphertext+tag]` format. Room holds nothing about it: the file
existing means "saved". Every intermediate byte/char buffer is zeroed.

- **Saving:** the connect dialog has a "Remember password" checkbox. `SessionManager`
  saves the typed password **only after the server accepts it**, so typos are never
  stored. HostEdit has a password field (empty keeps the current one) and "Clear saved
  password". Switching a host to key auth, or deleting the host, deletes its password.
- **Using:** `SessionManager.open/reconnect(host, password = null)` loads the saved one.
  With nothing saved, the connect dialog is shown first; if none is available anyway the
  connect fails with `AuthFailed` and the terminal screen asks.
- **Rejected:** if the server rejects a *saved* password, it is deleted and the session
  ends with `AuthFailed(savedPasswordForgotten = true)`; the terminal screen opens the
  password dialog with "Remember" pre-ticked. A rejected *typed* password leaves a saved one alone.
- A password that can no longer be decrypted (Keystore key gone) is deleted and treated
  as not saved.

### 8.3 Host-key verification and UI prompts

`HostKeyVerifier` implements JSch `HostKeyRepository`:

- `check(host, key)` looks up `known_hosts` by `(hostname, port)` (with `[host]:port`
  normalization like OpenSSH), then returns `OK`, `NOT_INCLUDED` or `CHANGED`.
- `NOT_INCLUDED` → suspend on `UserPrompter.ask(PromptRequest.UnknownHostKey(host,
  keyType, sha256Fingerprint))`. On accept, store it; on reject, abort with
  `SshException.HostKeyRejected`.
- `CHANGED` → abort with `SshException.HostKeyChanged(expected, actual)`. The UI shows a
  blocking warning with both fingerprints.

`UserPrompter` bridges the IO thread to the UI:

```kotlin
class UserPrompter {
  private val _pending = MutableStateFlow<PendingPrompt?>(null)
  val pending: StateFlow<PendingPrompt?> = _pending
  suspend fun ask(req: PromptRequest): PromptResponse  // sets pending, awaits a CompletableDeferred
  fun respond(id: Long, response: PromptResponse)
}
```

Because JSch calls `check` on a blocking thread, the adapter uses `runBlocking` on the
JSch connect thread (already off the main thread). It never runs on main. A prompt that
gets no answer within 60 s is treated as a rejection. The `TerminalScreen` (or a global
dialog host in `MainActivity`) collects `pending` and shows `HostKeyPromptDialog` /
`SecretDialog`. If the app is in the background, the service notification shows
"Action required" and tapping it opens the prompt.

Fingerprints are displayed exactly like OpenSSH: `SHA256:<base64 without padding>`.

### 8.4 Manifest and platform hardening

- `android:allowBackup="false"` plus `dataExtractionRules` excluding everything.
- No `android:usesCleartextTraffic` concerns (SSH is not HTTP), but keep the default
  network security config.
- Release builds: R8 on (`isMinifyEnabled = true`, `isShrinkResources = true`), with the JSch
  keep rules in `app/proguard-rules.pro`. Bouncy Castle and Termux are renamed freely (neither
  uses reflection; re-check when upgrading them).
- Release signing: `app/build.gradle.kts` reads the keystore path, passwords and alias from the
  gitignored `keystore.properties` in the repo root, or else from `LIGHTSSH_KEYSTORE`,
  `LIGHTSSH_KEYSTORE_PASSWORD`, `LIGHTSSH_KEY_ALIAS`, `LIGHTSSH_KEY_PASSWORD`. If any is missing,
  `checkReleaseSigning` fails `packageRelease` and `signReleaseBundle`, so no unsigned release
  APK/AAB is ever produced. v1 signing is off (minSdk 36); APKs carry a v3 signature. The AAB
  (`bundleRelease`) is the Play artifact; its key is the Play App Signing upload key.
- Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_LOCAL_NETWORK` (§8.5),
  `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` (§10.2), `POST_NOTIFICATIONS`.

### 8.5 Local network access (Android 17)

With targetSdk 37, Android 17 blocks traffic to local network addresses unless the user grants
the runtime permission `ACCESS_LOCAL_NETWORK` (permission group "Nearby devices"). Blocked TCP
connects are dropped silently and **time out**. Android 16 has no such permission and doesn't
restrict the app (unless the developer compat flag `RESTRICT_LOCAL_NETWORK` is on), so
everything below is skipped there (`LocalNetworkPermission.applies`, API ≥ 37). Found on a
Samsung Galaxy A35: connections to `192.168.1.11` timed out with no host-key prompt.

- **Local host** (`ssh/LocalNetwork.isLocalHost`): an mDNS `.local` name, or a name/IP whose first
  resolved address (what JSch connects to) is private (RFC 1918), link-local or IPv6 unique-local.
  Loopback and CGNAT are not treated as local. The lookup is blocking, so it runs on IO.
- **Before connecting** (`ui/common/LocalNetworkGate`, used by the host list's connect flow and the
  terminal's Reconnect): if the host is local and the permission is missing, a dialog explains
  why, then the system prompt appears; the connect proceeds whatever the answer. It runs before
  the password and notification prompts so system dialogs don't collide. Cancel aborts.
- **Fail fast:** `JschSshClient` takes a `localNetworkAllowed` check (wired to
  `LocalNetworkPermission.isGranted`). For a local host without the permission it throws
  `SshException.LocalNetworkBlocked` right away, not after the 15 s timeout.
- **Recovery:** the error banner says what's wrong; Reconnect asks again, and **App settings**
  opens the app's system settings for when Android no longer shows the prompt ("Don't allow" twice).

---

## 9. Error model

```kotlin
sealed class SshException(message: String, cause: Throwable? = null) : Exception(message, cause) {
  class UnknownHost(val host: String, cause: Throwable) : SshException(...)
  class ConnectionRefused(cause: Throwable) : SshException(...)
  class Timeout(cause: Throwable) : SshException(...)
  class NetworkUnavailable : SshException(...)
  class LocalNetworkBlocked(val host: String) : SshException(...)   // §8.5
  class HostKeyRejected : SshException(...)
  class HostKeyChanged(val expectedFp: String, val actualFp: String) : SshException(...)
  class AuthFailed(val savedPasswordForgotten: Boolean = false) : SshException(...)  // §8.2.1
  class KeyDecryptFailed(cause: Throwable) : SshException(...)   // bad passphrase / Keystore invalidated
  class ProtocolError(cause: Throwable) : SshException(...)
  class Disconnected(val reason: String?) : SshException(...)
}
```

- `JschSshClient` is the **only** place that catches `JSchException` and maps it by
  message/cause (e.g. `UnknownHostException`, `ConnectException`, `SocketTimeoutException`,
  "Auth fail").
- UI maps each subtype to a string resource. Raw exception messages are never shown as the
  primary text.
- `KeyPermanentlyInvalidatedException` from Keystore → `KeyDecryptFailed`, and the key is
  marked unusable with a "re-import required" message.

### 9.1 Connection log

The one-line error text can't explain *why* a connection failed (for example, a silent
timeout), so every session has a `ConnectionLog`, much like `ssh -v`:

- **Owner:** `SessionManager` creates one per session, keeps it across reconnects and drops it
  on `close`. It lives in memory only, capped at 500 lines, and is never persisted.
- **Content:** `SessionManager` logs auth method (never the secret), connect/reconnect,
  "Connected", user disconnect, network loss, and every failure with its full cause chain
  (`ConnectionLog.failure`). `JschSshClient` logs the target and timeout, and forwards JSch's own
  INFO/WARN/ERROR messages (kex, algorithms, auth methods) through a per-instance JSch `Logger`.
  `HostKeyVerifier` logs the server key fingerprint and the trust decision. A connect refused for
  lack of local network access (§8.5) is logged with the reason.
- **Where it shows:** a log icon in the terminal top bar and a "Connection log" button on the
  error banner open `ConnectionLogDialog`, with Copy. Every line also goes to the app log (§9.2)
  with the host label as its source.
- **Rules:** never log passwords, passphrases, key material or terminal output. Hostnames,
  usernames and fingerprints are allowed. Log text is diagnostic English (like JSch's own
  messages) and isn't localized. Our exceptions are described by message, because R8 renames
  their classes.

### 9.2 App log and last crash

- **`AppLog`** (`logging/`) is the one logger: each call goes to logcat (tag `LightSSH`,
  `[source] message`) and to `AppLog.buffer`, a process-wide `AppLogBuffer` (newest 2,000
  entries, in memory only). It is a global object, like logcat, so any class can log without DI
  plumbing. DEBUG is dropped in release; INFO and above are kept.
- **Sources:** `app` (start-up line with app version/build type, Android version/API, device
  maker/model), `network` (default network transport changes, loss), `service` (foreground
  service start failure/stop), `keys` (generate/import/delete with name, type and fingerprint),
  `hosts` (load errors), and each session's connection log (§9.1) under its host label.
- **Log screen** (`ui/log/`, nav key `AppLogs`, log icon before the key icon on the host list):
  All / Warnings & errors filter, follows new lines while scrolled to the end, Share (plain text
  through the share sheet), Copy and Clear. Exported text = crash report (if any) + shown lines.
- **Last crash:** `CrashStore.install()` (first thing in `AppContainer.start`) chains an
  uncaught-exception handler that synchronously writes `files/last_crash.txt` (time, thread, app
  info, stack trace, last 50 app log lines) and then calls the previous handler, so the system
  still reports the crash. The next run loads it; the Log screen shows it as "The previous run
  crashed" until Dismiss deletes the file. Only the last crash is kept.
- **Privacy:** app log lines and the crash file may name hosts, users and fingerprints, never
  secrets (same rules as §9.1). The crash file is app-private and excluded from backup
  (`allowBackup=false`).

---

## 10. Session lifecycle and background execution

### 10.1 `SessionManager`

Process-scoped (lives in `AppContainer`). Responsibilities:

- `suspend fun open(host: HostProfile, password: CharArray?, remember: Boolean = false): String`
  returns the id immediately; the connection proceeds in `appScope`. For password hosts a null
  `password` means "use the saved one"; `remember` saves a typed one after a successful login
  (§8.2.1). `reconnect(id, password, remember)` works the same way. For key hosts it decrypts the key itself and asks for the
  passphrase through `UserPrompter` when the key kept one.
- `val sessions: StateFlow<List<SessionInfo>>` (id, hostLabel, state, title, startedAt)
- `fun controller(id: SessionId): TerminalSessionController?`
- `fun close(id: SessionId)`, `fun closeAll()`
- Starts `SshConnectionService` through a `ForegroundKeeper` interface (JVM-testable) when a session
  opens, and stops it when nothing is connecting or connected. The service also stops itself by
  observing `sessions`.

`SessionState`: `Connecting → Connected → Disconnected(reason: SshException?)`. A
disconnected session stays in the list (scrollback still readable) until the user dismisses
it or presses **Reconnect**, which reopens the SSH session using the same host profile
(prompting for the password again if needed) and attaches it to the **same** emulator.

### 10.2 `SshConnectionService`

- Foreground service, `android:foregroundServiceType="specialUse"` with
  `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
  android:value="Maintains user-initiated interactive SSH terminal sessions"/>`.
  Do **not** use `dataSync` (it's time-limited on recent Android versions). Re-check the
  Android 17 FGS rules before release.
- Permissions: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`,
  `POST_NOTIFICATIONS` (requested at first connect; the service still runs if denied, but
  the notification is hidden).
- Started with `startForegroundService` from `SessionManager.open` while the app is in the
  foreground (the user just tapped connect), which satisfies background-start restrictions.
- Ongoing notification: "N active sessions", tap → `MainActivity` (session list), action
  "Disconnect all".
- The service holds **no** session logic; it only keeps the process at foreground
  priority. All state is in `SessionManager`.
- Optional `WifiManager.WifiLock` is **not** used in v1; SSH keep-alives suffice.

### 10.3 Network changes

`SessionManager` registers a `ConnectivityManager.NetworkCallback`. On `onLost` for the
network a session was on, the session is marked `Disconnected(NetworkUnavailable)` without
waiting for keep-alive timeouts. There's no automatic reconnect in v1 (a reconnect would
need to re-prompt for passwords); the UI offers one-tap **Reconnect**.

### 10.4 Process death

If the process is killed, all sessions are lost (TCP connections can't survive). On cold
start, nothing is restored except the host list. This is expected and documented to users.

---

## 11. Persistence

### 11.1 Room (`LightSshDatabase`, version 1)

Room needs **KSP**; add the `com.google.devtools.ksp` plugin, with its version matched to
the Kotlin version in `gradle/libs.versions.toml`. Export the schema to `app/schemas/` and
commit it. Every schema change needs a `Migration` plus a migration test. Destructive
migration is never allowed.

```
hosts
  id TEXT PK (UUID)          label TEXT NOT NULL        hostname TEXT NOT NULL
  port INT NOT NULL DEFAULT 22                          username TEXT NOT NULL
  auth_type TEXT NOT NULL ('password' | 'key')          key_id TEXT NULL → keys.id (ON DELETE SET NULL)
  sort_order INT NOT NULL    created_at INT             last_connected_at INT NULL
  color_tag TEXT NULL

known_hosts
  id INTEGER PK AUTOINCREMENT
  host_pattern TEXT NOT NULL      -- "example.com" or "[example.com]:2222" (OpenSSH form)
  key_type TEXT NOT NULL          -- "ssh-ed25519", "ecdsa-sha2-nistp256", "rsa-sha2-512", ...
  public_key BLOB NOT NULL        -- raw SSH wire-format key blob
  fingerprint_sha256 TEXT NOT NULL
  added_at INT NOT NULL
  UNIQUE(host_pattern, key_type)

keys
  id TEXT PK (UUID)          name TEXT NOT NULL         type TEXT NOT NULL ('ed25519'|'rsa'|'ecdsa')
  bits INT NULL              public_key_openssh TEXT NOT NULL
  fingerprint_sha256 TEXT NOT NULL                      has_passphrase INT NOT NULL
  wrap_alias TEXT NOT NULL   created_at INT NOT NULL
```

Repositories expose `Flow` for observation and `suspend` functions for writes. Entities
never leave the `data/` package; repositories map them to `model/` types.

### 11.2 DataStore (settings only)

`androidx.datastore:datastore-preferences` for UI settings: font size,
keep-screen-on, `FLAG_SECURE`, extra-keys layout, scrollback lines (default 5,000).

### 11.3 Dependency register

| Dependency | Reason | Status |
|---|---|---|
| Compose BOM, Material 3, Activity, Lifecycle | UI | in scaffold |
| Navigation 3 (`navigation3-runtime/ui`, `lifecycle-viewmodel-navigation3`) | Navigation | in scaffold |
| kotlinx-serialization (plugin) | `@Serializable` NavKeys | in scaffold |
| `com.github.mwiede:jsch` 2.28.9 | SSH-2 protocol | in scaffold |
| Room 2.8.5 (+ KSP 2.3.15, `androidx.room` Gradle plugin for schema export) | hosts, known_hosts, keys metadata | added (M1) |
| DataStore Preferences 1.3.0 | settings | added (M1) |
| `androidx.biometric` | optional biometric key unlock | v1.x, only if implemented |
| Bouncy Castle `bcprov-jdk18on` 1.87 | Ed25519 + X25519 for JSch on Android (§7.1) | added (M2) |
| Termux terminal-emulator / terminal-view | vendored into `:terminal`, not a Maven dep | to add |

Anything not in this table needs a justification added here before it goes in.

---

## 12. UI and navigation

Navigation 3 keys (`NavigationKeys.kt`):

```kotlin
@Serializable data object HostList : NavKey
@Serializable data class HostEdit(val hostId: String?) : NavKey      // null = new
@Serializable data class Terminal(val sessionId: String) : NavKey
@Serializable data object KeyList : NavKey
@Serializable data class KeyDetail(val keyId: String) : NavKey
@Serializable data object Settings : NavKey
@Serializable data object AppLogs : NavKey                          // §9.2
```

Screens:

| Screen | Contents |
|---|---|
| HostList (start) | Active sessions section (from `SessionManager.sessions`) + saved hosts; FAB "Add host"; tap host → connect flow; long-press → edit/delete |
| HostEdit | label, hostname, port, username, auth method (password + optional saved password, "Clear saved password" / pick key); validation inline |
| Terminal | `TerminalView` + `ExtraKeysRow`; top bar with session title, session switcher, disconnect/reconnect |
| KeyList | keys with type + fingerprint; FAB "Generate" / "Import" |
| KeyDetail | public key (copy/share), fingerprint, rename, delete (with "used by N hosts" warning) |
| Settings | DataStore-backed preferences |
| AppLogs | App log with filter, Share/Copy/Clear; previous run's crash report (§9.2) |

Connect flow: tap host → if it's a local network host without local network access, the
explanation + system permission prompt (§8.5) → if password auth and no saved password,
`PasswordDialog` (with "Remember password") → `SessionManager.open`
→ navigate to `Terminal(sessionId)` immediately, showing a "Connecting…" overlay → host-key
prompt (if any) appears over the terminal → connected or an error banner with Retry.

ViewModels expose a single `StateFlow<UiState>` (sealed or data class) plus intent
methods. They never hold `Context`, `View` or JSch objects.

---

## 13. Testing strategy

| Layer | Test type | Location | Notes |
|---|---|---|---|
| model, Fingerprints, KeyImporter parsing | JVM unit | `app/src/test` | Pure Kotlin, fast |
| ViewModels | JVM unit with fake repos + `kotlinx-coroutines-test` | `app/src/test` | Use `StandardTestDispatcher`, `Dispatchers.setMain` |
| HostKeyVerifier logic | JVM unit with fake `KnownHostRepository` and prompter | `app/src/test` | Cover OK / new / changed / timeout |
| Room DAOs + migrations | Instrumented | `app/src/androidTest` | `MigrationTestHelper` |
| KeyVault (Keystore) | Instrumented | `app/src/androidTest` | Keystore isn't available on the JVM |
| JschSshClient end-to-end | Instrumented, against a test sshd | `app/src/androidTest` | sshd on the host reached via `10.0.2.2` from the emulator; test is skipped unless `-Pe2e=true` |
| Compose screens | Instrumented Compose tests | `app/src/androidTest` | Test the stateless `Screen(uiState, …)` overloads |
| `:terminal` patches | JVM unit | `terminal/src/test` | Keep upstream's emulator tests running |

Commands:

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:minifyReleaseWithR8   # verifies R8 rules (no keystore needed)
```

---

## 14. Conventions for contributors (and Claude Code sessions)

- **Read this file first.** Before structural work, check the relevant section; update it in
  the same change if a decision changes. Record notable decisions in §15.
- Kotlin style: `kotlin.code.style=official`, 2-space indent (match existing files).
- Every Composable screen has two overloads: a stateful one that takes the ViewModel, and a
  stateless `internal` one that takes `UiState` + lambdas (for previews and tests).
- Strings go in `res/values/strings.xml`; no hard-coded user-visible text.
- No `!!` in production code. No `GlobalScope`. Use `appScope` or `viewModelScope`.
- Zero secrets after use: `CharArray.fill('\u0000')`, `ByteArray.fill(0)`.
- Logging: only through `logging/AppLog` (logcat + the in-app log). DEBUG is a no-op in release;
  INFO and above stay so problems can be diagnosed on users' devices (§9.1, §9.2). Never log
  secrets, key material or full terminal output.
- Package moves: verify the file count before and after; untracked files are not protected by git.
- When adding a dependency, put it in `gradle/libs.versions.toml` and §11.3.

---

## 15. Decision log

| Date | Decision | Alternatives considered |
|---|---|---|
| 2026-12-12 | minSdk 36 / targetSdk 37 | Lower minSdk (wider reach) — not needed now |
| 2026-12-12 | JSch (mwiede fork) for SSH | sshj (heavier, more dependencies), Apache MINA SSHD (much heavier) |
| 2026-12-12 | Termux terminal libraries, vendored + patched | Own Compose emulator (too much effort), upstream via JitPack (tied to local subprocess) |
| 2026-12-12 | Foreground service (`specialUse`) for background sessions | Foreground-only sessions |
| 2026-12-12 | Manual DI via `AppContainer` + Room | Hilt + Room, DataStore-only |
| 2026-12-12 | v1 = shell + key management; forwarding & SFTP deferred | — |
| 2026-12-12 | Java 21 toolchain and bytecode target | 17 (made Gradle download a separate JDK; no benefit), 25 (newer, less tested in AGP/D8, no benefit). Termux targets Java 8, so its vendored code compiles under 21 |
| 2026-12-12 | Bouncy Castle required for JSch Ed25519/X25519 on Android | Ed25519-free v1 (rejected: Ed25519 is the default key type and curve25519 the preferred key exchange) |
| 2026-12-12 | Host keys: JSch `StrictHostKeyChecking=yes` + our `HostKeyVerifier` prompts inside `check()`; if only other key types are known for a host, treat it as CHANGED | `ask` mode (JSch would offer to replace changed keys via `promptYesNo`) |
| 2026-12-12 | Termux patch keeps the `TerminalSession` name (now abstract) instead of adding `TerminalSessionBase` | Base class + TerminalView patch (more patches, more conflicts) |
| 2026-12-12 | Vendored Termux kept as a pristine upstream copy + numbered patch series, regenerated by `scripts/update-terminal.sh` (§6.2.1) | git vendor branch, separately published fork |
| 2026-12-12 | Keys wrapped by a Keystore AES-GCM key, not stored in Keystore directly | Keystore-resident signing keys (JSch can't use them without custom signer work) |
| 2026-12-13 | Saved passwords per host: Keystore-encrypted (`PasswordStore`, same wrapping key as private keys), no biometric gate; saved only after a successful login; a rejected saved password is deleted and asked again | Biometric/screen-lock gate per use (safer, but a prompt on every connect + `androidx.biometric`), keeping a rejected password |
| 2026-12-14 | Release signing from gitignored `keystore.properties` or `LIGHTSSH_*` env vars; release packaging fails without them; APK + AAB (Play) from the same config | Unsigned fallback (rejected: an unsigned release could slip out), committing an encrypted keystore |
| 2026-12-15 | Per-session in-memory connection log (our steps + JSch INFO+ + failure cause chain), viewable and copyable in the terminal screen and mirrored to logcat in release (§9.1) | Logcat only (needs adb; users can't see it), a persisted log file (privacy, retention), JSch DEBUG output (too noisy) |
| 2026-12-15 | App-wide in-memory log (`AppLog` → logcat + `AppLogBuffer`) on a Log screen next to Keys; only the last crash is persisted, as a file shown on the next run (§9.2) | In-memory only (crashes invisible without adb), a persisted rotating log file (keeps host/user names on disk, more work), reading our own logcat via `logcat -d` (process exec, fragile on OEM builds) |
| 2026-12-15 | Android 17 local network: declare `ACCESS_LOCAL_NETWORK`, ask (explanation + system prompt) only when connecting to a local host, fail fast with `LocalNetworkBlocked` while it's missing, offer App settings (§8.5) | Asking at app start (unexplained prompt for users who never use LAN hosts), targetSdk 36 (only postpones it, and blocks Play updates later), NSD/system pickers (SSH hosts are typed addresses, not discovered services) |
| 2026-12-13 | Terminal is always dark (Termux default palette, view background follows the emulator's default background); no color-scheme setting | Light terminal scheme as a setting (declined by the user), following the app's light/dark theme (server colors assume a dark background) |

---

## 16. Open questions / risks

1. ~~Ed25519 support in JSch on Android~~ — resolved: Bouncy Castle required (§7.1); on-device confirmation pending.
2. **Termux vendoring effort** — size of the `TerminalView` ↔ `TerminalSession` patch (§6.2.1);
   timebox it, and if it becomes large, consider forking only `terminal-view`.
3. **Android 17 behavior changes** (FGS rules, background network) — re-verify §10 against
   the final Android 17 behavior-changes page before release.
4. ~~JSch password as `String`~~ — resolved: `setPassword(byte[])` (§7.3). Only keyboard-interactive answers still pass through `String`.
5. **IME handling** in `TerminalView` inside Compose (insets, `adjustResize`, hardware
   keyboards) — test on a physical device early.
6. ~~Android 17 local network protection~~ — resolved: `ACCESS_LOCAL_NETWORK` requested before
   connecting to a local host (§8.5). On-device confirmation (Galaxy A35) pending.
