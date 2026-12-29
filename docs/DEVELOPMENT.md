# AppOpsNext development guide

**English** | [简体中文](DEVELOPMENT.zh-CN.md) | [繁體中文](DEVELOPMENT.zh-TW.md) | [Русский](DEVELOPMENT.ru.md)

## Build from source

Use **JDK 17**, **Go 1.24+**, and the **Android SDK with platform 36** installed.
The repository includes the Gradle wrapper. Set `JAVA_HOME` to JDK 17 and point
`local.properties` (`sdk.dir`) or `ANDROID_HOME` to your SDK installation.

```shell
# Optional: set this if Go is not on PATH.
# export GO_EXECUTABLE="/absolute/path/to/go"

./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`.
Gradle also cross-compiles the bundled daemon for Android ARM64; a separate NDK
build is not required. Debug builds keep the screen awake while the app is in
the foreground and use a different signing identity from public releases.

Run the same checks as [Android CI](../.github/workflows/ci.yml):

```shell
(cd daemon && "${GO_EXECUTABLE:-go}" test ./...)
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
```

### Signed release builds

Public release signing material is excluded from Git. The configured release
build expects `.signing/appopsnext-release.keystore`, alias `appopsnext`, and
`APPOPSNEXT_STORE_PASSWORD` / `APPOPSNEXT_KEY_PASSWORD` in the environment:

```shell
./gradlew :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.
For your own distribution, supply your own keystore. Updating an existing
installation requires the same signing identity. Maintainer validation and
publishing steps are in the [release checklist](RELEASE.md).

## Code layout

Android packages live under `app/src/main/java/dev/izumi/appopsnext/`.

| Location | Responsibility |
| --- | --- |
| `presentation/` | Compose screens, ViewModels, and UI state. |
| `appops/` | Commands, parsers, scope handling, verified write transactions, and change records. |
| `privilege/`, `root/` | Working mode, the single entry point for privileged calls, and the libsu root services. |
| `nativebackend/`, `shizuku/` | Privileged connections, native pipes, and UserService fallback. |
| `apps/`, `settings/` | App discovery, metadata caching, and preferences. |
| `templates/`, `newapps/`, `batch/` | Template persistence, installation detection and the install watcher, resumable rule execution, and batch targets. |
| `guard/`, `backup/` | Experimental Setting guard, and export and import of the app's setup. |
| `history/` | System-history parsing, refresh scheduling, local snapshots, and the saved individual-record archive. |
| `diagnostics/` | Environment and connection reports. |
| `monitor/` | Experimental access monitor: watch registration over a forwarded binder call, per-point reporting settings, event filtering, notifications, and the event log. |
| `update/` | Release check against the GitHub API, version comparison, and download, verification and installation of the update APK. |
| [`daemon/`](../daemon/) at the repository root | Go daemon with an allowlisted command protocol. |

Further reading: [Architecture](ARCHITECTURE.md) ·
[Privileged backends](PRIVILEGED_BACKENDS.md) ·
[Device findings](DEVICE_FINDINGS.md) ·
[Release checklist](RELEASE.md).
