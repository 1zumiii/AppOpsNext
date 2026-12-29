# AppOpsNext

[English](README.md) | [简体中文](README.zh-CN.md) | **繁體中文** | [Русский](README.ru.md)

AppOpsNext 透過 [Shizuku](https://shizuku.rikka.app/) 或 root 權限管理應用程式的 AppOps 設定、查看權限紀錄，並監測指定權限的存取情形。使用 Shizuku 不需要 root。

主要用來掌握四件事：

- **設定：** 目前允許了哪些權限？
- **事件：** 哪些應用程式正在存取哪些權限？
- **結果：** 系統允許還是拒絕這次存取？
- **監聽者：** 還有哪些處理程序正在監聽權限設定的變更？

[下載 APK](https://github.com/1zumiii/AppOpsNext/releases/latest) ·
[回報問題](https://github.com/1zumiii/AppOpsNext/issues) ·
[建置狀態](https://github.com/1zumiii/AppOpsNext/actions/workflows/ci.yml)

**官方 APK 僅透過 GitHub Releases 發布**，對於從其他第三方管道下載的安裝檔，不作任何保證。

## 介面預覽

[![AppOpsNext 中文介面預覽](docs/Preview-zh.png)](docs/Preview-zh.png)

## 主要功能

- **權限管理：** 依應用程式或權限查看及修改 AppOps，並驗證修改結果。支援暫時允許及 MIUI、HyperOS（澎湃 OS）的私有操作項目。
- **封鎖感測器：** 限制指定應用程式存取感測器資料，減少搖一搖廣告造成的誤觸跳轉。
- **異動追蹤：** 記錄權限設定的修改，偵測其他途徑造成的異動，並可還原先前的設定。
- **範本與自動化：** 批次修改權限、自動為新安裝的應用程式套用範本，以及在重新安裝後還原權限設定。
- **權限紀錄：** 提供存取紀錄、統計與熱力圖，支援長期保存及 CSV 匯出。
- **存取監測（實驗性）：** 監測指定應用程式的權限存取情形，保留紀錄並依設定發送通知。
- **權限變更監聽者（實驗性）：** 查看有哪些處理程序正在監聽權限設定的變更。
- **設定守護（實驗性）：** 偵測受守護的設定是否遭到異動，並依規則自動還原。
- **備份與移轉：** 匯入、匯出範本、偏好設定、監測設定與守護規則。

各項功能的操作方式請參閱[使用指南](docs/USER_GUIDE.zh-TW.md)。

## 安裝與使用

### 系統需求

- **Android 15 以上版本**（API 35+）。Android 13、14（API 33、34）理論上也支援，但實際測試的裝置較少。
- 具備以下任一項，並已授權 AppOpsNext：
  - **Shizuku 13 以上版本**，或在已 root 的裝置上使用提供相同介面的 **Sui**。
  - 透過 Magisk、KernelSU 等 root 管理工具取得的 **root 權限**。
- 內建的原生後端僅支援 ARM64，其他 CPU 架構尚未驗證。

透過 ADB 或無線偵錯啟動 Shizuku 時，不需要 root。

1. 安裝並啟動 [Shizuku](https://shizuku.rikka.app/)。已 root 且採用 Sui 或 Root 模式的裝置可略過此步驟。
2. 前往 [最新版本](https://github.com/1zumiii/AppOpsNext/releases/latest) 下載並安裝 APK。
3. 開啟 AppOpsNext，在 Shizuku 或 Sui 跳出的授權視窗中選擇「允許」。
4. 選擇要管理的應用程式與權限，確認修改項目後再套用。

若要直接使用 root，不透過 Shizuku，請在「設定 → 連線狀態」中將「運作模式」改為 Root，並在 root 管理工具中授權 AppOpsNext。Root 模式尚未在實際已 root 的裝置上完成測試。

新版本可在應用程式內下載並安裝，也可手動覆蓋安裝，兩種方式皆會保留既有設定。

### 已驗證的裝置

| 裝置 | 系統 | 驗證範圍 |
| --- | --- | --- |
| ASUS AI2302 | Android 15 / API 35 | 主要開發及實機測試裝置。 |
| Xiaomi 24117RN76G | HyperOS 3 / Android 16 / API 36 | 由使用者獨立驗證原生後端、讀取與寫入、權限紀錄及相機權限限制。 |
| realme RMX3370 | Android 16 / API 36 | 由使用者獨立驗證：相容性撤銷旗標可使「忽略」生效。 |
| Redmi K70 | HyperOS / Android 14 / API 34 | 由使用者獨立驗證原生後端、權限修改及權限紀錄（#34）。 |

詳細驗證依據及已知限制，請參閱[後端相容性說明](docs/PRIVILEGED_BACKENDS.md)。

## 修改權限前須知

- AppOps 與 Android 執行階段權限是不同的機制。若應用程式尚未取得某項執行階段權限，即使將對應的 AppOp 設為「允許」，也無法授予該項權限。
- Android 或裝置廠商的政策可能改寫或拒絕所設定的模式。在部分 Android 16 裝置上，相機、麥克風及位置等執行階段權限不支援「拒絕」，選擇「拒絕」時會自動改為「忽略」。
- 依 UID 修改設定時，可能同時影響共用該 UID 的多個應用程式，確認畫面會列出受影響的項目。
- 權限紀錄來自 Android 系統，保留時間及時間精準度視裝置而定，並非完整的稽核紀錄。

詳細說明請參閱[修改 AppOps 前須知](docs/USER_GUIDE.zh-TW.md#修改-appops-前須知)。

## 權限與網路使用

| 權限 | 用途 |
| --- | --- |
| `QUERY_ALL_PACKAGES` | 管理 AppOps 時須查詢裝置上的所有應用程式。 |
| `INTERNET` | 僅用於檢查版本更新，以及選擇安裝更新時下載 APK。 |
| `REQUEST_INSTALL_PACKAGES` | 無法透過 Shizuku 或 root 安裝時，將下載的 APK 交由系統安裝程式處理，並由系統要求確認。 |
| `POST_NOTIFICATIONS` | 顯示新安裝應用程式的範本套用結果、實驗性存取監測通知、設定守護提醒及目前的暫時允許項目。 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE` | 在背景執行存取監測、設定守護的即時監聽，以及暫時允許的收回檢查。 |

紀錄皆儲存於本機，只有檢查或安裝更新時才會連線至網路。AppOpsNext 透過 GitHub 取得公開版本資訊，並在應用程式內的通知顯示新版本。選擇安裝時，會從 GitHub 下載 APK。**AppOpsNext 不會上傳任何使用者資料。**

診斷報告僅在裝置上產生，不會自動傳送。只有手動複製診斷報告時，內容才會寫入剪貼簿。

## 說明與意見回饋

無法連線、設定未生效、監測停止等問題的處理方式，請參閱[常見問題](docs/USER_GUIDE.zh-TW.md#常見問題)。

[回報問題](https://github.com/1zumiii/AppOpsNext/issues)時，請附上裝置型號、Android / ROM 版本、重現步驟，以及設定頁面中的診斷報告。公開提交前，建議先查看報告，移除不希望公開的敏感資訊。

## 文件

- [使用指南](docs/USER_GUIDE.zh-TW.md)：各項功能的操作方式、權限紀錄的資料來源及常見問題。
- [開發指南](docs/DEVELOPMENT.zh-TW.md)：從原始碼建置、簽署及程式碼結構。
- 技術文件（英文）：[架構說明](docs/ARCHITECTURE.md)、[特權後端](docs/PRIVILEGED_BACKENDS.md)、[裝置驗證紀錄](docs/DEVICE_FINDINGS.md)及[發布檢查清單](docs/RELEASE.md)。

## 授權條款

AppOpsNext 是自由軟體。可依自由軟體基金會發布的 GNU 通用公共授權條款（GPL）第 3 版，或自行選擇任何更新的版本，重新散布或修改本軟體。

散布本程式是希望能對使用者有所幫助，但**不提供任何擔保**，包括任何關於適售性或特定用途適用性的默示擔保。詳情請參閱 [GNU 通用公共授權條款](LICENSE)。

Copyright (C) 2026 1zumiii.

第三方元件保留各自的授權。Shizuku API 與 Phosphor Icons 採用 MIT 授權，AndroidX、Jetpack Compose、HiddenApiBypass 與 libsu 採用 Apache-2.0 授權，皆與 GPL-3.0 相容。Phosphor 的授權聲明位於 `app/src/main/assets/licenses/phosphor-icons.txt`。

## 專案背景

AppOpsNext 為獨立開發的專案，產品概念與操作流程參考舊版 App Ops（`rikka.appops`）。程式碼均為獨立撰寫，與 RikkaApps 及舊版 App Ops 的作者無關。名稱中的「AppOps」指 Android 內建的同名系統服務。

AppOpsNext 不支援匯入舊版 App Ops 的設定。
