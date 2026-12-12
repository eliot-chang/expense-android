# Expense

一款輕量、本機優先（local-first）、零第三方程式碼套件依賴的 Android 個人記帳 App（Package: `com.eliot.accountbook`，最低支援 Android 8.0 / API 26）。

## 介面預覽

> 以下畫面擷取自 Android 模擬器，內容均為合成範例資料。

| 記錄列表 | 記帳與匯率計算機 | 支出分析 | 自動與離線備份 |
| :---: | :---: | :---: | :---: |
| ![記錄列表](docs/screenshots/records.png) | ![記帳與匯率計算機](docs/screenshots/editor.png) | ![支出分析](docs/screenshots/analysis.png) | ![自動與離線備份](docs/screenshots/backup.png) |

## 主要功能

- **快速記帳與內建算式鍵盤**：支援 `+ − × ÷` 即時運算、日期倒序列表、當日小計，以及右上角動態日期「回到今天」捷徑。
- **多幣別與即時匯率**：主幣別為台幣（TWD），外幣透過 [Frankfurter API](https://www.frankfurter.app/)（HTTPS）查詢歷史／當日匯率，亦支援手動輸入匯率或約當台幣。
- **支出分析與趨勢**：月度中空圓餅圖（甜甜圈圖）、分類比例進度條、點擊分類下鑽明細、每日柱狀圖與跨月支出趨勢。
- **完整分類與圖示自訂**：內建離線 Google Material Symbols / Icons 圖庫、支援拖曳排序與自訂外觀配色（石墨香檳、象牙黃銅、石墨玫瑰銅）。
- **加密系統自動備份與本機備份**：
  - 支援 Android／Google 系統加密自動備份（端對端裝置鎖屏加密，僅白名單備份 SQLite 帳本資料庫與外觀設定）。
  - 支援本機匯出／匯入完整備份（ZIP，含帳本與類別設定）與 CSV（提供「原樣 CSV」與防止試算表公式注入之「試算表安全版 CSV」）。

## 隱私與資安設計

詳細檢查清單與各版本稽核紀錄請見 [SECURITY_GUIDELINES.md](SECURITY_GUIDELINES.md)。

- **最小權限**：`AndroidManifest.xml` 僅宣告 `INTERNET`（用於查詢外幣匯率），且強制 `android:usesCleartextTraffic="false"`，不連線任何遙測、廣告或分析服務。
- **元件隔離**：`MainActivity` 設為 `exported="false"`，僅透過兩個無資料解析之 `activity-alias` 提供桌面啟動入口；資料庫不透過 `ContentProvider` 匯出。
- **匯入與匯出防護**：
  - CSV 匯入具備串流大小（10 MB）、列數（50,000）、欄位長度（4,096 字元）與欄位數（32）上限。
  - ZIP 還原具備 ZIP Slip 路徑穿越檢查與總解壓容量（15 MB）／項目數上限。
  - 試算表安全版 CSV 附加 UTF-8 BOM 並中和 `= + - @ \t \r` 開頭的潛在公式儲存格。
- **Android 加密自動備份**：`res/xml/data_extraction_rules.xml` 採嚴格白名單並啟用 `disableIfNoEncryptionCapabilities="true"`。

## 建置與測試（無需 Gradle）

本專案直接使用 Android SDK 工具鏈（`aapt2`、`javac`、`d8`、`zipalign`、`apksigner`），無 Gradle 與外部 Maven 套件依賴。

### 環境需求

- JDK 8+（在 macOS 上腳本會自動偵測 Android Studio 內建 JBR，亦可自行設定 `JAVA_HOME`）
- Android SDK Platform 35（`platforms/android-35/android.jar`）
- Android SDK Build Tools 36.1.0（`build-tools/36.1.0`）

### 執行純 Java 單元測試

```bash
bash run-tests.sh
```

### 建置並驗證 APK

```bash
bash build-apk.sh
```

輸出檔案位於 `build/account-book.apk`（已排除於 `.gitignore`）。

> **簽章提醒**：未設定環境變數時，`build-apk.sh` 會在本機 `build/local-debug.keystore` 自動產生僅供開發與個人側載使用的測試金鑰（密碼 `android`）。**切勿將測試金鑰用於正式公開發行**；正式簽章請透過環境變數提供自有金鑰庫：
>
> ```bash
> export RELEASE_KEYSTORE=/path/to/release.keystore
> export RELEASE_STORE_PASS='your-store-password'
> export RELEASE_KEY_ALIAS='your-key-alias'
> export RELEASE_KEY_PASS='your-key-password'
> bash build-apk.sh
> ```

## 授權

- 本專案程式碼採用 [MIT License](LICENSE)。
- 隨附離線 Google Material Icons / Symbols 字型與索引資產遵循 Apache License 2.0，詳見 [licenses/material-design-icons.txt](licenses/material-design-icons.txt)。
