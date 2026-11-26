# 我的記帳資安檢查準則

## 範圍與做法

每次改動帳本、CSV、匯率、備份或 Android 元件後，按下表重跑。用獨立 Android 模擬器及合成帳目做可重現的測試。需要服務授權時使用已同意的測試帳戶，檢查輸出前先移除交易明細、憑證與本機路徑。每次記錄版本、裝置、檢查方式、結果、待改善項目，以及實際驗證的邊界。

| 領域 | 檢查方法與通過條件 |
| --- | --- |
| 權限與元件 | 檢查原始和打包後的 Manifest。啟動頁只處理預期的入口，背景服務需有適當的系統權限，儲存與網路權限符合功能所需。 |
| 帳本與憑證 | 盤點資料庫、偏好設定、暫存、匯出和 Android 攜移。帳本預設放在 App 專有位置。長效憑證用 Keystore 保護。檢查日誌、APK 和 Git 是否包含憑證或帳本。 |
| 傳輸與隱私 | 列出每個服務、目的與所傳欄位。核對 HTTPS、主機、重新導向政策、逾時、回應上限和失敗提示。核對匯率請求只傳必要的幣別與日期。 |
| 雲端授權與復原 | 核對 OAuth 同意頁、權限範圍、憑證生命週期、重試與解除連結。使用測試帳戶實測第一次備份、排程、撤銷、重新啟用及從備份找回資料。 |
| 匯入、匯出與統計 | 核對檔案由系統選檔授權、CSV 欄位與型別、大小與筆數上限、匯入確認、重複辨識及資料庫交易。表格查詢須用參數。另檢查匯出給試算表時是否會解讀外部文字為公式。 |
| 建置與依賴 | 檢查 Git、APK 簽章、發布用金鑰與 SDK 版本。盤點外部程式及資產來源，確認測試簽章適用的部署範圍。 |

## 2026-11-23 檢查紀錄

範圍為 Android 0.6.6 專案的原始碼和 APK。檢查以原始碼、打包設定和合成帳本測試為依據。

| 項目 | 結果與證據 |
| --- | --- |
| Android 最小權限 | Manifest 宣告網路與開機完成權限。啟動 Activity 可由桌面啟動，背景工作服務要求系統的 `BIND_JOB_SERVICE`。資料庫沒有透過 ContentProvider 匯出。 |
| 本機帳本與密鑰 | `Ledger` 使用 App 專有 SQLite。Manifest 關閉 Android Auto Backup。Dropbox 長效權杖由 Android Keystore 的 AES-GCM 鑰匙加密後寫入私有偏好設定。帳本本身依賴 Android 沙盒與裝置保護。 |
| 連線 | Dropbox 的授權及上傳走 HTTPS，API POST 停用自動重新導向，權杖回應有限長。匯率走 HTTPS，只傳幣別及日期，回應有長度上限與幣別、日期驗證。原始碼中未見自行略過憑證檢查的設定。 |
| 輸入與資料完整性 | `PiggyCsv` 驗證 UTF-8、標頭、日期與金額，匯入先顯示筆數並要求確認。匯入用交易處理及 SHA-256 指紋辨識同一檔案。新趨勢用日期參數查詢，時間區間不會拼接進 SQL。 |
| 建置 | 建置腳本使用 Android SDK 和本機測試簽章，無外部程式碼套件管理器。Git 已追蹤的路徑未見帳本 CSV、資料庫、APK 或簽章檔。Material 圖示為隨附資產。正式發布需另管理簽章金鑰。 |
| 雲端驗證 | 程式包含 App Folder 授權、私有權杖和排程。實際 Dropbox 帳戶的上傳、撤銷權限後的行為、完整復原仍需有授權的測試帳戶驗證。 |

### 待改善

| 優先度 | 發現 | 後續驗收 |
| --- | --- | --- |
| 中 | CSV 匯入把整批記錄留在記憶體，缺少檔案、列、欄位的整體上限。過大的檔案可能讓 App 無法完成匯入。 | 加入串流位元組、筆數和欄位上限。用合成檔確認超限時清楚報錯，已存帳本維持完整。 |
| 中 | 匯出 CSV 保留可由使用者或舊帳檔提供的文字。試算表開啟時可能把部分儲存格當成公式。 | 區分可原樣重新匯入的備份與供試算表閱讀的版本，驗證後者的文字欄會以純文字載入。 |
| 中 | CSV 及 Dropbox 備份 ZIP 內含帳本明文。裝置解鎖後，進入 App 可直接查看帳本及匯出。 | 視使用情境評估備份檔加密和 App 內解鎖，並驗證遺失裝置與忘記復原憑證時的復原流程。 |
| 低 | App 內「解除連結」清除本機憑證並取消備份排程。程式未呼叫 Dropbox 撤銷 API。 | 清楚呈現本機與服務端授權狀態。以測試帳戶驗證撤銷及再次連結。 |
| 低 | 固定名稱的雲端 ZIP 每次覆寫。App 有 CSV 匯入入口，缺少完整 ZIP 還原入口。 | 隔離裝置實測交易、類別順序、圖示與外幣換算能否完整復原，並確認保留版本策略。 |

## 依據

- [OWASP MASVS](https://mas.owasp.org/MASVS/03-Using_the_MASVS/)
- [Android 安全檢查清單](https://developer.android.com/privacy-and-security/security-tips)
- [OWASP CSV 公式處理風險](https://community.owasp.org/attacks/CSV_Injection)
- [Dropbox OAuth 指南](https://docs.dropboxapi.com/dropbox-api/docs/oauth)

## 0.6.7 啟動入口調整

外觀可切換兩個公開的 Launcher 入口別名。實際 MainActivity 設為不公開，別名都使用同一個 Activity，該 Activity 只初始化介面且不讀取入口 Intent 的資料。配色偏好儲存在 App 私有設定。

## 0.7.0 檢查紀錄（2026-11-24）

範圍為 Android 0.7.0（versionCode 14）原始碼、自動化單元測試（`run-tests.sh`）與獨立模擬器 `Pixel_10` 合成帳本實測。

| 項目 | 結果與證據 |
| --- | --- |
| CSV 匯入上限 | `PiggyCsv.read` 加入串流位元組（10 MB）、筆數（50,000 筆）、單欄長度（4,096 字元）與單列欄位數（32 欄）上限；超限即中止並拋錯，不破壞既有帳本。 |
| 試算表公式防呆 | 資料管理區分「匯出原樣 CSV」（保留原始內容供重匯）與「匯出試算表安全版 CSV」（附 UTF-8 BOM 並對 `= + - @ \t \r` 開頭文字補上 `'` 前綴）。 |
| 完整 ZIP 備份還原 | 新增 `BackupArchive.java`，驗證 ZIP 檔名拒絕路徑穿越（ZIP Slip），強制總解壓上限（15 MB）、單檔上限（10 MB）、項目上限（16 個）與類別數上限（500 個）；還原以 SQLite 交易執行，支援「合併匯入」與二次確認之「覆蓋還原」。 |
| 網路與連線 | `Frankfurter.java` 補上 `setInstanceFollowRedirects(false)`，與 Dropbox 連線政策一致。 |
| 自動化驗證 | 新增 `run-tests.sh` 與 `tests/AccountBookTests.java`，7 項單元測試涵蓋算式、CSV 往返、匯入上限、公式跳脫、ZIP 往返與 ZIP Slip 防護、匯率解析與月彙總，全數通過。 |

## 0.7.1 一鍵 Dropbox OAuth 回呼檢核（2026-11-25）

- App Key 由未進版控的本機 `local.properties`（`dropbox.app.key`）於建置期由 `build-apk.sh` 動態產生暫存資源注入，不會寫入 Git 或原始碼目錄。
- 新增單一用途 `DropboxCallbackActivity` 承接 `com.eliot.accountbook://dropbox-auth` 回呼；`MainActivity` 維持 `exported="false"`。
- 授權流程採 OAuth 2.0 PKCE（`S256`）搭配隨機 24-byte `state` 防 CSRF、常數時間比對（`MessageDigest.isEqual`）、10 分鐘逾時與單次消耗（回呼讀取後立即清除暫存 `code_verifier` 與 `state`）。
- 補上 `DropboxBackup.decrypt` 密文長度檢查（防損毀密文越界）。

## 0.7.3 改用 Android／Google 系統加密自動備份（2026-11-26）

- App 名稱更名為 `Expense`（套件名維持 `com.eliot.accountbook`）。
- 移除 Dropbox OAuth、背景 `JobService`、`DropboxCallbackActivity` 與 `RECEIVE_BOOT_COMPLETED` 權限，僅保留查詢匯率所需的 `INTERNET` 權限；啟動時一併清除舊版 `dropbox-backup` 偏好設定。
- 開啟 Android Auto Backup（`android:allowBackup="true"`），透過 `res/xml/data_extraction_rules.xml`（API 31+）與 `res/xml/backup_rules.xml`（API 26–30）設定嚴格白名單，僅備份 SQLite 帳本資料庫目錄（`database/.`，完整包含 WAL／SHM）與 `sharedpref/appearance.xml`，並在雲端備份強制要求 `disableIfNoEncryptionCapabilities="true"`（鎖屏端對端加密）。

### 發佈 GitHub 公開倉庫前強化（2026-11-26）

- `MainActivity.readAnyImport` 區分 `IOException` 與未預期 `RuntimeException`，避免未預期執行期例外訊息直接暴露至介面。
- `MainActivity.openSystemBackupSettings` 移除非公開 GMS 元件名稱（`com.google.android.gms.backup.component.BackupSettingsActivity`），改採公開標準 `Settings.ACTION_SETTINGS` 搭配介面操作路徑指引。
- `AmountCalculation.evaluate` 新增 `null` 與 128 字元上限防呆，並於 `tests/AccountBookTests.java` 補齊單元測試。
- `build-apk.sh` 明確註明預設 `build/local-debug.keystore` 僅供開發／本機側載使用，並支援透過環境變數（`RELEASE_KEYSTORE`、`RELEASE_STORE_PASS`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASS`）以 `apksigner` 的 `env:` 模式傳遞正式簽章金鑰，避免密碼暴露於命令列參數。
- 移除授權與來源不明之早期原型目錄 `2_interface prototype/` 與未引用之舊版圖示資源；於 `.gitignore` 補上 `/HANDOFF.md` 與 `Gemini_Generated_Image_*.jpeg`，並改寫 Git 歷史移除個人信箱與早期原型檔。
