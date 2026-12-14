# CLAUDE.md

Light SSH: a lightweight SSH client for Android, in Kotlin with Jetpack Compose.

## Read first

**[docs/DESIGN.md](docs/DESIGN.md) is the source of truth for architecture.** Read the
relevant section before any structural change. If a decision changes, update DESIGN.md
in the same change and add a row to its decision log (§15). Don't let code and the
design silently diverge.

Scope guard: v1 is the interactive shell + key management only. Do not start port
forwarding, SFTP or the other items in DESIGN.md §1.2 unless the user asks.

## Project facts

- Package / namespace / applicationId: `qbase.io.lightssh`
- compileSdk/targetSdk 37 (Android 17), minSdk 36 (Android 16): no SDK_INT checks for APIs ≤ 36
- JDK 21 toolchain and bytecode target (`jvmToolchain(21)`)
- AGP 9 with built-in Kotlin; versions in `gradle/libs.versions.toml`
- Sources: `app/src/main/kotlin/qbase/io/lightssh/` (Kotlin only; Java is allowed only in the
  vendored `:terminal` module, once it exists)

## Commands

```sh
./gradlew :app:assembleDebug              # build
./gradlew :app:testDebugUnitTest          # JVM unit tests
./gradlew :app:connectedDebugAndroidTest  # instrumented tests (needs device/emulator)
./gradlew :app:minifyReleaseWithR8        # checks R8/ProGuard rules (no keystore needed)
./gradlew :app:assembleRelease :app:bundleRelease   # signed APK + AAB; fail without release signing
./gradlew :terminal:testDebugUnitTest      # upstream Termux emulator tests
tools/test-sshd/run.sh && LIGHTSSH_E2E=1 ./gradlew :app:testDebugUnitTest   # E2E vs Docker sshd
scripts/update-terminal.sh check           # proves terminal/src has no hand edits
```

A successful build is not proof that the code is there: if sources go missing, the build can
still pass. After moving or renaming files, also check the file count.

## Rules

- Follow the conventions in DESIGN.md §14 (stateful + stateless screen overloads, no `!!`,
  no `GlobalScope`, strings in resources, 2-space indent).
- Never log passwords; persist them only through `PasswordStore` (Keystore-encrypted, DESIGN.md §8.2.1);
  zero `CharArray`/`ByteArray` secrets after use.
- Never hand-edit vendored Termux code in `terminal/src/`: change it only through
  `terminal/patches/` + `scripts/update-terminal.sh`, as DESIGN.md §6.2.1 describes.
- Never commit `keystore.properties`, keystores or signing passwords; never add an unsigned
  release fallback (DESIGN.md §8.4).
- Never disable host-key checking (`StrictHostKeyChecking=no` is forbidden).
- New dependencies go in `gradle/libs.versions.toml` **and** the register in DESIGN.md §11.3.
- Moving or renaming files: use plain `mv` (not `git mv -k`, which silently skips untracked
  files), and compare file counts before and after.
