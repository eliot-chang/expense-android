package com.eliot.accountbook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.text.DateFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private static final int PICK_CSV = 10;
    private static final int CREATE_CSV = 11;
    private static final int CREATE_BACKUP = 12;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Locale ZH = Locale.TAIWAN;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu/MM/dd（E）", ZH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("uuuu 年 M 月", ZH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M 月 d 日  E", ZH);
    private static final int[] CATEGORY_COLORS = {
            0xff2363eb, 0xfff97316, 0xff13a355, 0xffad3bce, 0xffed2d70, 0xff14b8c6,
            0xffffd12e, 0xffb82930, 0xff5040a5, 0xff83bd19, 0xffe697ba, 0xff724b31
    };
    private static final String DEFAULT_ACCOUNT = "台幣";

    private enum Screen {
        ADD("新增", R.drawable.nav_add),
        RECORDS("記錄", R.drawable.nav_records),
        ANALYSIS("分析", R.drawable.nav_analysis),
        SETTINGS("設定", R.drawable.nav_settings);

        final String label;
        final int icon;

        Screen(String label, int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private Ledger ledger;
    private Editor editor;
    private Screen screen = Screen.ADD;
    private YearMonth month = YearMonth.now();
    private String analysisCategory;
    private boolean managingCategories;
    private boolean csvBusy;
    private TextView backupStatus;
    private final SharedPreferences.OnSharedPreferenceChangeListener backupListener = (prefs, key) -> {
        if (backupStatus != null) updateBackupStatus();
    };
    private final ExecutorService fxExecutor = Executors.newFixedThreadPool(3);
    private final Map<String, List<Consumer<FxQuote>>> fxRequests = new LinkedHashMap<>();
    private final Set<String> attemptedMonthQuotes = new LinkedHashSet<>();
    private int background;
    private int surface;
    private int foreground;
    private int secondary;
    private int border;
    private int action;
    private int onAction;
    private int ripple;
    private int navigationSurface;
    private int activeContainer;
    private int onActiveContainer;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        background = dark ? 0xff111b16 : 0xfff3f5ef;
        surface = dark ? 0xff1d2b23 : 0xfffffefa;
        foreground = dark ? 0xffe6f0e9 : 0xff17281e;
        secondary = dark ? 0xffa9c1b1 : 0xff4f6656;
        border = dark ? 0xff43594b : 0xffcbd7cb;
        action = dark ? 0xffa7dbb9 : 0xff24563e;
        onAction = dark ? 0xff13291b : Color.WHITE;
        ripple = dark ? 0x26ffffff : 0x220c3d22;
        navigationSurface = dark ? 0xff202f26 : 0xffe7eee5;
        activeContainer = dark ? 0xff365943 : 0xffcfe7d3;
        onActiveContainer = dark ? 0xffd3eed8 : 0xff123420;
        getWindow().setNavigationBarColor(navigationSurface);

        ledger = new Ledger(getApplicationContext());
        DropboxBackup.preferences(this).registerOnSharedPreferenceChangeListener(backupListener);
        Bundle savedEditor = state == null ? null : state.getBundle("editor");
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", Screen.ADD.name()));
            month = YearMonth.parse(state.getString("month", month.toString()));
            analysisCategory = state.getString("analysisCategory");
            managingCategories = state.getBoolean("managingCategories");
        }
        if (savedEditor == null) {
            renderScreen();
        } else {
            editor = new Editor(savedEditor, state.getBundle("original"));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString("screen", screen.name());
        state.putString("month", month.toString());
        state.putString("analysisCategory", analysisCategory);
        state.putBoolean("managingCategories", managingCategories);
        if (editor != null) {
            state.putBundle("editor", editor.snapshot());
            state.putBundle("original", editor.original);
        }
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        DropboxBackup.preferences(this).unregisterOnSharedPreferenceChangeListener(backupListener);
        fxExecutor.shutdownNow();
        ledger.close();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (editor != null) {
            editor.back();
        } else if (screen == Screen.ANALYSIS && analysisCategory != null) {
            analysisCategory = null;
            showAnalysis();
        } else if (screen == Screen.SETTINGS && managingCategories) {
            managingCategories = false;
            showSettings();
        } else if (screen != Screen.RECORDS) {
            openScreen(Screen.RECORDS);
        } else {
            super.onBackPressed();
        }
    }

    private void openScreen(Screen next) {
        attemptedMonthQuotes.clear();
        if (next != Screen.ANALYSIS) analysisCategory = null;
        if (next != Screen.SETTINGS) managingCategories = false;
        if (next != Screen.SETTINGS) backupStatus = null;
        screen = next;
        editor = null;
        renderScreen();
    }

    private void renderScreen() {
        switch (screen) {
            case ADD: showEditor(null, LocalDate.now(), true); break;
            case RECORDS: showRecords(); break;
            case ANALYSIS: showAnalysis(); break;
            case SETTINGS: showSettings(); break;
        }
    }

    private void showRecords() {
        LinearLayout page = page();
        append(page, pageTitle("記錄"), 0);
        append(page, monthControls(), 10);
        List<Entry> entries = ledger.inMonth(month);
        append(page, spendingTotal(MonthlySummary.spending(entries)), 10);
        ListView list = new ListView(this);
        list.setDivider(null);
        if (entries.isEmpty()) {
            list.addFooterView(emptyMessage("這個月還沒有記錄"), null, false);
        }
        list.setAdapter(new EntryRows(entries, true));
        list.setOnItemClickListener((items, view, position, id) -> {
            Object item = items.getItemAtPosition(position);
            if (item instanceof HistoryRow) {
                HistoryRow row = (HistoryRow) item;
                showEditor(row.entry, row.date, false);
            }
        });
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(MATCH, 0, 1);
        listParams.topMargin = dp(8);
        page.addView(list, listParams);
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private LinearLayout monthControls() {
        LinearLayout row = horizontal();
        ImageButton previous = iconButton(R.drawable.icon_previous, "上個月",
                () -> changeMonth(month.minusMonths(1)));
        row.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
        Button label = button(MONTH.format(month), false);
        setButtonIcons(label, 0, R.drawable.icon_expand);
        label.setContentDescription(MONTH.format(month) + "，選擇月份");
        label.setOnClickListener(view -> chooseMonth());
        LinearLayout.LayoutParams center = new LinearLayout.LayoutParams(0, WRAP, 1);
        center.setMargins(dp(8), 0, dp(8), 0);
        row.addView(label, center);
        ImageButton next = iconButton(R.drawable.icon_next, "下個月",
                () -> changeMonth(month.plusMonths(1)));
        row.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return row;
    }

    private void changeMonth(YearMonth selected) {
        month = selected;
        analysisCategory = null;
        attemptedMonthQuotes.clear();
        renderScreen();
    }

    private void chooseMonth() {
        int[] year = {month.getYear()};
        LinearLayout wrapper = dialogContent();
        LinearLayout heading = horizontal();
        TextView value = text(year[0] + " 年", 20, foreground, true);
        value.setGravity(Gravity.CENTER);
        ImageButton previous = iconButton(R.drawable.icon_previous, "上一年",
                () -> value.setText(--year[0] + " 年"));
        ImageButton next = iconButton(R.drawable.icon_next, "下一年",
                () -> value.setText(++year[0] + " 年"));
        heading.addView(previous, new LinearLayout.LayoutParams(dp(48), WRAP));
        heading.addView(value, new LinearLayout.LayoutParams(0, WRAP, 1));
        heading.addView(next, new LinearLayout.LayoutParams(dp(48), WRAP));
        append(wrapper, heading, 0);
        GridLayout grid = newGrid(3);
        append(wrapper, grid, 8);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("選擇月份").setView(wrapper)
                .setNegativeButton("取消", null).create();
        for (int number = 1; number <= 12; number++) {
            int selectedMonth = number;
            Button cell = button(number + " 月", false);
            cell.setOnClickListener(view -> {
                changeMonth(YearMonth.of(year[0], selectedMonth));
                dialog.dismiss();
            });
            addGridCell(grid, cell);
        }
        dialog.show();
    }

    private void showAnalysis() {
        if (analysisCategory != null) {
            showCategoryDetails();
            return;
        }
        LinearLayout page = page();
        append(page, pageTitle("分析"), 0);
        append(page, monthControls(), 10);
        LinearLayout report = vertical();
        ScrollView scroller = new ScrollView(this);
        scroller.addView(report);
        page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));
        List<Entry> entries = ledger.inMonth(month);
        MonthlySummary summary = MonthlySummary.spending(entries);
        append(report, spendingTotal(summary), 14);
        append(report, categoryChart(summary), 12);
        append(report, dailyChart(summary), 12);
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private void showCategoryDetails() {
        LinearLayout page = page();
        append(page, subpageTitle(categoryLabel(analysisCategory), "返回分析", () -> {
            analysisCategory = null;
            showAnalysis();
        }), 0);
        append(page, text(MONTH.format(month), 16, secondary, false), 4);
        List<Entry> entries = new ArrayList<>();
        for (Entry entry : ledger.inMonth(month)) {
            if ("支出".equals(entry.type) && entry.category.trim().equals(analysisCategory)) entries.add(entry);
        }
        append(page, spendingTotal(MonthlySummary.spending(entries), "類別支出"), 10);
        ListView list = new ListView(this);
        list.setDivider(null);
        if (entries.isEmpty()) list.addFooterView(emptyMessage("這個類別沒有記錄"), null, false);
        list.setAdapter(new EntryRows(entries, false));
        list.setOnItemClickListener((items, item, position, id) -> {
            HistoryRow row = (HistoryRow) items.getItemAtPosition(position);
            if (row != null && row.entry != null) showEditor(row.entry, row.date, false);
        });
        page.addView(list, new LinearLayout.LayoutParams(MATCH, 0, 1));
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private View spendingTotal(MonthlySummary summary) {
        return spendingTotal(summary, "本月支出");
    }

    private View spendingTotal(MonthlySummary summary, String label) {
        LinearLayout card = vertical();
        card.setBackground(tile(activeContainer, activeContainer, 20));
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        append(card, text(label, 14, onActiveContainer, true), 0);
        append(card, text((summary.converted ? "約 " : "") + "NT$ " + money(summary.expense),
                26, onActiveContainer, true), 4);
        if (summary.pending != 0) {
            append(card, text(summary.pending + " 筆外幣待換算", 13, onActiveContainer, false), 4);
        }
        return card;
    }

    private View categoryChart(MonthlySummary summary) {
        LinearLayout card = vertical();
        card.setBackground(tile(surface, surface, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        append(card, text("支出類別", 18, foreground, true), 0);
        if (summary.categories.isEmpty()) {
            append(card, text("這個月還沒有可分析的支出", 15, secondary, false), 14);
            return card;
        }
        List<Map.Entry<String, BigDecimal>> categories = new ArrayList<>(summary.categories.entrySet());
        categories.sort((first, second) -> second.getValue().compareTo(first.getValue()));
        BigDecimal positiveTotal = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> category : categories) {
            if (category.getValue().signum() > 0) positiveTotal = positiveTotal.add(category.getValue());
        }
        if (positiveTotal.signum() > 0) {
            List<Float> sweeps = new ArrayList<>();
            List<Integer> colors = new ArrayList<>();
            for (int index = 0; index < categories.size(); index++) {
                Map.Entry<String, BigDecimal> category = categories.get(index);
                if (category.getValue().signum() <= 0) break;
                sweeps.add(category.getValue().multiply(BigDecimal.valueOf(360))
                        .divide(positiveTotal, 6, RoundingMode.HALF_UP).floatValue());
                colors.add(categoryColor(index));
            }
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH, dp(210));
            size.topMargin = dp(8);
            card.addView(new SpendingPie(this, sweeps, colors,
                    index -> openCategoryDetails(categories.get(index).getKey())), size);
        }
        for (int index = 0; index < categories.size(); index++) {
            Map.Entry<String, BigDecimal> category = categories.get(index);
            BigDecimal value = category.getValue();
            String share = value.signum() > 0 ? value.multiply(BigDecimal.valueOf(100))
                    .divide(positiveTotal, 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%" : "";
            append(card, categoryLine(category.getKey(), value, share, categoryColor(index)), 2);
        }
        return card;
    }

    private static int categoryColor(int index) {
        return index < CATEGORY_COLORS.length ? CATEGORY_COLORS[index]
                : Color.HSVToColor(new float[]{(index * 137.5f) % 360, .7f, .82f});
    }

    private static String categoryLabel(String name) { return name.isEmpty() ? "未分類" : name; }

    private void openCategoryDetails(String category) {
        analysisCategory = category;
        showCategoryDetails();
    }

    private LinearLayout categoryLine(String category, BigDecimal amount, String share, int color) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(48));
        row.setFocusable(true);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null, tile(surface, surface, 8)));
        row.setOnClickListener(view -> openCategoryDetails(category));
        row.setContentDescription(categoryLabel(category) + "，NT$ " + money(amount)
                + (share.isEmpty() ? "" : "，" + share) + "，查看明細");
        View dot = new View(this);
        dot.setBackground(tile(color, color, 6));
        LinearLayout.LayoutParams dotSize = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotSize.rightMargin = dp(10);
        row.addView(dot, dotSize);
        row.addView(text(categoryLabel(category), 15, foreground, false),
                new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView value = text(money(amount) + (share.isEmpty() ? "" : "  ·  " + share), 15, foreground, true);
        row.addView(value, new LinearLayout.LayoutParams(WRAP, WRAP));
        addTrailingIcon(row, R.drawable.icon_next);
        return row;
    }

    private View dailyChart(MonthlySummary summary) {
        LinearLayout card = vertical();
        card.setBackground(tile(surface, surface, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        append(card, text("每日支出", 18, foreground, true), 0);
        YearMonth chartMonth = month;
        TextView selected = text("", 14, secondary, false);
        selected.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        append(card, text("金額（NT$）", 12, secondary, false), 10);
        DailySpendingBars bars = new DailySpendingBars(this, chartMonth, summary.days, secondary, border, action,
                day -> selected.setText(day + " 日  ·  NT$ "
                        + money(summary.days.getOrDefault(chartMonth.atDay(day), BigDecimal.ZERO))));
        card.addView(bars, new LinearLayout.LayoutParams(MATCH, dp(178)));
        TextView x = text("日期", 12, secondary, false);
        x.setGravity(Gravity.END);
        append(card, x, 0);
        append(card, selected, 4);
        return card;
    }

    private void refreshPendingQuotes(List<Entry> entries) {
        Map<String, Entry> missing = new LinkedHashMap<>();
        for (Entry entry : entries) {
            if (entry.quote != null || Currencies.TWD.equals(entry.currency)) continue;
            String key = fxKey(entry.currency, entry.date);
            if (attemptedMonthQuotes.add(key)) missing.put(key, entry);
        }
        if (missing.isEmpty()) return;
        YearMonth requestedMonth = month;
        Screen requestedScreen = screen;
        int[] remaining = {missing.size()};
        boolean[] refreshed = {false};
        for (Entry entry : missing.values()) {
            requestQuote(entry.currency, entry.date, quote -> {
                refreshed[0] |= quote != null;
                if (--remaining[0] == 0 && refreshed[0] && editor == null && screen == requestedScreen
                        && month.equals(requestedMonth)) renderScreen();
            });
        }
    }

    private static String fxKey(String currency, LocalDate date) {
        return currency + ":" + date;
    }

    private void requestQuote(String currency, LocalDate date, Consumer<FxQuote> receive) {
        String key = fxKey(currency, date);
        List<Consumer<FxQuote>> waiting = fxRequests.get(key);
        if (waiting != null) {
            waiting.add(receive);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(receive);
        fxRequests.put(key, waiting);
        fxExecutor.execute(() -> {
            FxQuote result;
            try (Ledger worker = new Ledger(getApplicationContext())) {
                result = worker.cachedQuote(currency, date);
                if (result == null) result = Frankfurter.historical(currency, date);
                if (worker.saveQuote(currency, date, result) > 0) BackupJobs.changed(getApplicationContext());
            } catch (IOException | RuntimeException unavailable) {
                result = null;
            }
            FxQuote quote = result;
            runOnUiThread(() -> {
                List<Consumer<FxQuote>> listeners = fxRequests.remove(key);
                if (!isDestroyed() && !isFinishing() && listeners != null) {
                    for (Consumer<FxQuote> listener : listeners) listener.accept(quote);
                }
            });
        });
    }

    private void showSettings() {
        if (managingCategories) {
            showCategorySettings();
            return;
        }
        LinearLayout page = page();
        append(page, pageTitle("設定"), 0);
        LinearLayout settings = vertical();
        append(settings, text("資料管理", 15, secondary, true), 14);
        Button export = button("匯出 CSV", true);
        export.setOnClickListener(view -> openCsv(true));
        append(settings, export, 10);
        Button importCsv = button("匯入 CSV", false);
        importCsv.setOnClickListener(view -> openCsv(false));
        append(settings, importCsv, 8);
        Button categories = fieldButton("交易類別");
        setButtonIcons(categories, 0, R.drawable.icon_next);
        categories.setOnClickListener(view -> {
            managingCategories = true;
            showCategorySettings();
        });
        append(settings, categories, 18);
        addBackupSettings(settings);
        ScrollView scroller = new ScrollView(this);
        scroller.addView(settings);
        page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));
        showPage(page, true);
    }

    private void addBackupSettings(LinearLayout settings) {
        append(settings, text("雲端備份", 17, foreground, true), 22);
        backupStatus = text("", 14, secondary, false);
        backupStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        append(settings, backupStatus, 6);
        updateBackupStatus();
        if (DropboxBackup.connected(this)) {
            android.widget.Switch automatic = new android.widget.Switch(this);
            automatic.setText("Dropbox 自動備份");
            automatic.setMinHeight(dp(48));
            automatic.setChecked(BackupJobs.automatic(this));
            automatic.setOnCheckedChangeListener((view, enabled) -> BackupJobs.configure(this, enabled));
            append(settings, automatic, 6);
            Button now = button("立即備份到 Dropbox", true);
            now.setOnClickListener(view -> {
                BackupJobs.now(this);
                message("備份已排程。");
            });
            append(settings, now, 6);
            Button disconnect = button("解除連結 Dropbox", false);
            disconnect.setOnClickListener(view -> new AlertDialog.Builder(this).setTitle("解除連結 Dropbox？")
                    .setNegativeButton("取消", null).setPositiveButton("解除連結", (dialog, which) -> {
                        BackupJobs.disconnect(this);
                        showSettings();
                    }).show());
            append(settings, disconnect, 6);
        } else {
            Button connect = button("連結 Dropbox", true);
            connect.setOnClickListener(view -> startDropboxLink());
            append(settings, connect, 8);
        }
        Button local = button("匯出備份檔", false);
        local.setOnClickListener(view -> openBackupFile());
        append(settings, local, 8);
    }

    private void updateBackupStatus() {
        SharedPreferences prefs = DropboxBackup.preferences(this);
        long success = prefs.getLong("lastSuccess", 0);
        String status = DropboxBackup.connected(this) ? "Dropbox 已連結" : "尚未連結雲端帳戶";
        if (success != 0) status += "\n上次備份 " + DateFormat.getDateTimeInstance().format(new Date(success));
        String error = prefs.getString("lastError", "");
        if (!error.isEmpty()) status += "\n" + error;
        backupStatus.setText(status);
    }

    private void startDropboxLink() {
        LinearLayout wrapper = dialogContent();
        append(wrapper, text("在 Dropbox App Console 建立 App Folder 應用程式，啟用 files.content.write。",
                14, secondary, false), 0);
        EditText key = input("", "Dropbox App Key", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        append(wrapper, key, 10);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("連結 Dropbox").setView(wrapper)
                .setNegativeButton("取消", null).setPositiveButton("開啟授權頁", null).create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                DropboxBackup.Flow flow = new DropboxBackup.Flow(key.getText().toString().trim());
                startActivity(new Intent(Intent.ACTION_VIEW, flow.authorization));
                dialog.dismiss();
                finishDropboxLink(flow);
            } catch (IllegalArgumentException invalid) {
                key.setError("請輸入有效的 Dropbox App Key。");
            } catch (Exception unavailable) {
                message("無法開啟 Dropbox 授權頁。");
            }
        }));
        dialog.show();
    }

    private void finishDropboxLink(DropboxBackup.Flow flow) {
        LinearLayout wrapper = dialogContent();
        EditText code = input("", "貼上 Dropbox 提供的一次性授權碼",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        append(wrapper, code, 0);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("輸入 Dropbox 授權碼").setView(wrapper)
                .setNegativeButton("取消", null).setPositiveButton("連結", null).create();
        dialog.setOnShowListener(shown -> {
            Button connect = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            connect.setOnClickListener(view -> {
                String value = code.getText().toString().trim();
                if (value.isEmpty()) {
                    code.setError("請貼上授權碼。");
                    return;
                }
                connect.setEnabled(false);
                new Thread(() -> {
                    try {
                        String refresh = DropboxBackup.exchange(flow, value);
                        runOnUiThread(() -> {
                            if (!isDestroyed() && dialog.isShowing()) completeDropboxLink(dialog, flow.appKey, refresh);
                        });
                    } catch (Exception unavailable) {
                        runOnUiThread(() -> {
                            if (!dialog.isShowing()) return;
                            connect.setEnabled(true);
                            code.setError("授權未完成，請檢查授權碼後再試。");
                        });
                    }
                }, "link-dropbox").start();
            });
        });
        dialog.show();
    }

    private void completeDropboxLink(AlertDialog dialog, String key, String refresh) {
        try {
            DropboxBackup.connect(this, key, refresh);
            BackupJobs.configure(this, true);
            BackupJobs.now(this);
            dialog.dismiss();
            showSettings();
        } catch (Exception unavailable) {
            dialog.dismiss();
            message("無法儲存 Dropbox 授權，請重新連結。");
        }
    }

    private void openBackupFile() {
        if (csvBusy) return;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "我的記帳備份-" + LocalDate.now() + ".zip");
        try {
            csvBusy = true;
            startActivityForResult(intent, CREATE_BACKUP);
        } catch (android.content.ActivityNotFoundException unavailable) {
            csvBusy = false;
            message("無法選擇備份檔案位置。");
        }
    }

    private void writeBackupFile(Uri uri) {
        new Thread(() -> {
            try (Ledger worker = new Ledger(getApplicationContext())) {
                ByteArrayOutputStream payload = new ByteArrayOutputStream();
                worker.writeBackup(payload);
                try (OutputStream stream = getContentResolver().openOutputStream(uri, "wt")) {
                    if (stream == null) throw new IOException("無法開啟備份位置");
                    payload.writeTo(stream);
                }
                runOnUiThread(() -> {
                    csvBusy = false;
                    if (!isDestroyed() && !isFinishing()) message("已匯出備份檔。");
                });
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> csvFailed("無法匯出備份", "請確認儲存位置後再試。"));
            }
        }, "write-local-backup").start();
    }

    private void showCategorySettings() {
        backupStatus = null;
        LinearLayout page = page();
        append(page, subpageTitle("交易類別", "返回設定", () -> {
            managingCategories = false;
            showSettings();
        }), 0);
        Button add = button("新增類別", true);
        add.setOnClickListener(view -> editCategory(null));
        append(page, add, 12);
        ScrollView list = new ScrollView(this);
        LinearLayout rows = vertical();
        for (Category category : ledger.categories()) {
            Button row = fieldButton(category.name);
            setButtonIcons(row, Category.ICONS[category.icon], R.drawable.icon_next);
            row.setOnClickListener(view -> editCategory(category));
            append(rows, row, 6);
        }
        list.addView(rows);
        page.addView(list, new LinearLayout.LayoutParams(MATCH, 0, 1));
        showPage(page, true);
    }

    private void editCategory(Category original) {
        LinearLayout wrapper = dialogContent();
        EditText name = input(original == null ? "" : original.name, "類別名稱", InputType.TYPE_CLASS_TEXT);
        name.setSingleLine(true);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        label(wrapper, "類別名稱", name, 0);
        int[] icon = {original == null ? 5 : original.icon};
        Button preview = fieldButton("");
        Runnable update = () -> {
            preview.setText(Category.ICON_LABELS[icon[0]]);
            preview.setContentDescription("選擇圖示，目前是" + Category.ICON_LABELS[icon[0]]);
            setButtonIcons(preview, Category.ICONS[icon[0]], R.drawable.icon_next);
        };
        preview.setOnClickListener(view -> {
            hideKeyboard(name);
            chooseCategoryIcon(icon[0], selected -> {
                icon[0] = selected;
                update.run();
            });
        });
        update.run();
        label(wrapper, "圖示", preview, 12);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(original == null ? "新增類別" : "編輯類別")
                .setView(wrapper).setNegativeButton("取消", null).setPositiveButton("儲存", null);
        if (original != null) builder.setNeutralButton("刪除", (dialog, which) -> confirmCategoryRemoval(original));
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String value = name.getText().toString().trim();
                    if (value.isEmpty()) {
                        name.setError("請填寫類別名稱。");
                        return;
                    }
                    try {
                        ledger.changeCategory(original == null ? null : original.name, value,
                                icon[0]);
                    } catch (IllegalArgumentException duplicate) {
                        name.setError(duplicate.getMessage());
                        return;
                    }
                    BackupJobs.changed(this);
                    dialog.dismiss();
                    showCategorySettings();
                }));
        dialog.show();
    }

    private void chooseCategoryIcon(int current, Consumer<Integer> choose) {
        GridLayout grid = pickerGrid(3);
        ScrollView scroller = new ScrollView(this);
        scroller.addView(grid);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("選擇圖示")
                .setView(scroller).setNegativeButton("取消", null).create();
        for (int index = 0; index < Category.ICONS.length; index++) {
            int selected = index;
            addGridCell(grid, pickerTile(Category.ICON_LABELS[index], Category.ICONS[index], current == index, () -> {
                choose.accept(selected);
                dialog.dismiss();
            }));
        }
        dialog.show();
    }

    private void confirmCategoryRemoval(Category category) {
        new AlertDialog.Builder(this).setTitle("刪除「" + category.name + "」？")
                .setMessage("既有交易會保留這個類別。")
                .setNegativeButton("取消", null).setPositiveButton("刪除", (dialog, which) -> {
                    ledger.removeCategory(category.name);
                    BackupJobs.changed(this);
                    showCategorySettings();
                }).show();
    }

    private void showEditor(Entry entry, LocalDate date, boolean topLevel) {
        Bundle values = new Bundle();
        values.putBoolean("topLevel", topLevel);
        values.putLong("id", entry == null ? 0 : entry.id);
        values.putString("date", date.toString());
        values.putString("amount", entry == null ? "" : Entry.decimal(entry.amount));
        values.putString("category", entry == null ? "" : entry.category);
        values.putString("note", entry == null ? "" : entry.note);
        values.putString("account", entry == null ? DEFAULT_ACCOUNT : entry.account);
        values.putString("type", entry == null ? "支出" : entry.type);
        values.putString("fee", entry == null ? "0" : Entry.decimal(entry.fee));
        values.putString("currency", entry == null ? Currencies.TWD : entry.currency);
        if (entry != null && entry.quote != null) {
            values.putString("fxRate", entry.quote.rate.toPlainString());
            values.putString("fxDate", entry.quote.quotedOn.toString());
        }
        editor = new Editor(values, values);
    }

    private void chooseDate(String title, LocalDate initial, Consumer<LocalDate> select) {
        DatePickerDialog picker = new DatePickerDialog(this, (view, year, month, day) ->
                select.accept(LocalDate.of(year, month + 1, day)),
                initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        picker.setTitle(title);
        picker.show();
    }

    private void openCsv(boolean exporting) {
        if (csvBusy) {
            message("正在處理 CSV。");
            return;
        }
        Intent intent = new Intent(exporting ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(exporting ? "text/csv" : "*/*");
        if (exporting) intent.putExtra(Intent.EXTRA_TITLE, "我的記帳-" + LocalDate.now() + ".csv");
        try {
            csvBusy = true;
            startActivityForResult(intent, exporting ? CREATE_CSV : PICK_CSV);
        } catch (android.content.ActivityNotFoundException missing) {
            csvBusy = false;
            message("這台裝置缺少可選擇檔案的應用程式。");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_CSV && request != CREATE_CSV && request != CREATE_BACKUP) return;
        if (result != RESULT_OK || data == null || data.getData() == null) {
            csvBusy = false;
            return;
        }
        Uri uri = data.getData();
        csvBusy = true;
        if (request == CREATE_BACKUP) {
            writeBackupFile(uri);
            return;
        }
        if (request == CREATE_CSV) {
            writeExport(uri);
            return;
        }
        new Thread(() -> {
            try (InputStream stream = getContentResolver().openInputStream(uri)) {
                if (stream == null) throw new IOException("無法開啟這個 CSV。");
                PiggyCsv.Batch batch = PiggyCsv.read(stream);
                runOnUiThread(() -> previewImport(batch));
            } catch (IOException | SecurityException failure) {
                runOnUiThread(() -> importFailed(failure.getMessage()));
            }
        }, "read-ledger-csv").start();
    }

    private void writeExport(Uri uri) {
        new Thread(() -> {
            int count;
            try (Ledger worker = new Ledger(getApplicationContext());
                 OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IOException("無法建立 CSV 檔案。");
                List<Entry> entries = worker.all();
                PiggyCsv.write(output, entries);
                count = entries.size();
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> csvFailed("無法匯出", "無法寫入 CSV，請確認儲存位置後再試。"));
                return;
            }
            runOnUiThread(() -> {
                csvBusy = false;
                if (!isDestroyed() && !isFinishing()) message("已匯出 " + count + " 筆。");
            });
        }, "export-ledger-csv").start();
    }

    private void previewImport(PiggyCsv.Batch batch) {
        if (isDestroyed() || isFinishing()) return;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("匯入舊帳")
                .setMessage("新增 " + batch.entries.size() + " 筆記錄？已有的記錄會保留。")
                .setNegativeButton("取消", (view, which) -> csvBusy = false)
                .setPositiveButton("匯入", (view, which) -> writeImport(batch))
                .setOnCancelListener(view -> csvBusy = false)
                .create();
        dialog.show();
    }

    private void writeImport(PiggyCsv.Batch batch) {
        new Thread(() -> {
            try (Ledger worker = new Ledger(getApplicationContext())) {
                int count = worker.addImport(batch);
                if (count > 0) BackupJobs.changed(getApplicationContext());
                runOnUiThread(() -> {
                    csvBusy = false;
                    if (isDestroyed() || isFinishing()) return;
                    if (editor == null && (screen == Screen.RECORDS || screen == Screen.ANALYSIS)) renderScreen();
                    message(count == 0 ? "這個檔案已經匯入過。" : "已匯入 " + count + " 筆。");
                });
            } catch (RuntimeException failure) {
                runOnUiThread(() -> importFailed("寫入時發生錯誤，請再試一次。"));
            }
        }, "write-ledger-csv").start();
    }

    private void importFailed(String reason) {
        csvFailed("無法匯入", reason == null ? "無法讀取 CSV。" : reason);
    }

    private void csvFailed(String title, String reason) {
        csvBusy = false;
        if (isDestroyed() || isFinishing()) return;
        new AlertDialog.Builder(this).setTitle(title)
                .setMessage(reason)
                .setPositiveButton("好", null).show();
    }

    private LinearLayout page() {
        LinearLayout layout = vertical();
        layout.setBackgroundColor(background);
        layout.setPadding(dp(16), dp(12), dp(16), dp(12));
        layout.setFocusableInTouchMode(true);
        return layout;
    }

    private TextView pageTitle(String title) {
        TextView heading = text(title, 28, foreground, false);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return heading;
    }

    private LinearLayout subpageTitle(String title, String backLabel, Runnable back) {
        LinearLayout row = horizontal();
        row.addView(iconButton(R.drawable.icon_back, backLabel, back),
                new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams label = new LinearLayout.LayoutParams(0, WRAP, 1);
        label.setMarginStart(dp(8));
        row.addView(pageTitle(title), label);
        return row;
    }

    private TextView emptyMessage(String value) {
        TextView empty = text(value, 16, secondary, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(14), dp(24), dp(14), dp(24));
        empty.setBackground(tile(surface, surface, 16));
        return empty;
    }

    private void showPage(LinearLayout page, boolean navigation) {
        if (!navigation) {
            setContentView(page);
            return;
        }
        LinearLayout root = vertical();
        root.addView(page, new LinearLayout.LayoutParams(MATCH, 0, 1));
        LinearLayout bar = horizontal();
        bar.setBackgroundColor(navigationSurface);
        bar.setPadding(dp(4), 0, dp(4), 0);
        for (Screen destination : Screen.values()) {
            bar.addView(navigationItem(destination), new LinearLayout.LayoutParams(0, dp(72), 1));
        }
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));
        setContentView(root);
    }

    private View navigationItem(Screen destination) {
        boolean selected = screen == destination;
        LinearLayout item = vertical();
        item.setGravity(Gravity.CENTER);
        item.setContentDescription(destination.label);
        item.setSelected(selected);
        item.setFocusable(true);
        item.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null,
                tile(navigationSurface, navigationSurface, 0)));
        item.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo node) {
                super.onInitializeAccessibilityNodeInfo(host, node);
                node.setClassName(Button.class.getName());
            }
        });
        item.setOnClickListener(view -> {
            if (screen == destination) return;
            if (editor == null) openScreen(destination);
            else editor.leave(() -> openScreen(destination));
        });

        FrameLayout indicator = new FrameLayout(this);
        indicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (selected) indicator.setBackground(tile(activeContainer, activeContainer, 16));
        ImageView icon = new ImageView(this);
        icon.setImageResource(destination.icon);
        icon.setColorFilter(selected ? onActiveContainer : secondary);
        indicator.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        item.addView(indicator, new LinearLayout.LayoutParams(dp(60), dp(32)));
        TextView label = text(destination.label, 12, selected ? foreground : secondary, true);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams caption = new LinearLayout.LayoutParams(WRAP, WRAP);
        caption.topMargin = dp(4);
        item.addView(label, caption);
        return item;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private void append(LinearLayout parent, View view, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.topMargin = dp(marginTop);
        parent.addView(view, params);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return text;
    }

    private Button button(String value, boolean primary) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setTextColor(primary ? onAction : foreground);
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                tile(primary ? action : surface, primary ? action : border, 24), null));
        return button;
    }

    private Button fieldButton(String value) {
        Button button = button(value, false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), tile(surface, border, 8), null));
        return button;
    }

    private android.graphics.drawable.Drawable tintedIcon(int resource, int color) {
        if (resource == 0) return null;
        android.graphics.drawable.Drawable icon = getDrawable(resource).mutate();
        icon.setTint(color);
        return icon;
    }

    private void setButtonIcons(Button button, int start, int end) {
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(tintedIcon(start, foreground), null,
                tintedIcon(end, secondary), null);
        button.setCompoundDrawablePadding(dp(10));
    }

    private ImageButton iconButton(int resource, String label, Runnable action) {
        ImageButton button = new ImageButton(this);
        button.setImageDrawable(tintedIcon(resource, foreground));
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setContentDescription(label);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null,
                tile(surface, surface, 24)));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private void addTrailingIcon(LinearLayout row, int resource) {
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(tintedIcon(resource, secondary));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(dp(24), dp(24));
        space.setMarginStart(dp(8));
        row.addView(arrow, space);
    }

    private GridLayout pickerGrid(int columns) {
        GridLayout grid = newGrid(columns);
        grid.setPadding(dp(16), dp(8), dp(16), dp(12));
        return grid;
    }

    private View pickerTile(String name, int resource, boolean selected, Runnable choose) {
        LinearLayout tile = vertical();
        tile.setGravity(Gravity.CENTER);
        tile.setMinimumHeight(dp(88));
        tile.setPadding(dp(8), dp(12), dp(8), dp(12));
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                selected ? tile(activeContainer, activeContainer, 16) : tile(surface, border, 16), null));
        tile.setFocusable(true);
        tile.setSelected(selected);
        tile.setContentDescription(name);
        tile.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
        tile.setOnClickListener(view -> choose.run());
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(tintedIcon(resource, selected ? onActiveContainer : foreground));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        tile.addView(icon, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView label = text(name, 14, selected ? onActiveContainer : foreground, true);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        label.setMaxLines(3);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        append(tile, label, 8);
        return tile;
    }

    private LinearLayout dialogContent() {
        LinearLayout wrapper = vertical();
        wrapper.setPadding(dp(20), dp(12), dp(20), dp(12));
        return wrapper;
    }

    private GridLayout newGrid(int columns) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(columns);
        return grid;
    }

    private void addGridCell(GridLayout grid, View child) {
        GridLayout.LayoutParams size = new GridLayout.LayoutParams();
        size.width = 0;
        size.height = WRAP;
        size.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        size.setGravity(Gravity.FILL);
        size.setMargins(dp(4), dp(4), dp(4), dp(4));
        grid.addView(child, size);
    }

    private EditText input(String value, String hint, int type) {
        EditText input = new EditText(this);
        input.setInputType(type);
        input.setMinHeight(dp(48));
        input.setTextSize(16);
        input.setTextColor(foreground);
        input.setHintTextColor(secondary);
        input.setText(value);
        input.setHint(hint);
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        StateListDrawable outline = new StateListDrawable();
        GradientDrawable focused = tile(surface, action, 8);
        focused.setStroke(dp(2), action);
        outline.addState(new int[]{android.R.attr.state_focused}, focused);
        outline.addState(new int[]{}, tile(surface, border, 8));
        input.setBackground(outline);
        return input;
    }

    private void label(LinearLayout parent, String value, View field, int marginTop) {
        TextView label = text(value, 14, secondary, true);
        field.setId(View.generateViewId());
        label.setLabelFor(field.getId());
        append(parent, label, marginTop);
        append(parent, field, 5);
    }

    private GradientDrawable tile(int fill, int stroke, int radius) {
        GradientDrawable tile = new GradientDrawable();
        tile.setColor(fill);
        tile.setStroke(dp(1), stroke);
        tile.setCornerRadius(dp(radius));
        return tile;
    }

    private void message(String value) {
        Toast.makeText(this, value, Toast.LENGTH_SHORT).show();
    }

    private void hideKeyboard(View field) {
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String money(BigDecimal amount) {
        NumberFormat format = NumberFormat.getNumberInstance(ZH);
        format.setMaximumFractionDigits(2);
        return format.format(amount);
    }

    private static final class HistoryRow {
        final LocalDate date;
        final Entry entry;

        HistoryRow(LocalDate date, Entry entry) {
            this.date = date;
            this.entry = entry;
        }
    }

    private class EntryRows extends BaseAdapter {
        private final List<HistoryRow> rows = new ArrayList<>();
        private final boolean addDates;

        EntryRows(List<Entry> entries, boolean addDates) {
            this.addDates = addDates;
            LocalDate priorDate = null;
            for (Entry entry : entries) {
                if (!entry.date.equals(priorDate)) {
                    rows.add(new HistoryRow(entry.date, null));
                    priorDate = entry.date;
                }
                rows.add(new HistoryRow(entry.date, entry));
            }
        }

        @Override public int getViewTypeCount() { return 2; }
        @Override public boolean areAllItemsEnabled() { return addDates; }
        @Override public boolean isEnabled(int position) { return addDates || getItem(position).entry != null; }
        @Override public int getItemViewType(int position) { return getItem(position).entry == null ? 0 : 1; }
        @Override public int getCount() { return rows.size(); }
        @Override public HistoryRow getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            HistoryRow record = getItem(position);
            if (record.entry == null) {
                LinearLayout line = recycled instanceof LinearLayout ? (LinearLayout) recycled : horizontal();
                if (line.getChildCount() == 0) {
                    line.setMinimumHeight(dp(48));
                    line.setPadding(dp(12), 0, dp(12), 0);
                    line.addView(text("", 15, secondary, true), new LinearLayout.LayoutParams(0, WRAP, 1));
                    if (addDates) addTrailingIcon(line, R.drawable.icon_add);
                }
                ((TextView) line.getChildAt(0)).setText(DAY.format(record.date));
                line.setContentDescription(DATE.format(record.date) + (addDates ? "，新增記錄" : ""));
                return line;
            }
            EntryRow row = recycled instanceof EntryRow ? (EntryRow) recycled : new EntryRow();
            Entry entry = record.entry;
            String description = entry.note.trim().isEmpty() ? entry.category : entry.note;
            row.name.setText(description.isEmpty() ? entry.type : description);
            String category = entry.category.isEmpty() ? entry.type : entry.category;
            row.detail.setText("支出".equals(entry.type) ? category.trim() : category.trim() + "  ·  " + entry.type);
            boolean foreign = !Currencies.TWD.equals(entry.currency);
            row.amount.setText((foreign ? entry.currency + " " : "NT$ ") + money(BigDecimal.valueOf(entry.amount, 2)));
            BigDecimal estimated = entry.twdAmount();
            row.equivalent.setVisibility(foreign ? View.VISIBLE : View.GONE);
            row.equivalent.setText(estimated == null ? "約當台幣待換算" : "約 NT$ " + money(estimated));
            return row;
        }
    }

    private final class EntryRow extends FrameLayout {
        final TextView name;
        final TextView detail;
        final TextView amount;
        final TextView equivalent;

        EntryRow() {
            super(MainActivity.this);
            setPadding(0, dp(3), 0, dp(3));
            LinearLayout row = horizontal();
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(tile(surface, border, 12));
            LinearLayout descriptions = vertical();
            name = text("", 17, foreground, true);
            detail = text("", 13, secondary, false);
            append(descriptions, name, 0);
            append(descriptions, detail, 3);
            row.addView(descriptions, new LinearLayout.LayoutParams(0, WRAP, 1));
            amount = text("", 18, foreground, true);
            equivalent = text("", 13, secondary, false);
            LinearLayout values = vertical();
            values.setGravity(Gravity.END);
            values.setPadding(dp(10), 0, 0, 0);
            values.addView(amount, new LinearLayout.LayoutParams(WRAP, WRAP));
            values.addView(equivalent, new LinearLayout.LayoutParams(WRAP, WRAP));
            row.addView(values, new LinearLayout.LayoutParams(WRAP, WRAP));
            addTrailingIcon(row, R.drawable.icon_next);
            addView(row, new FrameLayout.LayoutParams(MATCH, WRAP));
        }
    }

    private final class Editor {
        final Bundle original;
        final long id;
        final boolean topLevel;
        LocalDate date;
        String category;
        final String account;
        final String type;
        final long fee;
        String currency;
        FxQuote quote;
        boolean fetching;
        final EditText amount;
        final EditText note;
        final Button categoryButton;
        final Button currencyButton;
        final TextView equivalent;
        final LinearLayout keypad;

        Editor(Bundle values, Bundle original) {
            this.original = original == null ? new Bundle(values) : original;
            id = values.getLong("id");
            topLevel = values.getBoolean("topLevel");
            date = LocalDate.parse(values.getString("date"));
            category = values.getString("category", "");
            account = values.getString("account", "");
            type = values.getString("type", "支出");
            fee = Entry.cents(values.getString("fee", "0"));
            currency = values.getString("currency", Currencies.fromAccount(account));
            if (values.containsKey("fxRate") && values.containsKey("fxDate")) {
                quote = new FxQuote(new BigDecimal(values.getString("fxRate")),
                        LocalDate.parse(values.getString("fxDate")));
            }

            LinearLayout page = page();
            if (topLevel) {
                append(page, pageTitle("新增"), 0);
            } else {
                append(page, subpageTitle(id == 0 ? "新增記錄" : "編輯記錄", "返回", () -> leaveEditor()), 0);
            }

            ScrollView scroller = new ScrollView(MainActivity.this);
            scroller.setClipToPadding(false);
            LinearLayout fields = vertical();
            fields.setPadding(0, dp(14), 0, dp(12));
            scroller.addView(fields, new ScrollView.LayoutParams(MATCH, WRAP));
            page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));

            Button dateButton = fieldButton(DATE.format(date));
            setButtonIcons(dateButton, 0, R.drawable.icon_expand);
            dateButton.setOnClickListener(view -> {
                closeKeypad();
                hideKeyboard(dateButton);
                chooseDate("消費日期", date, selected -> {
                    if (date.equals(selected)) return;
                    date = selected;
                    dateButton.setText(DATE.format(date));
                    quote = null;
                    loadQuote();
                });
            });
            label(fields, "消費日期", dateButton, 0);

            amount = input(values.getString("amount", ""), "0",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            amount.setSingleLine(true);
            amount.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
            amount.setTextSize(32);
            amount.setShowSoftInputOnFocus(false);
            amount.setSelectAllOnFocus(true);
            label(fields, "金額", amount, 14);
            keypad = createKeypad();
            keypad.setVisibility(View.GONE);
            append(fields, keypad, 6);
            amount.setOnFocusChangeListener((view, focused) -> {
                if (focused) {
                    hideKeyboard(amount);
                    keypad.setVisibility(View.VISIBLE);
                }
            });
            amount.setOnClickListener(view -> keypad.setVisibility(View.VISIBLE));
            amount.setOnKeyListener((view, keyCode, event) -> {
                if (keyCode != KeyEvent.KEYCODE_ENTER && keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
                if (event.getAction() == KeyEvent.ACTION_UP) finishAmount();
                return true;
            });

            categoryButton = fieldButton(category.trim().isEmpty() ? "選擇類別" : category.trim());
            setButtonIcons(categoryButton, 0, R.drawable.icon_next);
            categoryButton.setOnClickListener(view -> openCategory());
            label(fields, "類別", categoryButton, 13);

            note = input(values.getString("note", ""), "選填", InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            note.setOnFocusChangeListener((view, focused) -> { if (focused) closeKeypad(); });
            label(fields, "備註", note, 13);

            currencyButton = fieldButton(Currencies.label(currency));
            setButtonIcons(currencyButton, 0, R.drawable.icon_next);
            currencyButton.setOnClickListener(view -> {
                closeKeypad();
                hideKeyboard(note);
                chooseCurrency();
            });
            label(fields, "幣別", currencyButton, 13);
            equivalent = text("", 14, secondary, false);
            equivalent.setPadding(dp(8), dp(8), dp(8), dp(8));
            equivalent.setOnClickListener(view -> {
                if (quote == null && !fetching) loadQuote();
            });
            append(fields, equivalent, 4);
            amount.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                    amount.setError(null);
                    displayQuote();
                }
                @Override public void afterTextChanged(Editable text) {}
            });

            Button save = button("儲存", true);
            save.setOnClickListener(view -> save(false));
            if (id == 0) {
                LinearLayout actions = horizontal();
                actions.addView(save, new LinearLayout.LayoutParams(0, WRAP, 1));
                Button next = button("下一筆", false);
                next.setContentDescription("下一筆，儲存後繼續新增");
                setButtonIcons(next, 0, R.drawable.icon_next);
                next.setOnClickListener(view -> save(true));
                LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, WRAP, 1);
                space.setMarginStart(dp(8));
                actions.addView(next, space);
                append(page, actions, 5);
            } else {
                append(page, save, 5);
            }
            showPage(page, topLevel);
            amount.requestFocus();
            scroller.post(() -> { if (amount.hasFocus()) scroller.scrollTo(0, 0); });
            if (quote == null) loadQuote();
            else displayQuote();
        }

        private void openCategory() {
            closeKeypad();
            hideKeyboard(amount);
            List<Category> choices = ledger.categories();
            String selected = category.trim();
            if (!selected.isEmpty() && choices.stream().noneMatch(choice -> choice.name.equalsIgnoreCase(selected))) {
                choices.add(new Category(selected, 5));
            }
            if (choices.isEmpty()) {
                message("請到設定新增交易類別。");
                return;
            }
            GridLayout grid = pickerGrid(3);
            ScrollView scroller = new ScrollView(MainActivity.this);
            scroller.addView(grid);
            AlertDialog dialog = new AlertDialog.Builder(MainActivity.this).setTitle("選擇類別")
                    .setView(scroller).setNegativeButton("取消", null).create();
            for (Category choice : choices) {
                addGridCell(grid, pickerTile(choice.name, Category.ICONS[choice.icon],
                        choice.name.equalsIgnoreCase(selected), () -> {
                    category = choice.name;
                    categoryButton.setText(category);
                    categoryButton.setError(null);
                    dialog.dismiss();
                }));
            }
            dialog.show();
        }

        private void chooseCurrency() {
            List<String> primary = Arrays.asList(Currencies.TWD, "USD", "EUR");
            String[] labels = {Currencies.label(Currencies.TWD), Currencies.label("USD"), Currencies.label("EUR"),
                    primary.contains(currency) ? "其他幣別" : "其他幣別 · " + currency};
            new AlertDialog.Builder(MainActivity.this).setTitle("選擇幣別")
                    .setSingleChoiceItems(labels, primary.contains(currency) ? primary.indexOf(currency) : 3,
                            (dialog, index) -> {
                        dialog.dismiss();
                        if (index == 3) searchCurrencies();
                        else selectCurrency(primary.get(index));
                    })
                    .setNegativeButton("取消", null).show();
        }

        private void searchCurrencies() {
            LinearLayout wrapper = dialogContent();
            EditText search = input("", "搜尋名稱或代碼，例如 JPY", InputType.TYPE_CLASS_TEXT);
            search.setSingleLine(true);
            append(wrapper, search, 0);
            List<String> codes = Currencies.otherCodes();
            List<String> visible = new ArrayList<>();
            ArrayAdapter<String> adapter = new ArrayAdapter<>(MainActivity.this,
                    android.R.layout.simple_list_item_single_choice, new ArrayList<>());
            ListView list = new ListView(MainActivity.this);
            list.setAdapter(adapter);
            list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
            wrapper.addView(list, new LinearLayout.LayoutParams(MATCH, dp(280)));
            AlertDialog dialog = new AlertDialog.Builder(MainActivity.this).setTitle("其他幣別")
                    .setView(wrapper).setNegativeButton("取消", null).create();
            Consumer<String> filter = query -> {
                String token = query.trim().toLowerCase(Locale.ROOT);
                visible.clear();
                adapter.setNotifyOnChange(false);
                adapter.clear();
                for (String code : codes) {
                    String label = Currencies.label(code);
                    if (label.toLowerCase(Locale.ROOT).contains(token)) {
                        visible.add(code);
                        adapter.add(label);
                    }
                }
                adapter.notifyDataSetChanged();
                list.clearChoices();
                if (visible.contains(currency)) list.setItemChecked(visible.indexOf(currency), true);
            };
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                    filter.accept(text.toString());
                }
                @Override public void afterTextChanged(Editable text) {}
            });
            list.setOnItemClickListener((items, item, position, id) -> {
                selectCurrency(visible.get(position));
                dialog.dismiss();
            });
            filter.accept("");
            dialog.show();
        }

        private void selectCurrency(String selected) {
            if (selected.equals(currency)) return;
            currency = selected;
            quote = null;
            currencyButton.setText(Currencies.label(currency));
            loadQuote();
        }

        private void loadQuote() {
            fetching = !Currencies.TWD.equals(currency);
            displayQuote();
            if (!fetching) return;
            String requestedCurrency = currency;
            LocalDate requestedDate = date;
            requestQuote(requestedCurrency, requestedDate, result -> {
                if (editor != this || !currency.equals(requestedCurrency) || !date.equals(requestedDate)) return;
                quote = result;
                fetching = false;
                displayQuote();
            });
        }

        private void displayQuote() {
            equivalent.setVisibility(Currencies.TWD.equals(currency) ? View.GONE : View.VISIBLE);
            if (Currencies.TWD.equals(currency)) return;
            if (fetching) {
                equivalent.setText("正在查詢約當台幣");
            } else if (quote == null) {
                equivalent.setText("約當台幣待換算 · 點此重試");
            } else {
                String rate = "Frankfurter · " + quote.quotedOn;
                try {
                    BigDecimal value = new BigDecimal(AmountCalculation.evaluate(amount.getText().toString()));
                    equivalent.setText("約 NT$ " + money(value.multiply(quote.rate).setScale(2, RoundingMode.HALF_UP))
                            + "\n" + rate);
                } catch (IllegalArgumentException | ArithmeticException incomplete) {
                    equivalent.setText("1 " + currency + " ≈ NT$ " + quote.rate.toPlainString() + "\n" + rate);
                }
            }
        }

        private LinearLayout createKeypad() {
            LinearLayout keypad = vertical();
            keypad.setPadding(dp(6), dp(2), dp(6), dp(6));
            keypad.setBackground(tile(background, border, 12));
            String[][] rows = {{"1", "2", "3", "+"}, {"4", "5", "6", "−"}, {"7", "8", "9", "×"},
                    {".", "0", "=", "÷"}, {"AC", "退格", "完成"}};
            int keyHeight = Math.max(dp(58), dp(12) + Math.round(android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_SP, 35, getResources().getDisplayMetrics())));
            for (String[] keys : rows) {
                LinearLayout row = horizontal();
                for (int index = 0; index < keys.length; index++) {
                    String key = keys[index];
                    View button;
                    if ("退格".equals(key)) {
                        ImageButton erase = iconButton(R.drawable.key_backspace, "退格", () -> enterKey(key));
                        erase.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                                tile(surface, border, 16), null));
                        button = erase;
                    } else {
                        Button keyView = button(key, "完成".equals(key));
                        keyView.setTextSize("完成".equals(key) || "AC".equals(key) ? 19 : 28);
                        keyView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                        keyView.setIncludeFontPadding(false);
                        keyView.setPadding(dp(3), dp(6), dp(3), dp(6));
                        keyView.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                                "完成".equals(key) ? tile(action, action, 16) : tile(surface, border, 16), null));
                        keyView.setContentDescription(keyLabel(key));
                        keyView.setOnClickListener(view -> enterKey(key));
                        button = keyView;
                    }
                    button.setMinimumHeight(dp(58));
                    button.setFocusable(true);
                    LinearLayout.LayoutParams margin = new LinearLayout.LayoutParams(0, keyHeight, 1);
                    if (index != 0) margin.setMarginStart(dp(6));
                    row.addView(button, margin);
                }
                append(keypad, row, 6);
            }
            return keypad;
        }

        private String keyLabel(String key) {
            switch (key) {
                case "AC": return "AC，清除全部";
                case "+": return "加";
                case "−": return "減";
                case "×": return "乘";
                case "÷": return "除";
                case "=": return "等於";
                case ".": return "小數點";
                default: return key;
            }
        }

        private void enterKey(String key) {
            if ("完成".equals(key)) {
                finishAmount();
                return;
            }
            if ("=".equals(key)) {
                calculate();
                return;
            }
            if ("AC".equals(key)) {
                amount.setText("");
                return;
            }
            android.text.Editable value = amount.getText();
            int start = Math.max(0, Math.min(amount.getSelectionStart(), amount.getSelectionEnd()));
            int end = Math.max(start, Math.max(amount.getSelectionStart(), amount.getSelectionEnd()));
            int cursor = start;
            if ("退格".equals(key)) {
                if (end > start) {
                    value.delete(start, end);
                } else if (start > 0) {
                    value.delete(start - 1, start);
                    cursor--;
                }
            } else {
                int lengthBefore = value.length();
                value.replace(start, end, key);
                cursor = end + value.length() - lengthBefore;
            }
            amount.setSelection(Math.max(0, Math.min(cursor, value.length())));
            amount.setError(null);
        }

        private String calculate() {
            try {
                String result = AmountCalculation.evaluate(amount.getText().toString());
                amount.setText(result);
                amount.setSelection(result.length());
                return result;
            } catch (ArithmeticException invalid) {
                amount.setError("請檢查除數和金額大小。");
            } catch (IllegalArgumentException invalid) {
                amount.setError("請輸入有效的金額或算式。");
            }
            return null;
        }

        private void finishAmount() {
            if (calculate() != null) openCategory();
        }

        private void closeKeypad() {
            keypad.setVisibility(View.GONE);
        }

        private void back() {
            if (keypad.getVisibility() == View.VISIBLE) {
                closeKeypad();
                return;
            }
            leaveEditor();
        }

        private void leaveEditor() {
            leave(() -> openScreen(screen == Screen.ANALYSIS ? Screen.ANALYSIS : Screen.RECORDS));
        }

        private void leave(Runnable transition) {
            if (!isDirty()) {
                hideKeyboard(note);
                transition.run();
                return;
            }
            new AlertDialog.Builder(MainActivity.this).setTitle("捨棄未儲存的變更？")
                    .setNegativeButton("繼續編輯", null)
                    .setPositiveButton("捨棄", (dialog, which) -> {
                        hideKeyboard(note);
                        transition.run();
                    }).show();
        }

        private void save(boolean nextEntry) {
            String calculated = calculate();
            if (calculated == null) {
                keypad.setVisibility(View.VISIBLE);
                return;
            }
            if (category.trim().isEmpty()) {
                closeKeypad();
                categoryButton.setError("請選擇類別。");
                categoryButton.requestFocus();
                return;
            }
            String originalCurrency = original.getString("currency", Currencies.fromAccount(account));
            String savedAccount = originalCurrency.equals(currency) ? account
                    : Currencies.TWD.equals(currency) ? DEFAULT_ACCOUNT : currency;
            try {
                ledger.save(new Entry(id, date, type, savedAccount, category, Entry.cents(calculated), fee,
                        note.getText().toString(), currency, quote));
            } catch (RuntimeException failure) {
                message("這筆記錄未能儲存。");
                return;
            }
            hideKeyboard(amount);
            month = YearMonth.from(date);
            BackupJobs.changed(MainActivity.this);
            openScreen(nextEntry ? Screen.ADD : screen == Screen.ANALYSIS ? Screen.ANALYSIS : Screen.RECORDS);
            message(id == 0 ? "已新增記錄。" : "已儲存修改。");
        }

        Bundle snapshot() {
            Bundle values = new Bundle();
            values.putLong("id", id);
            values.putBoolean("topLevel", topLevel);
            values.putString("date", date.toString());
            values.putString("amount", amount.getText().toString());
            values.putString("category", category);
            values.putString("note", note.getText().toString());
            values.putString("account", account);
            values.putString("type", type);
            values.putString("fee", Entry.decimal(fee));
            values.putString("currency", currency);
            if (quote != null) {
                values.putString("fxRate", quote.rate.toPlainString());
                values.putString("fxDate", quote.quotedOn.toString());
            }
            return values;
        }

        private boolean isDirty() {
            Bundle current = snapshot();
            for (String field : Arrays.asList("date", "amount", "category", "note")) {
                if (!java.util.Objects.equals(current.getString(field), original.getString(field))) return true;
            }
            return !currency.equals(original.getString("currency", Currencies.fromAccount(account)));
        }
    }

}
