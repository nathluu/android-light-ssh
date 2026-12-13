# android-light-ssh

A lightweight SSH client for Android, written in Kotlin with Jetpack Compose.

## Targets

| Setting      | Value               |
|--------------|---------------------|
| compileSdk   | 37 (Android 17)     |
| targetSdk    | 37 (Android 17)     |
| minSdk       | 36 (Android 16)     |
| JDK          | 21 (toolchain)      |

## Build

```sh
./gradlew :app:assembleDebug       # build debug APK
./gradlew :app:testDebugUnitTest   # JVM unit tests
./gradlew :app:connectedDebugAndroidTest  # instrumented tests (device required)
```

## Layout

```
app/src/main/kotlin/qbase/io/lightssh/
├── MainActivity.kt          # single activity, Compose host
├── Navigation.kt            # Navigation 3 back stack
├── NavigationKeys.kt
├── model/HostProfile.kt     # saved connection target + auth method
├── data/HostRepository.kt   # host storage (in-memory for now)
├── ssh/SshClient.kt         # SSH abstraction (client, session, credentials)
├── ssh/JschSshClient.kt     # JSch-backed implementation (stub)
└── ui/                      # Compose screens and theme
```

SSH transport uses [JSch (mwiede fork)](https://github.com/mwiede/jsch), a small pure-Java library.
