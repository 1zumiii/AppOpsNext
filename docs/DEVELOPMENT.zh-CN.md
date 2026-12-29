# AppOpsNext 开发指南

[English](DEVELOPMENT.md) | **简体中文** | [繁體中文](DEVELOPMENT.zh-TW.md) | [Русский](DEVELOPMENT.ru.md)

## 从源码构建

构建需要 JDK 17、Go 1.24 及以上版本，以及已安装 Platform 36 的 Android SDK。仓库自带 Gradle Wrapper。将 `JAVA_HOME` 指向 JDK 17，SDK 路径通过 `local.properties` 中的 `sdk.dir` 或环境变量 `ANDROID_HOME` 指定。

```shell
# 可选：Go 不在 PATH 里时，指定它的绝对路径。
# export GO_EXECUTABLE="/absolute/path/to/go"

./gradlew :app:assembleDebug
```

构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。Gradle 会同时为 Android ARM64 交叉编译内置的守护进程，无须另外使用 NDK 构建。Debug 版在应用处于前台时保持屏幕常亮，签名也与公开发布的 Release 版不同。

执行与 [Android CI](../.github/workflows/ci.yml) 相同的检查：

```shell
(cd daemon && "${GO_EXECUTABLE:-go}" test ./...)
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
```

### 签名的 Release 构建

公开发布版的签名文件不在 Git 仓库中。Release 构建需要 `.signing/appopsnext-release.keystore`，密钥别名为 `appopsnext`，并须在环境变量中设置 `APPOPSNEXT_STORE_PASSWORD` 和 `APPOPSNEXT_KEY_PASSWORD`：

```shell
./gradlew :app:assembleRelease
```

构建产物位于 `app/build/outputs/apk/release/app-release.apk`。分发时请使用自己的密钥库。覆盖安装已有版本时，签名必须一致。维护者的验证和发布流程见[发布检查清单](RELEASE.md)。

## 代码结构

Android 代码位于 `app/src/main/java/dev/izumi/appopsnext/`。

| 路径 | 职责 |
| --- | --- |
| `presentation/` | Compose 界面、ViewModel 和界面状态。 |
| `appops/` | 命令、解析、修改范围的处理、带校验的写入流程，以及修改记录。 |
| `privilege/`、`root/` | 工作模式、特权调用的统一入口，以及基于 libsu 的 root 服务。 |
| `nativebackend/`、`shizuku/` | 特权连接、原生管道和 UserService 备用方案。 |
| `apps/`、`settings/` | 应用发现、元数据缓存和用户设置。 |
| `templates/`、`newapps/`、`batch/` | 模板存储、新装应用检测与安装监听、可中断续跑的规则执行，以及批量操作。 |
| `guard/`、`backup/` | 实验性功能设置守护，以及应用配置的导出和导入。 |
| `history/` | 系统历史的解析、刷新调度、本地缓存和单条记录存档。 |
| `diagnostics/` | 环境和连接报告。 |
| `monitor/` | 实验性功能访问监测：通过转发的 binder 调用注册监听、各监测点的通报设置、事件过滤、通知和监测记录。 |
| `update/` | 通过 GitHub API 检查新版本，比较版本号，下载、校验并安装新版 APK。 |
| 仓库根目录的 [`daemon/`](../daemon/) | 使用 Go 编写的守护进程，仅接受白名单中的命令。 |

延伸阅读：[架构说明](ARCHITECTURE.md) · [特权后端](PRIVILEGED_BACKENDS.md) · [设备验证记录](DEVICE_FINDINGS.md) · [发布检查清单](RELEASE.md)。
