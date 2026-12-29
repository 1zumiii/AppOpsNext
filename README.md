# AppOpsNext

**English** | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | [Русский](README.ru.md)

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

## Features

- **Permission management:** View and change AppOps by app or by permission,
  with temporary allowances and support for the private operations of MIUI and
  HyperOS.
- **Sensor blocking:** Restrict an app's access to sensor data to reduce
  unwanted redirects from shake-triggered ads.
- **Change tracking:** Record permission changes, detect changes made
  elsewhere, and restore earlier settings.
- **Templates and automation:** Change permissions in batches, apply templates
  to newly installed apps, and restore settings after an app is reinstalled.
- **Permission history:** Review accesses in a timeline, statistics, and a
  heatmap, with long-term storage and CSV export.
- **Access monitoring (experimental):** Watch the permission accesses of chosen
  apps, then log and report the outcomes.
- **Permission change listeners (experimental):** See which processes are
  watching for permission-setting changes.
- **Setting guard (experimental):** Watch guarded settings for changes and
  restore them automatically by rule.
- **Backup and migration:** Export and import templates, preferences, monitor
  configuration, and guard rules.

See the [user guide](docs/USER_GUIDE.md) for how to use each feature.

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

To use root without Shizuku, open **Settings → Connection**, set **Working
mode** to **Root**, and allow AppOpsNext in the root manager. Root mode has not
yet been tested on a rooted device.

New versions can be downloaded and installed in the app, or installed over the
existing app by hand. Both keep the settings.

### Tested environments

| Device | System | Validation |
| --- | --- | --- |
| ASUS AI2302 | Android 15 / API 35 | Primary development and physical-device test environment. |
| Xiaomi 24117RN76G | HyperOS 3 / Android 16 / API 36 | Independent user verification of the native backend, reads/writes, history, and camera enforcement. |
| realme RMX3370 | Android 16 / API 36 | Independent user verification that Ignore takes effect through the compatibility revocation flag. |
| Redmi K70 | HyperOS / Android 14 / API 34 | Independent user verification of the native backend, permission changes, and history (#34). |

See [backend compatibility notes](docs/PRIVILEGED_BACKENDS.md) for the
evidence and known limitations.

## Before you change permissions

- AppOps and Android runtime permissions are separate layers. Setting an AppOp
  to Allow cannot grant a missing runtime permission.
- Android or an OEM policy may normalize or reject a requested mode. On some
  Android 16 devices, Deny is not available for runtime permissions such as
  camera, microphone and location, and AppOpsNext uses Ignore instead.
- UID-scoped changes can affect multiple apps sharing that UID. The
  confirmation screen identifies those packages.
- History comes from records retained by Android. Retention and timestamp
  precision depend on the device, so it is not a complete audit log.

For details, see
[What an AppOps change means](docs/USER_GUIDE.md#what-an-appops-change-means).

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

## Help and feedback

For connection failures, modes that do not apply, a monitor that stops and
other problems, see [Troubleshooting](docs/USER_GUIDE.md#troubleshooting).

When you [report an issue](https://github.com/1zumiii/AppOpsNext/issues),
include the device, Android/ROM version, reproduction steps, and a diagnostic
report from Settings. Review and redact that report before posting it in a
public issue.

## Documentation

- [User guide](docs/USER_GUIDE.md): how to use each feature, where history
  comes from, and troubleshooting.
- [Development guide](docs/DEVELOPMENT.md): building from source, signing, and
  code layout.
- Technical documents: [Architecture](docs/ARCHITECTURE.md), [Privileged
  backends](docs/PRIVILEGED_BACKENDS.md), [Device
  findings](docs/DEVICE_FINDINGS.md), and [Release checklist](docs/RELEASE.md).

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
