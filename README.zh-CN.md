# AppOpsNext

[English](README.md) | **简体中文** | [繁體中文](README.zh-TW.md) | [Русский](README.ru.md)

AppOpsNext 借助 [Shizuku](https://shizuku.rikka.app/) 或 root 权限管理应用的 AppOps 设置、查看权限历史，并监测指定权限的访问。使用 Shizuku 时无需 root。它主要用于回答四个问题：

* **配置：** 我允许了什么？
* **事件：** 谁在访问什么？
* **结果：** 系统最终是允许还是拒绝？
* **观察者：** 还有谁在监听这些变化？

[下载 APK](https://github.com/1zumiii/AppOpsNext/releases/latest) ·
[反馈问题](https://github.com/1zumiii/AppOpsNext/issues) ·
[构建状态](https://github.com/1zumiii/AppOpsNext/actions/workflows/ci.yml)

**官方 APK 只在 GitHub Releases 发布**，不对从其他第三方渠道下载的安装包作任何保证。

## 界面预览

[![AppOpsNext 中文界面预览](docs/Preview-zh.png)](docs/Preview-zh.png)

## 主要功能

- **权限管理**：按应用或权限查看、修改 AppOps，支持临时允许及 MIUI、澎湃 OS 的私有操作。
- **传感器屏蔽**：限制指定应用访问传感器数据，减少摇一摇广告造成的误跳转。
- **变更追踪**：记录权限修改，检测来自其他途径的变更，支持恢复此前的设置。
- **模板与自动化**：批量修改权限、自动为新装应用套用模板，并在应用重新安装后恢复设置。
- **权限历史**：提供访问时间线、统计与热力图，支持长期保存和 CSV 导出。
- **访问监测（实验性）**：监测指定应用的权限访问，记录并通报访问结果。
- **权限变更监听者（实验性）**：查看正在监听权限设置变化的进程。
- **设置守护（实验性）**：监测受守护设置的变更，并按规则自动恢复。
- **备份与迁移**：导入和导出模板、偏好设置、监测配置及守护规则。

各项功能的操作方法见[使用指南](docs/USER_GUIDE.zh-CN.md)。

## 安装与上手

### 运行要求

- **Android 15 及以上**（API 35+）。Android 13 和 14（API 33、34）理论上支持，但测试样本较少。
- 以下任一种，并已授权给 AppOpsNext：
  - **Shizuku 13 及以上**，或在已 root 设备上提供相同接口的 **Sui**。
  - 通过 Magisk、KernelSU 等 root 管理器获得的 **root 权限**。
- 内置的原生后端仅支持 ARM64，其他 CPU 架构尚未验证。

通过 ADB 或无线调试启动 Shizuku 时无需 root。

1. 安装并启动 [Shizuku](https://shizuku.rikka.app/)。已 root 且使用 Sui 或 Root 模式的设备可跳过此步。
2. 在 [最新 Release](https://github.com/1zumiii/AppOpsNext/releases/latest) 下载 APK 并安装。
3. 打开 AppOpsNext，在 Shizuku 或 Sui 弹出的授权请求中选择“允许”。
4. 选择应用和权限，核对确认信息后再修改。

不经 Shizuku 直接使用 root 时，在“设置 → 连接状态”中将“工作模式”改为 Root，并在 root 管理器中允许 AppOpsNext。Root 模式尚未在已 root 的设备上测试。

新版本可在应用内下载并安装，也可手动覆盖安装，两种方式均会保留设置。

### 已验证的设备

| 设备 | 系统 | 验证范围 |
| --- | --- | --- |
| ASUS AI2302 | Android 15 / API 35 | 主要的开发和真机测试设备。 |
| Xiaomi 24117RN76G | HyperOS 3 / Android 16 / API 36 | 由用户独立验证了原生后端、读取与写入、权限历史和相机权限限制。 |
| realme RMX3370 | Android 16 / API 36 | 由用户独立验证：兼容撤销标记可使“忽略”生效。 |
| Redmi K70 | HyperOS / Android 14 / API 34 | 由用户独立验证了原生后端、权限修改和权限历史（#34）。 |

具体依据和已知限制见[后端兼容性说明](docs/PRIVILEGED_BACKENDS.md)。

## 修改权限前须知

- AppOps 和 Android 运行时权限是不同的。应用未获得某项运行时权限时，把对应的 AppOp 设为“允许”也不会使其获得该权限。
- Android 或厂商的策略可能改写甚至拒绝所设置的模式。在部分 Android 16 设备上，相机、麦克风和位置等运行时权限不支持“拒绝”，选择“拒绝”时会自动改用“忽略”。
- 按 UID 修改可能同时影响共用该 UID 的多个应用，确认界面会列出这些应用。
- 权限历史来自 Android 系统的记录，保留时长和时间精度均由设备决定，不是完整的审计日志。

详细说明见[修改 AppOps 之前的须知](docs/USER_GUIDE.zh-CN.md#修改-appops-之前的须知)。

## 使用到的权限和网络

| 权限 | 用途 |
| --- | --- |
| `QUERY_ALL_PACKAGES` | 管理 AppOps 需要查询设备上所有的应用。 |
| `INTERNET` | 仅用于检查新版本，以及在选择安装时下载新版本。 |
| `REQUEST_INSTALL_PACKAGES` | 无法经 Shizuku 或 root 安装时，将下载的新版本交给系统安装程序，由系统请求确认。 |
| `POST_NOTIFICATIONS` | 显示新装应用自动套用模板的结果、实验性访问监测推送、设置守护提醒和当前的临时允许。 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE` | 在后台运行访问监测、设置守护的实时监听和临时允许的收回检查。 |

记录保存在本机，只有更新时联网。应用通过 GitHub 获取公开的版本信息，有新版本时在应用内通知中列出，选择安装时从 GitHub 下载 APK。**应用不会上传任何用户数据。**

诊断报告不会自动发送到任何地方。报告仅在设备上生成，只有手动复制时才会写入剪贴板。

## 帮助与反馈

连接失败、设置未生效、监测中断等问题的处理方法见[常见问题](docs/USER_GUIDE.zh-CN.md#常见问题)。

[反馈问题](https://github.com/1zumiii/AppOpsNext/issues)时，请附上设备型号、Android / ROM 版本、复现步骤，以及设置页中的诊断报告。公开提交之前，建议先检查报告，删除不希望公开的敏感信息。

## 文档

- [使用指南](docs/USER_GUIDE.zh-CN.md)：各项功能的操作方法、历史数据的来源和常见问题。
- [开发指南](docs/DEVELOPMENT.zh-CN.md)：从源码构建、签名和代码结构。
- 技术文档（英文）：[架构说明](docs/ARCHITECTURE.md)、[特权后端](docs/PRIVILEGED_BACKENDS.md)、[设备验证记录](docs/DEVICE_FINDINGS.md)和[发布检查清单](docs/RELEASE.md)。

## 授权协议

AppOpsNext 是自由软件。可依据自由软件基金会发布的 GNU 通用公共许可证第 3 版，或（自行选择）任何更新的版本，重新分发和修改本软件。

分发本程序是希望它能派上用场，但**不附带任何担保**，甚至不包含适销性或特定用途适用性的默示担保。详见 [GNU 通用公共许可证](LICENSE)。

Copyright (C) 2026 1zumiii.

第三方组件保留各自的授权：Shizuku API 和 Phosphor Icons 为 MIT，AndroidX、Jetpack Compose、HiddenApiBypass 和 libsu 为 Apache-2.0，均与 GPL-3.0 兼容。Phosphor 的许可声明位于 `app/src/main/assets/licenses/phosphor-icons.txt`。

## 项目背景

AppOpsNext 是独立开发的项目，产品思路和使用流程参考旧版 App Ops（`rikka.appops`），代码独立编写，与 RikkaApps 及旧版 App Ops 的作者无关联。名称中的“AppOps”指 Android 内置的同名系统服务。

AppOpsNext 不支持导入旧版 App Ops 的配置。
