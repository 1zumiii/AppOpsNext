# AppOpsNext 開發指南

[English](DEVELOPMENT.md) | [简体中文](DEVELOPMENT.zh-CN.md) | **繁體中文** | [Русский](DEVELOPMENT.ru.md)

## 從原始碼建置

建置需要 JDK 17、Go 1.24 以上版本，以及已安裝 Platform 36 的 Android SDK。儲存庫內附 Gradle Wrapper。將 `JAVA_HOME` 指向 JDK 17，SDK 路徑可透過 `local.properties` 中的 `sdk.dir` 或環境變數 `ANDROID_HOME` 指定。

```shell
# 選用：如果 Go 不在 PATH 中，可指定其絕對路徑。
# export GO_EXECUTABLE="/absolute/path/to/go"

./gradlew :app:assembleDebug
```

建置完成的 APK 位於 `app/build/outputs/apk/debug/app-debug.apk`。Gradle 會同時為 Android ARM64 交叉編譯內建的常駐程式，無須另外使用 NDK 建置。Debug 版本在應用程式位於前景時會保持螢幕開啟，簽章也與公開發布的 Release 版本不同。

執行與 [Android CI](../.github/workflows/ci.yml) 相同的檢查：

```shell
(cd daemon && "${GO_EXECUTABLE:-go}" test ./...)
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
```

### 建置已簽署的 Release 版本

公開發布版本的簽章檔案未納入 Git 儲存庫。建置 Release 版本需要 `.signing/appopsnext-release.keystore`，金鑰別名為 `appopsnext`，並須設定環境變數 `APPOPSNEXT_STORE_PASSWORD` 與 `APPOPSNEXT_KEY_PASSWORD`：

```shell
./gradlew :app:assembleRelease
```

建置完成的 APK 位於 `app/build/outputs/apk/release/app-release.apk`。散布 APK 時請使用自己的金鑰儲存庫。若要覆蓋安裝既有版本，簽章必須相同。維護者的驗證與發布流程請參閱[發布檢查清單](RELEASE.md)。

## 程式碼結構

Android 程式碼位於 `app/src/main/java/dev/izumi/appopsnext/`。

| 路徑 | 用途 |
| --- | --- |
| `presentation/` | Compose 介面、ViewModel 及介面狀態。 |
| `appops/` | 指令、剖析、修改範圍處理、寫入與驗證流程，以及修改紀錄。 |
| `privilege/`、`root/` | 運作模式、特權呼叫的統一入口，以及基於 libsu 的 root 服務。 |
| `nativebackend/`、`shizuku/` | 特權連線、原生管道及 UserService 備援方案。 |
| `apps/`、`settings/` | 應用程式查詢、中繼資料快取及使用者設定。 |
| `templates/`、`newapps/`、`batch/` | 範本儲存、新安裝應用程式偵測與安裝監聽，可中斷後接續的規則執行流程，以及批次操作。 |
| `guard/`、`backup/` | 實驗性設定守護，以及應用程式設定的匯出與匯入。 |
| `history/` | 系統紀錄剖析、重新整理排程、本機快取及單筆紀錄保存。 |
| `diagnostics/` | 裝置環境及連線診斷報告。 |
| `monitor/` | 實驗性存取監測：透過轉送 Binder 呼叫註冊監聽、各監測點的通知設定、事件篩選、通知及監測紀錄。 |
| `update/` | 透過 GitHub API 檢查新版本、比對版本號，以及下載、驗證並安裝新版 APK。 |
| 儲存庫根目錄的 [`daemon/`](../daemon/) | 以 Go 撰寫的常駐程式，僅接受允許清單中的指令。 |

延伸閱讀：[架構說明](ARCHITECTURE.md) · [特權後端](PRIVILEGED_BACKENDS.md) · [裝置驗證紀錄](DEVICE_FINDINGS.md) · [發布檢查清單](RELEASE.md)。
