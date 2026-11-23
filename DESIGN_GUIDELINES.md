# 我的記帳介面設計準則

## 累積用法

讓新增和回看支出共用「記錄」入口。「分析」用於理解支出，「設定」用於管理分類和資料。每個畫面只放完成當前任務必要的資訊和操作。新的介面改動先對照本文件和既有流程，實作後記錄實際驗證結果。

## 導覽和標題

- 根頁固定為「記錄」「分析」「設定」。標題用 28 sp 粗體並水平置中。標題列左右各保留 48 dp，單側有按鈕時仍維持文字在畫面中心。底部導覽同時顯示圖示、文字和選取狀態。
- 全頁子頁使用目的地名稱。標題列左端放 48 dp 的 Material 返回圖示，附有可讀的返回目的地。系統返回和標題列返回都回到相同上一層。系統返回可先收合正在使用的鍵盤。
- 可前往下一層的列保留標籤在起始端，提示圖示放最右。類別本身的辨識圖示放在文字前。下拉使用向下符號，前往明細使用向右符號。
- 選擇器和確認視窗有明確標題、可辨識的選取狀態及「取消」動作。從視窗取消後，返回原有表單內容。

## 排版和觸控

- 以 4、8、12、16 dp 當間距階層。頁面邊距 16 dp，相鄰選項留出獨立觸控區。標籤和其控制項對齊，表單一欄一項。
- 觸控目標至少 48 × 48 dp。金額計算機同列按鍵等高，最小 58 dp，依系統文字縮放提高。數字和運算符用 28 sp，清除與完成用 19 sp，皆使用一般字重。文字和退格圖示各自置中於相同按鍵範圍。
- 表單正文用 16 sp，標籤至少 14 sp。提高系統字體後讓容器增高或頁面垂直捲動。金額和長幣別名稱需保持可讀，主動作維持可抵達。
- 小字與背景對比以 4.5:1 為最低目標，大字以 3:1 為最低目標。選取、錯誤、待換算與圖表分類同時以文字或形態表達。
- 導覽與功能圖示優先使用 Google Material Symbols Outlined。圖示本身的辨識名稱提供給無障礙服務，具有文字的按鈕只朗讀一次。類別圖案由使用者從 Google Material 圖示庫挑選。
- 手機尺寸實測採 320–480 dp 內容寬度，文字放大實測至少一輪。以獨立的 Android 模擬器偵錯和驗證，隔離真實帳本。

## 石墨香檳配色

- 石墨背景為 `#18181B`，欄位與對話框表面為 `#252428`。正文使用 `#FBF3E4`，輔助字使用 `#C8BCAB`。
- 香檳色 `#E9C688` 用於主動作、編輯焦點、目前日期及長條圖。主動作文字使用 `#2D2118`。選取表面使用 `#4D3C2C`，選取文字使用 `#FFE3AE`。
- App 在 Android 的淺色和深色外觀都使用石墨香檳。共用色值存於 [colors.xml](app/src/main/res/values/colors.xml)，各頁和系統對話框從同一處讀取。長條圖使用香檳色。圓餅圖和圖例共用「香檳海灣」的十個色值，依支出排序套用，超過十類時使用延伸色。多切片的相鄰交界使用 1 dp 暖白細線（#F5EADB）。

## 畫面和流程盤點

| 畫面 | 主要動線與檢查 |
| --- | --- |
| 新增記錄 | 從「記錄」右上角加號開啟時帶入今天，從日期列開啟時帶入所選日期。日期、金額、類別、備註、幣別依序直排。開啟即聚焦金額。金額鍵盤靠近欄位，完成計算後進入類別選擇。選取類別後直接聚焦備註並開啟輸入法。幣別主選單列 TWD、USD、EUR，其餘顯示英文名稱和 ISO 代碼並可搜尋。 |
| 新增底部動作 | 「儲存」完成後顯示該月記錄。「下一筆」先套用相同驗證並儲存，再開啟以當天日期和空白金額起始的新表單。 |
| 類別選擇 | 採用雙欄橫式。每格圖示在左、完整類名在右，選取格以外框、填色與無障礙狀態標示。每格至少 60 dp 高，長名稱可換行。順序依列從左到右，與交易類別設定一致，點一下完成選擇。 |
| 記錄 | 按月份列出每個日期，日期倒序排列，月合計與待換算狀態置頂。空白日只顯示日期列和右端加號。當月初次開啟時定位到今天，可向上捲到未來日期。日期列整列可新增該日交易，點交易列進入編輯。 |
| 編輯記錄 | 顯示獨立標題、左側返回圖示。日期排第一且保留原交易值，開啟後聚焦金額。單一「儲存」動作，離開未儲存表單時提供確認。 |
| 分析 | 月份標題可開年／月選擇。圓餅切片、色點、名稱、金額和百分比一一對應。點切片或右端有箭頭的列進入類別明細。每日柱狀圖提供日期橫軸、台幣金額縱軸和每日金額。 |
| 類別明細 | 標題是所選類別，月份與分析頁一致。右端箭頭表示可編輯明細，左端返回圖示回分析頁。 |
| 設定 | 依資料管理、交易類別、雲端備份排列。CSV、ZIP 和備份狀態使用明確文字。交易類別入口的箭頭貼最右。 |
| 交易類別 | 置中標題和左端返回圖示。列左側的拖曳把手可排序，也能點按把手選擇上移或下移。順序儲存後同步到新增表單。列右端箭頭表示可編輯。刪除確認說明歷史紀錄的處理。 |
| 圖示圖庫 | 以至少 48 dp 的格子顯示圖示，保留無障礙名稱，格內不顯示文字。可切換字型樣式並依英文名稱搜尋。圖庫首頁顯示目前圖示和常用記帳圖示，其餘可捲動瀏覽。以外框和填色標示目前選取。 |
| App 圖示 | Android 自適應圖示使用石墨底和透明的金屬圓餅金幣前景，主要圖案置於 66 dp 安全區，支援 Launcher 形狀裁切。 |

## 版本送出前的 QA

1. 在獨立模擬器以合成帳目覆蓋三個根頁和所有子頁。檢查 320–480 dp、淺色與深色、放大字體、空月、長字串，以及列表的最後一列能否抵達。
2. 核對新增的焦點、日期順序、日曆換日、算式、同列退格置中、分類單選、選完類別後可直接輸入備註、幣別搜尋和取消。用「下一筆」連續新增兩筆，驗證第一筆存在一次，第二筆表單重設。
3. 驗證每月日期數、空白日新增、置中標題、編輯保留日期、返回確認、月切換、分類明細和圖表金額。核對焦點到達圖示按鈕時可讀出動作。
4. 驗證類別圖示從搜尋、選擇、儲存到再次編輯都一致。拖曳與上移下移後重開 App，檢查交易類別和記帳清單的順序。檢查同名類別的錯誤處理和刪除後的歷史。
5. 驗證 CSV 選檔、匯入確認和 ZIP 儲存選單。測到雲端授權前的畫面時記錄驗證範圍。實際上傳由已授權的測試帳戶驗證。
6. 核對執行版本、Git 提交及資料保留。用截圖或可重跑的測試記錄定位問題，先修正再交付。使用者只需對產品偏好做選擇。

## 0.5.0 覆核紀錄

- Android 獨立模擬器已跑過日期順序、預設金額焦點、計算機同列高度、連續儲存兩筆、日期列新增、既有記錄編輯和返回。
- 新增類別的圖示已經過選擇、即時預覽、儲存與備份內容核對。另驗證英文幣別搜尋、月份選擇、分類明細、每日圖表與 CSV 選檔。
- 測過標準寬度淺色與 320 dp 深色、系統字體 1.5 倍。主要文字與背景的六組對比皆達 4.5:1。
- 比較原型在 320 px 和 736 px 驗證三種版型的圖示與長標籤、觸控區、鍵盤選擇及切換後狀態。

## 0.6.0 覆核紀錄

- 用 0.5.0 建立合成帳本再升級，核對既有支出、類別與原圖示。
- 驗證三個主頁及新增和交易類別的置中標題，檢查右上角新增、閏年二月 29 個日期、空白日直接新增、金額焦點與下一筆。
- 驗證觸控拖曳和上移下移，重開 App 後核對交易類別與記帳選單排序。測過圖示搜尋、雙色樣式、格內無文字及 320 dp 深色介面在 150% 字體下的記帳流程。

## 0.6.1 覆核紀錄

- 驗證雙欄類別選擇等寬、左右圖文排列、排序延用和目前選取標示。以 320 dp、150% 字體和深色模式確認長名稱可換行，兩欄均可選取。

## 0.6.2 覆核紀錄

- 驗證從金額完成或直接開啟類別選擇，選取後都能立即輸入備註。取消選擇時不會強制改變焦點，重選類別會保留已輸入的備註。
- 在 Android 啟動器檢查石墨金屬圖示，核對圓形遮罩、透明前景和主圖辨識度。

## 0.6.3 覆核紀錄

- 核對記錄、設定、新增、雙欄類別、原生日期選擇器與分析圖表的畫面色值。在 Android 淺色和深色外觀各驗證一次，包含 320 dp、150% 字體的金額焦點。
- 驗證正文、輔助字、主要按鈕和選取文字的對比至少 8.25:1。欄位邊框和圓餅切片相對於石墨表面的對比分別至少 3.03:1 和 3.15:1。

## 圖庫來源

圖庫隨 App 離線提供，採用 [Google Material 圖示庫的固定版本](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7)。

- Material Symbols 收錄外框、圓角與銳角各 4,004 枚圖案和官方搜尋別名。隨附字型已固定在 24 pt 光學尺寸、400 字重、0 等級與未填滿。
- 經典 Material Icons 收錄官方字型索引的實心、外框、圓角、銳角和雙色。圖示識別鍵採「字型樣式與名稱」儲存，舊版圖示索引在開啟帳本時對應原圖案。
- Google 圖示遵循 [Apache 2.0 授權](licenses/material-design-icons.txt)。

## Launcher 圖案素材

使用內建 ImageGen 編輯 `Gemini_Generated_Image_17rl9s17rl9s17rl.jpeg`，轉出 432 px 透明 PNG，由 Android 自適應圖示使用 [launcher_pie.png](app/src/main/res/drawable-xxxhdpi/launcher_pie.png)。

> Use case: background-extraction. The attached JPEG is the edit target. Extract the circular pie-chart emblem and its centered dollar coin as the transparent foreground for an Android launcher icon. Preserve the original graphite left semicircle and five distinct right-hand metal wedges in their original order, their brushed champagne gold and contrasting copper/rose tones, the black dividers, subtle highlights, and the single white dollar sign $. Keep the restrained photographic metal finish, precise radial geometry, and circular proportions. Remove the entire outer black rounded-square tile, its gold border, the white backdrop, and any external shadow. Center the full emblem inside a square with about 14% transparent margins on all sides and clean antialiased edges. Output true alpha transparency, no background, lettering, extra symbol, or additional border.

## 依據

- [Material Design 3](https://m3.material.io/)
- [Android 無障礙介面指引](https://developer.android.com/guide/topics/ui/accessibility/apps)
- [Google Material Icons 和授權](https://developers.google.com/fonts/docs/material_icons)
- [Android 自適應圖示](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)
