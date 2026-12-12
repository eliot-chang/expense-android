# Expense

**專為「低摩擦日常記帳」設計的本機優先（Local-First）Android 記帳 App。**  
無廣告、無帳號綁架、零第三方套件依賴，包含完整離線 Material 圖庫與自繪圖表僅 **3.3 MB**。

## 介面預覽

| 記錄列表 | 記帳與匯率計算機 | 支出分析 | 自動與離線備份 |
| :---: | :---: | :---: | :---: |
| ![記錄列表](docs/screenshots/records.png) | ![記帳與匯率計算機](docs/screenshots/editor.png) | ![支出分析](docs/screenshots/analysis.png) | ![自動與離線備份](docs/screenshots/backup.png) |

> 以上截圖擷取自 Android 模擬器，內容均為合成範例資料。

## 設計理念與關鍵取捨

多數記帳 App 往往在「功能堆疊」與「雲端帳號綁定」中犧牲了日常紀錄的流暢感。這個專案以**降低每天打開記帳的心理與操作摩擦**為核心，在產品、介面與工程上做了幾個刻意取捨：

- **一條不斷點的記帳動線**  
  將「查看歷史」與「新增支出」整合在同一個日期時間軸：點擊任一日期列即開啟表單並自動聚焦金額；用內建算式鍵盤（`+ − × ÷`）計算完成後直接銜接雙欄類別選擇，選完自動聚焦備註。記錄頁右上角提供動態顯示今日日期的「回到今天」按鈕，僅在跨月或捲離今天時亮起強調，兼顧長列表瀏覽與即時歸位。
- **貼近真實消費的外幣處理**  
  刷卡或海外消費支援多幣別，預設透過 [Frankfurter API](https://www.frankfurter.app/) 自動帶入當日或歷史匯率換算台幣；同時保留**手動修改匯率或約當金額**，解決信用卡實際請款匯率與即期匯率不同的常見痛點。
- **克制且無障礙的視覺層級**  
  預設「石墨香檳」搭配「象牙黃銅」「石墨玫瑰銅」三套主題，數字全面採用等寬字型（`tnum`）對齊，正文對比度達 8.25:1 以上；所有選取、待換算與圓餅圖分類均搭配文字、圖示或進度條，不單靠紅綠色差傳達資訊。
- **不綁架資料的雙軌備份策略**  
  評估過自建第三方雲端 OAuth（如 Dropbox）後，刻意改採**「Android／Google 系統端對端加密自動備份」＋「本機 ZIP／CSV 自由匯入匯出」**：使用者免註冊帳號、帳本不經開發者伺服器，又能一鍵匯出完整帳本與類別設定，並針對 Excel／Sheets 提供防止公式注入的「試算表安全版 CSV」。
- **零外部依賴、無 Gradle 的輕量架構**  
  整套 App 僅由 15 個純 Java 類別組成，直接呼叫 Android SDK 工具鏈編譯打包，不依賴 Gradle 與第三方函式庫——省去漫長同步與相依套件過期問題，幾秒內即可完成建置與純 Java 單元測試。

## 設計與安全規範文件

本專案將介面決策、QA 檢核與資安標準以文件化方式同步維護，而非僅停留在程式碼內：

| 文件 | 內容重點 |
| :--- | :--- |
| [DESIGN_GUIDELINES.md](DESIGN_GUIDELINES.md) | 資訊架構、操作動線、間距與 48 dp 觸控規範、色彩對比標準與各版本模擬器覆核紀錄。 |
| [SECURITY_GUIDELINES.md](SECURITY_GUIDELINES.md) | 依 OWASP MASVS 整理的最小權限（僅 `INTERNET`）、元件隔離、匯入上限、ZIP Slip／CSV 公式防護與歷次稽核紀錄。 |

## 快速開始：建置與試用

**環境需求**：Android SDK（Platform 35 + Build Tools 36.1.0）與 JDK 8+（macOS 會自動偵測 Android Studio 內建 JBR）。

```bash
# 1. 執行純 Java 核心邏輯單元測試（算式、CSV、ZIP 還原、匯率解析等）
bash run-tests.sh

# 2. 編譯並產生已簽章 APK（輸出至 build/account-book.apk）
bash build-apk.sh

# 3. 安裝至已連線的 Android 手機或模擬器
adb install -r build/account-book.apk
```

<details>
<summary>正式發佈簽章設定（選用）</summary>

預設建置會在本機 `build/local-debug.keystore` 自動建立僅供個人測試／側載的金鑰。若需正式發佈，請改以環境變數提供自有金鑰庫（透過 `apksigner` 的 `env:` 模式讀取，密碼不暴露於命令列）：

```bash
export RELEASE_KEYSTORE=/path/to/release.keystore
export RELEASE_STORE_PASS='your-store-password'
export RELEASE_KEY_ALIAS='your-key-alias'
export RELEASE_KEY_PASS='your-key-password'
bash build-apk.sh
```

</details>

## 專案架構與延伸方向

核心程式碼集中在 `app/src/main/java/com/eliot/accountbook/`，職責切分明確，適合直接 Fork 改造成個人專屬記帳工具：

| 模組 | 職責 |
| :--- | :--- |
| `Ledger.java`、`Entry.java`、`Category.java` | 本機 SQLite 帳本資料庫、分類排序與原子交易還原 |
| `AmountCalculation.java`、`MonthlySummary.java` | 金額算式解析器與月度／每日支出彙總計算 |
| `Frankfurter.java`、`Currencies.java`、`FxQuote.java` | 多幣別定義與 HTTPS 即期／歷史匯率查詢 |
| `PiggyCsv.java`、`BackupArchive.java` | 7 欄／10 欄 CSV 讀寫、試算表公式防呆與完整 ZIP 封存還原 |
| `SpendingPie.java`、`SpendingBars.java` | 自繪甜甜圈圓餅圖與每日／跨月柱狀圖 |
| `Appearance.java`、`MaterialIcons.java`、`MainActivity.java` | 三套主題配色、離線 Material 圖庫與全頁原生介面 |

**常見延伸切入點**：
- **新增配色主題**：在 `Appearance.java` 與 `res/values/styles.xml` 擴充調色盤。
- **替換或新增匯率來源**：實作與 `Frankfurter.java` 相同的 `FxQuote` 回傳介面即可抽換。
- **擴充預算／週期帳目／多帳戶**：從 `Ledger.java` 的 SQLite Schema 版本升級切入，並於 `tests/AccountBookTests.java` 補齊純 Java 單元測試。

## 授權

- 專案原始碼採用 [MIT License](LICENSE)。
- 隨附離線 Google Material Icons / Symbols 字型與索引資產遵循 Apache License 2.0（詳見 [licenses/material-design-icons.txt](licenses/material-design-icons.txt)）。
