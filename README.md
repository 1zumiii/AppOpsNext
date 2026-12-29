# AppOpsNext

**English** | [简体中文](README.zh-CN.md) | [Русский](README.ru.md)

AppOpsNext helps protect your privacy with finer control over app permissions,
access history, and live monitoring. It runs through
[Shizuku](https://shizuku.rikka.app/) without root, or directly with root, and
helps answer four questions:

- **Settings:** What have I allowed?
- **Activity:** Which apps are accessing what?
- **Outcomes:** Did the system allow or deny the access?
- **Listeners:** Which other processes are watching for permission changes?

[Download APK](https://github.com/1zumiii/AppOpsNext/releases/latest) ·
[Report an issue](https://github.com/1zumiii/AppOpsNext/issues) ·
[Build status](https://github.com/1zumiii/AppOpsNext/actions/workflows/ci.yml)

Official APKs are published **ONLY** on GitHub Releases. No guarantee is made for APKs from any third-party source.

## Preview

[![AppOpsNext interface preview in English](docs/Preview-en.png)](docs/Preview-en.png)

## Highlights

- **Permission controls.** Set AppOps such as camera, location, and clipboard
  per app, then read back each change to verify it. On MIUI and HyperOS, manage
  the private operations of the system.
- **Change marks and notifications.** See which settings AppOpsNext changed.
  When something else changes one of them, find it in the in-app notifications
  and restore or keep it.
- **Templates.** Apply saved rules to several apps, or automatically to new apps
  right after they are installed. Restore the earlier settings of an app when it
  is installed again.
- **History.** Filter by time and app, including counts of denied attempts. Save
  individual records on the device beyond Android's seven-day retention period.
- **Access monitoring (experimental).** Watch chosen app permissions, get reports
  of allowed and denied accesses, and review them in a log.
- **Permission change listeners (experimental).** See which processes are
  registered to watch for permission-setting changes.
- **Setting guard (experimental).** Get a notification when the system, a vendor
  policy, or another app changes a guarded setting, and optionally restore it,
  at once, after a delay, or after you leave the app.

## What you can do

| Area | Features |
| --- | --- |
| Applications | Browse apps, search names and packages, sort by name, install time, or update time, and choose whether to show system apps. On a device with several users, switch to another user such as a work profile or private space. Show only the apps that AppOpsNext changed, with the latest change first. Switch to By permission to see the mode of every app for one operation and change it there. |
| AppOps | Inspect package and UID modes, search operations by localized or system name, and verify changes by reading them back. A permission that still has the mode AppOpsNext set shows Changed by AppOpsNext. After something else changes the setting, restore the previous setting or keep the current one. On MIUI and HyperOS, the list includes the private operations that the device reports. The operations that the security center asks about can use the Ask mode. |
| In-app notifications | See the permissions whose current setting is different from the one AppOpsNext last set. Restore one item or all items, or keep the current setting. The page also shows new app rule results, Setting guard events and new versions. AppOpsNext compares the settings when it opens, when it returns to the foreground and when the records change. It does not compare while it is closed. |
| Templates and batches | Create reusable rules, reorder them, apply a template to multiple apps, or change several operations in one app. Multi-select lists offer Select all for the items shown. Batch confirmations list the target mode and the items to change. After a batch finishes, run its failed changes again. When Setting guard is on, a template batch can also guard the settings it applied. |
| Newly installed apps | Opt in to automatic template application and inspect saved per-rule results. With Apply right after install, a process kept in Shizuku or root watches for installs, so the template applies without opening AppOpsNext. A periodic background check handles anything missed. With Restore settings after reinstall, AppOpsNext keeps the change records of a removed app for 30 days and restores its settings when the app is installed again. |
| History | Explore permission distribution, app statistics, and timelines by day range and app; choose and reorder the operations you follow. A daily heatmap shows how accesses spread over the weeks. Optionally keep individual records past the seven days Android retains, and export them as CSV. |
| Settings and diagnostics | Switch between English, Simplified Chinese, Russian, or the system language. Choose a theme: follow system, light, or dark. Inspect connection status and diagnostic reports. When a newer release is available, a yellow dot appears next to the version on About AppOpsNext. |
| Backup and migration | Export templates, preferences, the access monitor selection, your own monitor templates, and Setting guard rules to a file. An import shows a preview of the changes and applies them only after you confirm. |
| Advanced features | Watch chosen operations for chosen apps, with per-point reporting intervals, outcome filters and off-screen-only reporting. Notification permission is required for alerts. A registry check reports confirmed or unconfirmed coverage. A monitor log keeps every reported access, allowed or refused, whatever the notification settings. A monitor template holds a set of permissions with their monitor settings, and you can apply it to several apps at one time. On MIUI and HyperOS, the monitor can try to watch the private permissions of the system, which is not verified. Setting guard checks guarded settings hourly or in real time, and each rule can restore its target mode automatically, after an optional delay or after you leave the app. Each rule has a limit on restore attempts in 24 hours, 3 by default, which you can change. Stop background work turns off the access monitor and stops the install watcher in one step. Also inspect a snapshot of processes registered for permission mode changes. |

## Install and get started

### Requirements

- **Android 15 or later** (API 35+). Android 13 and 14 (API 33 and 34) should
  work, but few devices have been tested.
- One of these, granted to AppOpsNext:
  - **Shizuku 13 or later**, or **Sui**, which serves the same API on rooted devices.
  - **Root** through a root manager such as Magisk or KernelSU.
- The bundled native backend targets **ARM64**. Other CPU architectures have
  not been verified.

Root is not required when Shizuku is started through ADB or wireless debugging.

1. Install and start [Shizuku](https://shizuku.rikka.app/). Skip this step on a
   rooted device that uses Sui or root mode.
2. Download the APK from the
   [latest release](https://github.com/1zumiii/AppOpsNext/releases/latest) and install it.
3. Open AppOpsNext and grant access when Shizuku or Sui prompts you.
4. Choose an app, select an operation, and review the confirmation before applying a change.

To use root without Shizuku, open **Settings → Connection**, set **Working mode**
to **Root**, and allow AppOpsNext in the root manager. The app restarts when the
mode changes. In root mode, AppOpsNext starts after a reboot by itself, and the
features that were turned on resume once root is granted again. Root mode has
not yet been tested on a rooted device.

Use **Templates** for reusable rules and **History** to review system records.
Automatic template application for newly installed apps is optional; configure
its rules before enabling it. Apply right after install needs Shizuku or root
to be available, and its process starts again when Shizuku restarts or the device
reboots in root mode. The first reconciliation establishes an existing-app
baseline; it does not retroactively apply the template to every installed app.

To update, open the new version from the in-app notifications or from About,
then download and install it there. The app checks the APK against the
SHA-256 published on GitHub and against its own signing certificate, then
installs it through Shizuku or root and reopens. When neither is available or
the install fails, the system installer opens instead. Installing the release
APK over the existing app by hand works too. Both keep the settings. If Shizuku stops after a reboot or authorization is revoked, restore
the connection before making new privileged reads or changes. Saved history
remains viewable without that connection.

### Tested environments

| Device | System | Validation |
| --- | --- | --- |
| ASUS AI2302 | Android 15 / API 35 | Primary development and physical-device test environment. |
| Xiaomi 24117RN76G | HyperOS 3 / Android 16 / API 36 | Independent user verification of the native backend, reads/writes, history, and camera enforcement. |
| realme RMX3370 | Android 16 / API 36 | Independent user verification that Ignore takes effect through the compatibility revocation flag. |
| Redmi K70 | HyperOS / Android 14 / API 34 | Independent user verification of the native backend, permission changes, and history (#34). |

See [backend compatibility notes](docs/PRIVILEGED_BACKENDS.md) for the
evidence and known limitations.

## How history works

History comes from records retained by Android. AppOpsNext prefers individual
access records and falls back to time-bucketed system statistics where needed,
such as for clipboard access. Retention and timestamp precision depend on the
device; this is not a complete, independently recorded audit log. Denied attempts
are shown as interval counts alongside accesses, including when individual access
records exist. Interval boundaries are labelled; they are not individual rejection
timestamps. Aggregate accesses are not counted again when discrete records are
available. The seven-day chart continues to count accesses only.

- Each operation's last successful result is saved locally and restored when
  the app reopens, with its update time shown on the page.
- Returning within **five minutes** reuses fresh results. Older or missing
  results are read when the history screen is visible, the app is in the
  foreground, and the backend is connected; periodic refresh follows the same conditions.
- Manual refresh bypasses the freshness check. Results update as each operation
  finishes, and a failed read keeps the previous result with an error message.
- Before the first successful read, the page distinguishes unloaded history
  from a genuine zero count.

The saved result is a cache of the latest successful read. It is stored in the
app's private storage and excluded from Android backup; clearing app data or
uninstalling removes it.

### History persistence

Android keeps individual records for seven days; older accesses survive only as
interval counts without their times. With **Settings → History persistence**
turned on, AppOpsNext keeps the individual records of the permissions chosen
there (camera, microphone, and precise and approximate location, the ones with
individual records):

- The choice starts from the history page's selection and is independent of it
  afterwards.
- Permissions the history page shows are saved as it refreshes. The rest are
  saved when the app is opened, at most every six hours. When reads and writes
  succeed, opening the app at least once every seven days avoids gaps caused
  by individual records expiring.
- Periods that were not saved are filled from interval counts within 30 days.
  An interval that partly overlaps saved records counts only the accesses
  beyond them, which can be slightly high because Android may merge accesses
  into one record.
- Up to 100,000 records are kept, oldest removed first. They stay on the device,
  are excluded from backup, can be exported as CSV, and can be deleted by date
  range or all at once.
- A saved file that cannot be read, for example after a downgrade, is left as
  it is and saving pauses until it is deleted, rather than being overwritten.

Denied attempts are never saved as individual records by Android. To record
them one by one, use the experimental access monitor and its log.

## What an AppOps change means

**AppOps and Android runtime permissions are separate layers.** Setting an
AppOp to Allow cannot grant a missing runtime permission. Android or an OEM
policy may also normalize or reject a requested mode. AppOpsNext explains
runtime-permission failures and provides a route to the app's system settings.

Some Android 16 devices restrict AppOps changes for runtime permissions such as
camera, microphone and location. When these restrictions apply, AppOpsNext uses
the compatibility revocation flag (REVOKED_COMPAT) to enforce Ignore. This keeps
the app's granted permission and does not stop its process. The system permission
settings can still show the permission as allowed. On these devices, Deny is not
available for the affected permissions. If you select Deny, AppOpsNext uses Ignore.

Changes use a verified transaction:

```text
Read and check the original state
  → Write the requested mode
  → Read back and verify
  → On failure, attempt to restore and verify the original state
```

Manual, batch, and automatic-template writes share a serialized transaction
queue, so only one change runs at a time. Each change is verified after it is
written. If it fails, AppOpsNext tries to restore the original setting and
shows the result.

UID-scoped changes can affect multiple apps sharing that UID. The confirmation
screen identifies those packages. Automatic scope fallback is constrained to
avoid silently extending a change to other apps. Batch results report each
target separately.

### Allow an operation temporarily

When changing a single operation to **Allow**, select **Allow temporarily** in
the confirmation. If the app is not already open, open it within 2 minutes.
AppOpsNext restores the previous mode about 15 seconds after it detects that
the app has left the screen or the screen is locked. Returning during that
interval keeps the allowance active. The mode is also restored if the app is
not opened in time.

The app details show the temporary allowance and the mode it will return to.
Select **Revoke now** to end it early. The notification names the app and
operation and opens the app details. Temporary allowances work with Setting
guard turned off.

### Block sensor access

In app details, **Block sensor access** asks Android’s SensorService to treat
the app as idle even in the foreground. This can prevent motion-triggered ad
redirects. It affects other sensor uses too, including games and step counting.
It does not hide ads. Only non-system apps with an exclusive UID in the current
profile are eligible.

The switch tracks a local request. An idle app alone does not prove a block.
AppOpsNext reapplies saved requests for the same installation when privileged
access returns after a reboot. Android can delay startup after unlocking.
Apps may receive sensor data until AppOpsNext reconnects.
Turn the switch off to remove the override and
restore Android’s normal policy. If the app is removed, reboot to clear any
remaining overrides. Device support varies.

## Permissions and network use

| Permission | Why it is needed |
| --- | --- |
| `QUERY_ALL_PACKAGES` | An AppOps manager has to discover packages that are not known at build time. |
| `INTERNET` | Only to check quietly whether a newer release exists, and to download it when you choose to install it. |
| `REQUEST_INSTALL_PACKAGES` | Hands a downloaded update to the system installer, which asks you to confirm, when Shizuku or root cannot install it. |
| `POST_NOTIFICATIONS` | Automatic template results, access reports from the experimental monitor, Setting guard alerts, and active temporary allowances. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Keeps access monitoring, realtime Setting guard, and checks for ending temporary allowances running in the background. |

Records stay on the device. Only updates use the network: the app reads public
release information from GitHub, lists an available version in the in-app
notifications, and downloads the APK from GitHub when you choose to install it. **The app does not upload any user data.**

The diagnostic report is never sent anywhere on its own. It is assembled on the
device and copied to the clipboard only when you ask for it, and sharing it is
entirely your decision.

## Troubleshooting

- **Cannot connect:** confirm Shizuku is running and AppOpsNext is authorized,
  or in root mode that the root manager allows AppOpsNext, then check
  **Settings → Connection**. The app tries its bundled native backend first and
  a fallback service if native startup fails.
- **A mode will not apply:** check the Android runtime permission and the
  reported verification result. Some system restrictions cannot be overridden
  through AppOps. On some Android 16 devices, you can set runtime permissions only
  to Ignore. See **What an AppOps change means**.
- **History looks old or incomplete:** check the saved update time, refresh
  manually, and verify the connection. Android controls which records exist.
- **The access monitor reports nothing:** it is experimental and depends
  on a privileged interface that not every ROM provides. Turn it on again and
  read the registry check result; it can be confirmed, unconfirmed or failed,
  and partial registration and callback parsing errors stay visible. Matching
  registrations do not prove callback delivery. Enable notification permission
  and the monitoring notification channels. Also confirm at least one app and operation are
  selected, since nothing is watched by default.
- **Monitor counts differ from app calls:** the count represents reported
  events, which Android may emit more than once for one call. A monitoring
  point may also carry a reporting interval, in which case anything inside that
  interval is not reported at all. Only the selected apps in the current user
  profile are included. The monitor is not an exact API-call audit log.
- **A busy permission fills the notification:** an operation such as location is
  reported once per delivered fix, so watching one without an interval produces
  a report per second. Give that monitoring point a reporting interval in
  Settings, Advanced features, Monitor settings, Monitoring points.
- **"Only when off screen" still reports what you can see:** the monitor reads
  the process state AppOps keeps for the app, and treats anything other than
  the app being on screen as off screen — including a foreground service. If
  the state cannot be read at all, the access is reported rather than dropped,
  so a monitor that cannot check something never goes quiet.
- **The monitor stops after a force stop:** a force stop removes its service
  and prevents Android from restarting it. Opening AppOpsNext again brings it
  back while the switch is still on.
- **The monitor stops after the screen has been off for a while:** some vendors'
  battery optimisation or background management ends the app's process, and a
  foreground service does not survive it either. To run the monitor for long periods, exclude AppOpsNext from battery
  optimisation in system settings and lock it in the recents list. Opening the
  app again restores the monitor.
- **Reporting a problem:** include the device, Android/ROM version, reproduction
  steps, and a diagnostic report from Settings. Review and redact that report
  before posting it in a public issue.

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

Run the same checks as [Android CI](.github/workflows/ci.yml):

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
publishing steps are in the [release checklist](docs/RELEASE.md).

## Code and documentation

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
| [`daemon/`](daemon/) at the repository root | Go daemon with an allowlisted command protocol. |

Further reading: [Architecture](docs/ARCHITECTURE.md) ·
[Privileged backends](docs/PRIVILEGED_BACKENDS.md) ·
[Device findings](docs/DEVICE_FINDINGS.md) ·
[Release checklist](docs/RELEASE.md).

## License

AppOpsNext is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
PARTICULAR PURPOSE. See the [GNU General Public License](LICENSE) for more
details.

Copyright (C) 2026 1zumiii.

Third-party components keep their own licenses: the Shizuku API is MIT, and the
Phosphor Icons are MIT; AndroidX, Jetpack Compose, HiddenApiBypass and libsu are
Apache-2.0. These are
compatible with GPL-3.0. The Phosphor notice is included in the app at
`app/src/main/assets/licenses/phosphor-icons.txt`.

## Project background

AppOpsNext is an independent project. Its product idea and workflows follow the
historical App Ops application (`rikka.appops`), but its code is written
independently, and it has no affiliation with RikkaApps or the original App Ops
author. “AppOps” refers to Android's built-in system service.

AppOpsNext cannot import configuration from the original App Ops.
