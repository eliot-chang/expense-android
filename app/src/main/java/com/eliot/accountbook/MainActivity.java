package com.eliot.accountbook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private static final int PICK_CSV = 10;
    private static final int CREATE_CSV = 11;
    private static final int CREATE_BACKUP = 12;
    private static final int CREATE_SAFE_CSV = 13;
    private static final int PICK_BACKUP_ZIP = 14;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int PAGE_INSET = 20;
    private static final int PAGE_VERTICAL_INSET = 14;
    private static final int SECTION_GAP = 16;
    private static final int ROW_GAP = 10;
    private static final Locale ZH = Locale.TAIWAN;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu/MM/dd（E）", ZH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("uuuu 年 M 月", ZH);
    private static final DateTimeFormatter SHORT_MONTH = DateTimeFormatter.ofPattern("uuuu/MM", Locale.ROOT);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M 月 d 日  E", ZH);
    private static final int[] CATEGORY_COLORS = {
            0xffe9c688, 0xff4ab8ae, 0xff7898d2, 0xffd98372, 0xffa1c9af,
            0xffaa8fc6, 0xffd6ad88, 0xff69aab5, 0xffe3aec4, 0xff8b9c72
    };
    private static final String DEFAULT_ACCOUNT = "台幣";

    private enum Screen {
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

    private enum SettingsPage { ROOT, CATEGORIES, DATA, BACKUP, APPEARANCE }

    private Ledger ledger;
    private MaterialIcons materialIcons;
    private ListView recordsList;
    private int recordsPosition;
    private int recordsOffset;
    private LocalDate recordsDate;
    private Editor editor;
    private Screen screen = Screen.RECORDS;
    private YearMonth month = YearMonth.now();
    private String analysisCategory;
    private boolean monthlyTrend;
    private YearMonth trendEnd = YearMonth.now();
    private YearMonth trendStart = trendEnd.minusMonths(12);
    private SettingsPage settingsPage = SettingsPage.ROOT;
    private Appearance.Palette palette;
    private boolean csvBusy;
    private TextView backupStatus;
    private boolean backupConnectedView;
    private boolean backupLinkingView;
    private final SharedPreferences.OnSharedPreferenceChangeListener backupListener = (prefs, key) -> runOnUiThread(() -> {
        if (isDestroyed() || isFinishing() || editor != null) return;
        if (screen == Screen.SETTINGS && settingsPage == SettingsPage.BACKUP) {
            boolean connectedNow = DropboxBackup.connected(this);
            boolean linkingNow = DropboxBackup.isLinking(this);
            if (connectedNow != backupConnectedView || linkingNow != backupLinkingView) {
                showBackupSettings();
                return;
            }
        }
        if (backupStatus != null) updateBackupStatus();
    });
    private final ExecutorService fxExecutor = Executors.newFixedThreadPool(3);
    private final Map<String, List<Consumer<FxQuote>>> fxRequests = new LinkedHashMap<>();
    private final Set<String> attemptedMonthQuotes = new LinkedHashSet<>();

    // Theme tokens + derived tonal helpers
    private int background;
    private int surface;
    private int surfaceElevated;
    private int foreground;
    private int secondary;
    private int border;
    private int hairline;
    private int action;
    private int onAction;
    private int ripple;
    private int navigationSurface;
    private int activeContainer;
    private int onActiveContainer;
    private int danger;

    @Override
    public void onCreate(Bundle state) {
        palette = Appearance.palette(this);
        setTheme(palette.style);
        super.onCreate(state);
        TypedArray colors = obtainStyledAttributes(R.styleable.AppPalette);
        try {
            background = colors.getColor(R.styleable.AppPalette_paletteBackground, 0);
            surface = colors.getColor(R.styleable.AppPalette_paletteSurface, 0);
            foreground = colors.getColor(R.styleable.AppPalette_paletteForeground, 0);
            secondary = colors.getColor(R.styleable.AppPalette_paletteSecondary, 0);
            border = colors.getColor(R.styleable.AppPalette_paletteBorder, 0);
            action = colors.getColor(R.styleable.AppPalette_paletteAction, 0);
            onAction = colors.getColor(R.styleable.AppPalette_paletteOnAction, 0);
            ripple = colors.getColor(R.styleable.AppPalette_paletteRipple, 0);
            navigationSurface = colors.getColor(R.styleable.AppPalette_paletteNavigationSurface, 0);
            activeContainer = colors.getColor(R.styleable.AppPalette_paletteSelectedSurface, 0);
            onActiveContainer = colors.getColor(R.styleable.AppPalette_paletteOnSelected, 0);
        } finally {
            colors.recycle();
        }
        hairline = withAlpha(border, palette == Appearance.Palette.IVORY ? 64 : 52);
        surfaceElevated = blend(surface, foreground, palette == Appearance.Palette.IVORY ? 0.04f : 0.05f);
        danger = palette == Appearance.Palette.IVORY ? 0xFFB3261E : 0xFFE8827C;

        ledger = new Ledger(getApplicationContext());
        materialIcons = new MaterialIcons(this);
        DropboxBackup.preferences(this).registerOnSharedPreferenceChangeListener(backupListener);
        Bundle savedEditor = state == null ? null : state.getBundle("editor");
        if (state != null) {
            String savedScreen = state.getString("screen", Screen.RECORDS.name());
            screen = "ADD".equals(savedScreen) ? Screen.RECORDS : Screen.valueOf(savedScreen);
            recordsPosition = state.getInt("recordsPosition");
            recordsOffset = state.getInt("recordsOffset");
            String anchor = state.getString("recordsDate");
            if (anchor != null) recordsDate = LocalDate.parse(anchor);
            month = YearMonth.parse(state.getString("month", month.toString()));
            analysisCategory = state.getString("analysisCategory");
            monthlyTrend = state.getBoolean("monthlyTrend");
            trendStart = YearMonth.parse(state.getString("trendStart", trendStart.toString()));
            trendEnd = YearMonth.parse(state.getString("trendEnd", trendEnd.toString()));
            settingsPage = SettingsPage.valueOf(state.getString("settingsPage",
                    state.getBoolean("managingCategories") ? SettingsPage.CATEGORIES.name() : SettingsPage.ROOT.name()));
        }
        if (state == null) {
            recordsDate = LocalDate.now();
            if (Appearance.takeAppearanceReturn(this)) {
                screen = Screen.SETTINGS;
                settingsPage = SettingsPage.APPEARANCE;
            } else if (DropboxBackup.takeBackupReturn(this)) {
                screen = Screen.SETTINGS;
                settingsPage = SettingsPage.BACKUP;
            }
        }
        if (savedEditor == null) {
            renderScreen();
        } else {
            editor = new Editor(savedEditor, state.getBundle("original"));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (editor == null && DropboxBackup.takeBackupReturn(this)) {
            screen = Screen.SETTINGS;
            settingsPage = SettingsPage.BACKUP;
            showSettings();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        rememberRecordPosition();
        state.putString("screen", screen.name());
        state.putInt("recordsPosition", recordsPosition);
        state.putInt("recordsOffset", recordsOffset);
        if (recordsDate != null) state.putString("recordsDate", recordsDate.toString());
        state.putString("month", month.toString());
        state.putString("analysisCategory", analysisCategory);
        state.putBoolean("monthlyTrend", monthlyTrend);
        state.putString("trendStart", trendStart.toString());
        state.putString("trendEnd", trendEnd.toString());
        state.putString("settingsPage", settingsPage.name());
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
        } else if (screen == Screen.ANALYSIS && monthlyTrend) {
            closeMonthlyTrend();
        } else if (screen == Screen.SETTINGS && settingsPage != SettingsPage.ROOT) {
            openSettings(SettingsPage.ROOT);
        } else if (screen != Screen.RECORDS) {
            openScreen(Screen.RECORDS);
        } else {
            super.onBackPressed();
        }
    }

    private void openScreen(Screen next) {
        rememberRecordPosition();
        attemptedMonthQuotes.clear();
        if (next != Screen.ANALYSIS) {
            analysisCategory = null;
            monthlyTrend = false;
        }
        if (next != Screen.SETTINGS) {
            settingsPage = SettingsPage.ROOT;
            backupStatus = null;
        }
        screen = next;
        editor = null;
        renderScreen();
    }

    private void renderScreen() {
        switch (screen) {
            case RECORDS: showRecords(); break;
            case ANALYSIS: showAnalysis(); break;
            case SETTINGS: showSettings(); break;
        }
    }

    // -------------------------------------------------------------------------
    // Records Screen
    // -------------------------------------------------------------------------

    private void showRecords() {
        rememberRecordPosition();
        LinearLayout page = page();
        append(page, pageTitle("記錄"), 0);
        List<Entry> entries = ledger.inMonth(month);
        MonthlySummary summary = MonthlySummary.spending(entries);
        Map<String, String> iconMap = ledger.categoryIconMap();
        appendMonthlyOverview(page, summary);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setClipToPadding(false);
        list.setPadding(0, dp(4), 0, dp(16));
        EntryRows rows = new EntryRows(entries, month, summary.days, iconMap);
        list.setAdapter(rows);
        list.setOnItemClickListener((items, view, position, id) -> {
            HistoryRow row = rows.getItem(position);
            showEditor(row.entry, row.date);
        });
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(MATCH, 0, 1);
        listParams.topMargin = dp(8);
        page.addView(list, listParams);
        showPage(page, true);
        recordsList = list;
        if (recordsDate != null) {
            recordsPosition = rows.positionOf(recordsDate);
            recordsOffset = 0;
            recordsDate = null;
        }
        list.setSelectionFromTop(Math.min(recordsPosition, rows.getCount() - 1), recordsOffset);
        refreshPendingQuotes(entries);
    }

    private void rememberRecordPosition() {
        if (recordsList == null || !recordsList.isAttachedToWindow()) return;
        recordsPosition = recordsList.getFirstVisiblePosition();
        View row = recordsList.getChildAt(0);
        recordsOffset = row == null ? 0 : row.getTop();
    }

    private LinearLayout monthControls() {
        LinearLayout bar = horizontal();
        bar.setBackground(pillSurface(surface, hairline, 16));
        bar.setPadding(dp(4), dp(2), dp(4), dp(2));

        ImageButton previous = iconButton(R.drawable.icon_previous, "上個月",
                () -> changeMonth(month.minusMonths(1)));
        bar.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));

        Button label = new Button(this);
        label.setText(MONTH.format(month));
        label.setAllCaps(false);
        label.setTextSize(16);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextColor(foreground);
        label.setGravity(Gravity.CENTER);
        label.setMinHeight(dp(48));
        label.setMinimumHeight(dp(48));
        label.setPadding(dp(8), 0, dp(8), 0);
        label.setStateListAnimator(null);
        label.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null, tile(surface, surface, 12)));
        setButtonIcons(label, 0, R.drawable.icon_expand);
        label.setContentDescription(MONTH.format(month) + "，選擇月份");
        label.setOnClickListener(view -> chooseMonth());
        bar.addView(label, new LinearLayout.LayoutParams(0, WRAP, 1));

        ImageButton next = iconButton(R.drawable.icon_next, "下個月",
                () -> changeMonth(month.plusMonths(1)));
        bar.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return bar;
    }

    private void changeMonth(YearMonth selected) {
        recordsList = null;
        recordsPosition = 0;
        recordsOffset = 0;
        recordsDate = LocalDate.now();
        month = selected;
        analysisCategory = null;
        attemptedMonthQuotes.clear();
        renderScreen();
    }

    private void chooseMonth() {
        chooseMonth("選擇月份", month, this::changeMonth);
    }

    private void chooseMonth(String title, YearMonth initial, Consumer<YearMonth> choose) {
        int[] year = {initial.getYear()};
        LinearLayout wrapper = dialogContent();
        LinearLayout heading = horizontal();
        TextView value = tabular(text(year[0] + " 年", 20, foreground, true));
        value.setGravity(Gravity.CENTER);
        ImageButton previous = iconButton(R.drawable.icon_previous, "上一年",
                () -> value.setText(--year[0] + " 年"));
        ImageButton next = iconButton(R.drawable.icon_next, "下一年",
                () -> value.setText(++year[0] + " 年"));
        heading.addView(previous, new LinearLayout.LayoutParams(dp(48), dp(48)));
        heading.addView(value, new LinearLayout.LayoutParams(0, WRAP, 1));
        heading.addView(next, new LinearLayout.LayoutParams(dp(48), dp(48)));
        append(wrapper, heading, 0);
        GridLayout grid = newGrid(3);
        append(wrapper, grid, 10);
        AlertDialog dialog = alert(title).setView(wrapper)
                .setNegativeButton("取消", null).create();
        for (int number = 1; number <= 12; number++) {
            int selectedMonth = number;
            boolean active = year[0] == initial.getYear() && number == initial.getMonthValue();
            Button cell = button(number + " 月", active);
            cell.setOnClickListener(view -> {
                dialog.dismiss();
                choose.accept(YearMonth.of(year[0], selectedMonth));
            });
            addGridCell(grid, cell);
        }
        dialog.show();
    }

    // -------------------------------------------------------------------------
    // Analysis & Monthly Trend Screens
    // -------------------------------------------------------------------------

    private void showAnalysis() {
        if (analysisCategory != null) {
            showCategoryDetails();
            return;
        }
        if (monthlyTrend) {
            showMonthlyTrend();
            return;
        }
        LinearLayout page = page();
        append(page, titleBar("分析", null, headerAction("支出趨勢", () -> {
            monthlyTrend = true;
            showMonthlyTrend();
        })), 0);
        List<Entry> entries = ledger.inMonth(month);
        MonthlySummary summary = MonthlySummary.spending(entries);
        Map<String, String> iconMap = ledger.categoryIconMap();
        appendMonthlyOverview(page, summary);
        LinearLayout report = vertical();
        report.setPadding(0, 0, 0, dp(16));
        ScrollView scroller = new ScrollView(this);
        scroller.addView(report);
        LinearLayout.LayoutParams body = new LinearLayout.LayoutParams(MATCH, 0, 1);
        body.topMargin = dp(ROW_GAP);
        page.addView(scroller, body);
        append(report, categoryChart(summary, "支出類別", "本月支出", iconMap), 0);
        append(report, dailyChart(summary, entries), SECTION_GAP);
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private void appendMonthlyOverview(LinearLayout page, MonthlySummary summary) {
        append(page, monthControls(), ROW_GAP);
        append(page, spendingTotal(summary, "本月支出", null), ROW_GAP);
    }

    private void closeMonthlyTrend() {
        monthlyTrend = false;
        showAnalysis();
    }

    private void showMonthlyTrend() {
        LinearLayout page = page();
        append(page, subpageTitle("每月支出趨勢", "返回分析", this::closeMonthlyTrend), 0);
        Button range = fieldButton(trendRangeLabel());
        range.setContentDescription("選擇查詢區間，" + trendRangeLabel());
        setButtonIcons(range, 0, R.drawable.icon_expand);
        range.setOnClickListener(view -> chooseTrendRange());
        append(page, range, ROW_GAP);

        ScrollView scroller = new ScrollView(this);
        LinearLayout report = vertical();
        report.setPadding(0, 0, 0, dp(16));
        scroller.addView(report);
        page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));
        List<Entry> entries = ledger.inMonths(trendStart, trendEnd);
        MonthlySummary summary = MonthlySummary.spending(entries);
        Map<String, String> iconMap = ledger.categoryIconMap();
        long monthsCount = ChronoUnit.MONTHS.between(trendStart, trendEnd) + 1;
        BigDecimal monthlyAvg = monthsCount > 0
                ? summary.expense.divide(BigDecimal.valueOf(monthsCount), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        String avgLabel = "月均 " + (summary.converted ? "約 " : "") + "NT$ " + money(monthlyAvg);
        append(report, spendingTotal(summary, "區間總支出", avgLabel), 12);
        append(report, monthlyChart(summary), 14);
        append(report, categoryChart(summary, "區間分類支出", "區間支出", iconMap), 14);
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private String trendRangeLabel() {
        return SHORT_MONTH.format(trendStart) + " — " + SHORT_MONTH.format(trendEnd);
    }

    private void chooseTrendRange() {
        LinearLayout wrapper = dialogContent();
        YearMonth[] range = {trendStart, trendEnd};
        Button start = fieldButton(MONTH.format(range[0]));
        Button end = fieldButton(MONTH.format(range[1]));
        setButtonIcons(start, 0, R.drawable.icon_expand);
        setButtonIcons(end, 0, R.drawable.icon_expand);
        label(wrapper, "起始月份", start, 0);
        label(wrapper, "結束月份", end, 12);
        start.setOnClickListener(view -> chooseMonth("選擇起始月份", range[0], selected -> {
            range[0] = selected;
            start.setText(MONTH.format(selected));
        }));
        end.setOnClickListener(view -> chooseMonth("選擇結束月份", range[1], selected -> {
            range[1] = selected;
            end.setText(MONTH.format(selected));
        }));
        AlertDialog dialog = alert("查詢區間").setView(wrapper)
                .setNegativeButton("取消", null).setPositiveButton("套用", null).create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (range[1].isBefore(range[0])) {
                end.setError("結束月份須等於或晚於起始月份。");
                return;
            }
            trendStart = range[0];
            trendEnd = range[1];
            attemptedMonthQuotes.clear();
            dialog.dismiss();
            showMonthlyTrend();
        }));
        dialog.show();
    }

    private View monthlyChart(MonthlySummary summary) {
        LinearLayout card = cardContainer(20);
        append(card, text("每月趨勢（NT$）", 16, foreground, true), 0);
        YearMonth first = trendStart;
        int count = Math.toIntExact(ChronoUnit.MONTHS.between(first, trendEnd) + 1);
        double[] values = new double[count];
        String[] labels = new String[count];
        for (int index = 0; index < count; index++) {
            YearMonth selected = first.plusMonths(index);
            values[index] = summary.months.getOrDefault(selected, BigDecimal.ZERO).doubleValue();
            labels[index] = selected.getYear() + "/" + selected.getMonthValue();
        }
        TextView readout = tabular(text("點按長條查看當月金額", 13, secondary, false));
        readout.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        append(card, readout, 4);
        SpendingBars bars = new SpendingBars(this, values, labels, "每月支出柱狀圖，橫軸為月份，縱軸為新台幣金額",
                secondary, border, action, index -> {
                    YearMonth selected = first.plusMonths(index);
                    readout.setTextColor(action);
                    readout.setText(MONTH.format(selected) + "  ·  NT$ "
                            + money(summary.months.getOrDefault(selected, BigDecimal.ZERO)));
                });
        LinearLayout.LayoutParams chartParams = new LinearLayout.LayoutParams(MATCH, dp(212));
        chartParams.topMargin = dp(8);
        card.addView(bars, chartParams);
        return card;
    }

    private void showCategoryDetails() {
        LinearLayout page = page();
        append(page, subpageTitle(categoryLabel(analysisCategory), monthlyTrend ? "返回每月支出趨勢" : "返回分析", () -> {
            analysisCategory = null;
            showAnalysis();
        }), 0);
        TextView period = text(monthlyTrend ? trendRangeLabel() : MONTH.format(month), 14, secondary, false);
        period.setGravity(Gravity.CENTER);
        append(page, period, 2);
        List<Entry> entries = new ArrayList<>();
        List<Entry> source = monthlyTrend ? ledger.inMonths(trendStart, trendEnd) : ledger.inMonth(month);
        for (Entry entry : source) {
            if ("支出".equals(entry.type) && entry.category.trim().equals(analysisCategory)) entries.add(entry);
        }
        MonthlySummary summary = MonthlySummary.spending(entries);
        append(page, spendingTotal(summary, "類別支出", entries.size() + " 筆記錄"), 10);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        if (entries.isEmpty()) list.addFooterView(emptyMessage("這個類別沒有記錄"), null, false);
        list.setAdapter(new EntryRows(entries, null, summary.days, ledger.categoryIconMap()));
        list.setOnItemClickListener((items, item, position, id) -> {
            HistoryRow row = (HistoryRow) items.getItemAtPosition(position);
            if (row != null && row.entry != null) showEditor(row.entry, row.date);
        });
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(MATCH, 0, 1);
        listParams.topMargin = dp(8);
        page.addView(list, listParams);
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private View spendingTotal(MonthlySummary summary, String label, String badgeText) {
        LinearLayout card = vertical();
        card.setBackground(heroCardBackground());
        card.setPadding(dp(18), dp(14), dp(18), dp(14));

        LinearLayout top = horizontal();
        TextView caption = text(label, 13, withAlpha(onActiveContainer, 210), true);
        top.addView(caption, new LinearLayout.LayoutParams(0, WRAP, 1));
        if (badgeText != null && !badgeText.isEmpty()) {
            TextView pill = tabular(text(badgeText, 12, onActiveContainer, true));
            pill.setBackground(pillSurface(withAlpha(background, 56), withAlpha(onActiveContainer, 45), 99));
            pill.setPadding(dp(10), dp(4), dp(10), dp(4));
            top.addView(pill, new LinearLayout.LayoutParams(WRAP, WRAP));
        }
        append(card, top, 0);

        TextView figure = tabular(text((summary.converted ? "約 " : "") + "NT$ " + money(summary.expense),
                30, onActiveContainer, false));
        figure.setTypeface(Typeface.DEFAULT_BOLD);
        append(card, figure, 4);

        if (summary.pending != 0) {
            TextView pending = text(summary.pending + " 筆外幣待換算", 12, withAlpha(onActiveContainer, 220), false);
            append(card, pending, 4);
        }
        return card;
    }

    private View categoryChart(MonthlySummary summary, String title, String centerLabel,
                               Map<String, String> iconMap) {
        LinearLayout card = cardContainer(20);
        append(card, text(title, 17, foreground, true), 0);
        if (summary.categories.isEmpty()) {
            append(card, text("這段期間還沒有可分析的支出", 15, secondary, false), 14);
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
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH, dp(224));
            size.topMargin = dp(8);
            size.bottomMargin = dp(6);
            String centerTotal = (summary.converted ? "約 " : "") + "NT$ " + money(positiveTotal);
            card.addView(new SpendingPie(this, sweeps, colors, surface, secondary, foreground,
                    centerLabel, centerTotal,
                    index -> openCategoryDetails(categories.get(index).getKey())), size);
        }
        for (int index = 0; index < categories.size(); index++) {
            Map.Entry<String, BigDecimal> category = categories.get(index);
            BigDecimal value = category.getValue();
            float ratio = value.signum() > 0 && positiveTotal.signum() > 0
                    ? value.divide(positiveTotal, 4, RoundingMode.HALF_UP).floatValue() : 0f;
            String share = value.signum() > 0 && positiveTotal.signum() > 0
                    ? value.multiply(BigDecimal.valueOf(100))
                    .divide(positiveTotal, 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%" : "";
            String iconKey = iconFor(iconMap, category.getKey());
            if (index > 0) append(card, hairlineDivider(), 2);
            append(card, categoryLine(category.getKey(), iconKey, value, share, ratio, categoryColor(index)), 2);
        }
        return card;
    }

    private int categoryColor(int index) {
        int color = index < CATEGORY_COLORS.length ? CATEGORY_COLORS[index]
                : Color.HSVToColor(new float[]{(index * 137.5f) % 360, .60f, .93f});
        if (palette != Appearance.Palette.IVORY) return color;
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] *= .62f;
        return Color.HSVToColor(hsv);
    }

    private static String categoryLabel(String name) { return name.isEmpty() ? "未分類" : name; }

    private void openCategoryDetails(String category) {
        analysisCategory = category;
        showCategoryDetails();
    }

    private LinearLayout categoryLine(String category, String iconKey, BigDecimal amount,
                                      String share, float ratio, int color) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(54));
        row.setPadding(dp(2), dp(8), dp(2), dp(8));
        row.setFocusable(true);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null, tile(surface, surface, 10)));
        row.setOnClickListener(view -> openCategoryDetails(category));
        row.setContentDescription(categoryLabel(category) + "，NT$ " + money(amount)
                + (share.isEmpty() ? "" : "，" + share) + "，查看明細");

        FrameLayout badge = categoryBadge(iconKey, color, withAlpha(color, palette == Appearance.Palette.IVORY ? 32 : 38), 34, 18);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        badgeParams.setMarginEnd(dp(12));
        row.addView(badge, badgeParams);

        LinearLayout center = vertical();
        LinearLayout headerLine = horizontal();
        TextView nameView = text(categoryLabel(category), 15, foreground, true);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        headerLine.addView(nameView, new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView valueView = tabular(text("NT$ " + money(amount), 15, foreground, true));
        headerLine.addView(valueView, new LinearLayout.LayoutParams(WRAP, WRAP));
        append(center, headerLine, 0);

        LinearLayout meta = horizontal();
        FrameLayout track = new FrameLayout(this);
        track.setBackground(pillSurface(withAlpha(border, 46), Color.TRANSPARENT, 99));
        View fill = new View(this);
        fill.setBackground(pillSurface(color, Color.TRANSPARENT, 99));
        track.addView(fill, new FrameLayout.LayoutParams(0, dp(4)));
        track.post(() -> {
            int width = Math.max(dp(4), Math.round(track.getWidth() * Math.max(0f, Math.min(1f, ratio))));
            ViewGroup.LayoutParams lp = fill.getLayoutParams();
            lp.width = ratio > 0f ? width : 0;
            fill.setLayoutParams(lp);
        });
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(0, dp(4), 1);
        trackParams.setMarginEnd(dp(10));
        meta.addView(track, trackParams);
        TextView pct = tabular(text(share.isEmpty() ? "—" : share, 12, secondary, false));
        meta.addView(pct, new LinearLayout.LayoutParams(WRAP, WRAP));
        append(center, meta, 5);

        row.addView(center, new LinearLayout.LayoutParams(0, WRAP, 1));
        addTrailingIcon(row, R.drawable.icon_next);
        return row;
    }

    private static final class DailyAverage {
        final int days;
        final boolean converted;
        final int pending;
        final String formatted;

        DailyAverage(int days, boolean converted, int pending, String formatted) {
            this.days = days;
            this.converted = converted;
            this.pending = pending;
            this.formatted = formatted;
        }
    }

    private DailyAverage computeDailyAverage(YearMonth targetMonth, List<Entry> entries) {
        LocalDate today = LocalDate.now();
        int days = targetMonth.isAfter(YearMonth.from(today)) ? 0
                : (targetMonth.equals(YearMonth.from(today)) ? today.getDayOfMonth() : targetMonth.lengthOfMonth());
        if (days <= 0) return new DailyAverage(0, false, 0, "—");
        LocalDate lastDay = targetMonth.atDay(days);
        BigDecimal elapsed = BigDecimal.ZERO;
        boolean converted = false;
        int pending = 0;
        for (Entry entry : entries) {
            if (!"支出".equals(entry.type) || entry.date.isAfter(lastDay)) continue;
            BigDecimal twd = entry.twdAmount();
            if (twd == null) {
                pending++;
                continue;
            }
            converted |= !Currencies.TWD.equals(entry.currency);
            elapsed = elapsed.add(twd);
        }
        String formatted = (converted ? "約 " : "") + "NT$ "
                + money(elapsed.divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP));
        return new DailyAverage(days, converted, pending, formatted);
    }

    private View dailyChart(MonthlySummary summary, List<Entry> entries) {
        LinearLayout card = cardContainer(20);
        LinearLayout head = horizontal();
        head.addView(text("每日支出", 17, foreground, true), new LinearLayout.LayoutParams(0, WRAP, 1));
        YearMonth chartMonth = month;
        DailyAverage avg = computeDailyAverage(chartMonth, entries);
        TextView avgBadge = tabular(text("日均 " + avg.formatted, 13, action, true));
        head.addView(avgBadge, new LinearLayout.LayoutParams(WRAP, WRAP));
        append(card, head, 0);

        TextView selected = tabular(text("點按長條查看當日支出", 13, secondary, false));
        selected.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        append(card, selected, 4);

        double[] values = new double[chartMonth.lengthOfMonth()];
        String[] labels = new String[values.length];
        for (int index = 0; index < values.length; index++) {
            int day = index + 1;
            values[index] = summary.days.getOrDefault(chartMonth.atDay(day), BigDecimal.ZERO).doubleValue();
            labels[index] = Integer.toString(day);
        }
        SpendingBars bars = new SpendingBars(this, values, labels, "每日支出柱狀圖，橫軸為日期，縱軸為新台幣金額",
                secondary, border, action, index -> {
                    int day = index + 1;
                    selected.setTextColor(action);
                    selected.setText(chartMonth.getMonthValue() + " 月 " + day + " 日  ·  NT$ "
                            + money(summary.days.getOrDefault(chartMonth.atDay(day), BigDecimal.ZERO)));
                });
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(MATCH, dp(182));
        barParams.topMargin = dp(8);
        card.addView(bars, barParams);

        String basis = avg.days == 0 ? "這個月尚未開始" : "按已過 " + avg.days + " 天計算（含無支出日）";
        if (avg.pending > 0) basis += "，" + avg.pending + " 筆待換算未計入";
        append(card, text(basis, 12, secondary, false), 8);
        return card;
    }

    // -------------------------------------------------------------------------
    // FX Quotes
    // -------------------------------------------------------------------------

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

    // -------------------------------------------------------------------------
    // Settings & Subpages
    // -------------------------------------------------------------------------

    private void openSettings(SettingsPage destination) {
        backupStatus = null;
        settingsPage = destination;
        showSettings();
    }

    private void showSettings() {
        switch (settingsPage) {
            case CATEGORIES: showCategorySettings(); return;
            case DATA: showDataSettings(); return;
            case BACKUP: showBackupSettings(); return;
            case APPEARANCE: showAppearanceSettings(); return;
            default: break;
        }
        LinearLayout page = page();
        append(page, pageTitle("設定"), 0);
        LinearLayout content = settingsContent(page);

        append(content, sectionHeader("個人化"), 8);
        LinearLayout personalCard = groupedCard();
        addMenuRow(personalCard, "symbols_outlined:category", "交易類別", "新增、排序與自訂圖示",
                () -> openSettings(SettingsPage.CATEGORIES), false);
        addMenuRow(personalCard, "symbols_outlined:palette", "外觀", palette.label + " · " + Appearance.launcher(this).label,
                () -> openSettings(SettingsPage.APPEARANCE), true);
        append(content, personalCard, 6);

        append(content, sectionHeader("帳本與同步"), 18);
        LinearLayout dataCard = groupedCard();
        addMenuRow(dataCard, "symbols_outlined:swap_horiz", "資料管理", "ZIP 完整備份還原、CSV 匯入與安全匯出",
                () -> openSettings(SettingsPage.DATA), false);
        addMenuRow(dataCard, "symbols_outlined:cloud_done", "雲端備份",
                DropboxBackup.connected(this) ? "Dropbox 已連結" : "尚未連結 Dropbox",
                () -> openSettings(SettingsPage.BACKUP), true);
        append(content, dataCard, 6);

        TextView version = text("版本 " + versionName() + "  ·  更新日期 " + getString(R.string.release_date),
                13, secondary, false);
        version.setGravity(Gravity.CENTER);
        append(content, version, 22);
        showPage(page, true);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException unavailable) {
            return "—";
        }
    }

    private LinearLayout settingsContent(LinearLayout page) {
        ScrollView scroller = new ScrollView(this);
        LinearLayout content = vertical();
        content.setPadding(0, 0, 0, dp(SECTION_GAP));
        scroller.addView(content);
        page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));
        return content;
    }

    private LinearLayout settingsSubpage(String title) {
        LinearLayout page = page();
        append(page, subpageTitle(title, "返回設定", () -> openSettings(SettingsPage.ROOT)), 0);
        return page;
    }

    private void showDataSettings() {
        LinearLayout page = settingsSubpage("資料管理");
        LinearLayout content = settingsContent(page);

        append(content, sectionHeader("完整備份與還原（ZIP）"), 8);
        LinearLayout zipCard = groupedCard();
        addMenuRow(zipCard, "symbols_outlined:folder_zip", "匯出完整備份（ZIP）",
                "同時封存帳本、類別順序與圖示，支援完整還原", this::openBackupFile, false);
        addMenuRow(zipCard, "symbols_outlined:restore", "從完整備份還原（ZIP）",
                "可選擇合併匯入或覆蓋還原交易與類別設定", this::openBackupRestore, true);
        append(content, zipCard, 6);

        append(content, sectionHeader("CSV 匯入與匯出"), 18);
        LinearLayout csvCard = groupedCard();
        addMenuRow(csvCard, "symbols_outlined:upload_file", "匯入 CSV 帳本",
                "相容 Piggy Accounting 7 欄與 10 欄外幣格式（上限 10 MB / 5 萬筆）",
                () -> openCsv(PICK_CSV), false);
        addMenuRow(csvCard, "symbols_outlined:download", "匯出原樣 CSV",
                "保留完整原始內容，供再次匯入或搬移",
                () -> openCsv(CREATE_CSV), true);
        addMenuRow(csvCard, "symbols_outlined:table_view", "匯出試算表安全版 CSV",
                "附 UTF-8 BOM 並自動跳脫 = + - @ 公式前綴，適合 Excel / Sheets",
                () -> openCsv(CREATE_SAFE_CSV), true);
        append(content, csvCard, 6);

        append(content, text("提示：原樣 CSV 與 ZIP 皆保留原始備註供日後還原；若要交由試算表軟體開啟，建議使用「試算表安全版 CSV」。",
                12, secondary, false), 12);
        showPage(page, true);
    }

    private void showBackupSettings() {
        LinearLayout page = settingsSubpage("雲端備份");
        addBackupSettings(settingsContent(page));
        showPage(page, true);
    }

    private void showAppearanceSettings() {
        LinearLayout page = settingsSubpage("外觀");
        LinearLayout content = settingsContent(page);

        append(content, sectionHeader("App 圖示"), 8);
        Appearance.Launcher launcher = Appearance.launcher(this);
        LinearLayout iconCard = groupedCard();
        Appearance.Launcher[] launchers = Appearance.Launcher.values();
        for (int index = 0; index < launchers.length; index++) {
            Appearance.Launcher option = launchers[index];
            if (index > 0) append(iconCard, hairlineDivider(), 0);
            LinearLayout row = appearanceOption(option.label, option == launcher, () -> {
                if (option != launcher) changeLauncher(option);
            });
            row.addView(launcherPreviewView(option), 0, new LinearLayout.LayoutParams(dp(42), dp(42)));
            append(iconCard, row, 0);
        }
        append(content, iconCard, 6);
        append(content, text("更換圖示後會返回桌面，重新開啟 App 時會回到外觀頁。", 12, secondary, false), 8);

        append(content, sectionHeader("介面配色"), 18);
        LinearLayout paletteCard = groupedCard();
        Appearance.Palette[] palettes = Appearance.Palette.values();
        for (int index = 0; index < palettes.length; index++) {
            Appearance.Palette option = palettes[index];
            if (index > 0) append(paletteCard, hairlineDivider(), 0);
            LinearLayout row = appearanceOption(option.label, option == palette, () -> {
                if (option == palette) return;
                Appearance.setPalette(this, option);
                recreate();
            });
            row.addView(paletteSwatchView(option), 0, new LinearLayout.LayoutParams(dp(42), dp(28)));
            append(paletteCard, row, 0);
        }
        append(content, paletteCard, 6);
        showPage(page, true);
    }

    private View launcherPreviewView(Appearance.Launcher option) {
        FrameLayout frame = new FrameLayout(this);
        int bgColor = getColor(option == Appearance.Launcher.COLORFUL
                ? R.color.launcher_colorful_background : R.color.launcher_background);
        frame.setBackground(pillSurface(bgColor, hairline, 12));
        frame.setClipToOutline(true);
        frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        if (option == Appearance.Launcher.COLORFUL) {
            ImageView img = new ImageView(this);
            img.setImageResource(R.drawable.launcher_colorful);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = dp(2);
            img.setPadding(pad, pad, pad, pad);
            frame.addView(img, new FrameLayout.LayoutParams(MATCH, MATCH));
        } else {
            ImageView img = new ImageView(this);
            img.setImageResource(R.drawable.launcher_r3_preview);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            frame.setBackground(null);
            frame.addView(img, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        return frame;
    }

    private View paletteSwatchView(Appearance.Palette option) {
        ContextThemeWrapper preview = new ContextThemeWrapper(this, option.style);
        TypedArray colors = preview.obtainStyledAttributes(R.styleable.AppPalette);
        int bg;
        int card;
        int accent;
        try {
            bg = colors.getColor(R.styleable.AppPalette_paletteBackground, 0);
            card = colors.getColor(R.styleable.AppPalette_paletteSurface, 0);
            accent = colors.getColor(R.styleable.AppPalette_paletteAction, 0);
        } finally {
            colors.recycle();
        }
        LinearLayout swatch = horizontal();
        swatch.setBackground(pillSurface(bg, hairline, 8));
        swatch.setPadding(dp(4), dp(4), dp(4), dp(4));
        swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        View left = new View(this);
        left.setBackground(pillSurface(card, Color.TRANSPARENT, 4));
        swatch.addView(left, new LinearLayout.LayoutParams(0, MATCH, 1));
        View right = new View(this);
        right.setBackground(pillSurface(accent, Color.TRANSPARENT, 4));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(dp(12), MATCH);
        rightLp.setMarginStart(dp(3));
        swatch.addView(right, rightLp);
        return swatch;
    }

    private void changeLauncher(Appearance.Launcher option) {
        try {
            Appearance.setLauncher(this, option);
            finishAndRemoveTask();
        } catch (RuntimeException unavailable) {
            message("無法更新 App 圖示。");
        }
    }

    private LinearLayout appearanceOption(String label, boolean chosen, Runnable select) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(60));
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null, tile(surface, surface, 12)));
        row.setSelected(chosen);
        row.setFocusable(true);
        row.setContentDescription(label + (chosen ? "，目前使用" : ""));
        row.setOnClickListener(view -> select.run());
        TextView name = text(label, 16, foreground, true);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(0, WRAP, 1);
        title.setMarginStart(dp(14));
        row.addView(name, title);
        if (chosen) {
            TextView checked = text("使用中", 12, onActiveContainer, true);
            checked.setBackground(pillSurface(activeContainer, Color.TRANSPARENT, 99));
            checked.setPadding(dp(10), dp(4), dp(10), dp(4));
            checked.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(checked);
        }
        return row;
    }

    private void addBackupSettings(LinearLayout settings) {
        backupConnectedView = DropboxBackup.connected(this);
        backupLinkingView = DropboxBackup.isLinking(this);
        LinearLayout statusCard = cardContainer(18);
        backupStatus = text("", 14, foreground, false);
        backupStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        append(statusCard, text("同步狀態", 12, secondary, true), 0);
        append(statusCard, backupStatus, 6);
        append(settings, statusCard, 8);
        updateBackupStatus();

        if (backupLinkingView) {
            Button pending = button("正在完成 Dropbox 授權...", true);
            pending.setEnabled(false);
            pending.setAlpha(0.7f);
            append(settings, pending, 14);
        } else if (backupConnectedView) {
            LinearLayout controlsCard = cardContainer(18);
            Switch automatic = new Switch(this);
            automatic.setText("Dropbox 自動備份");
            automatic.setTextSize(15);
            automatic.setTextColor(foreground);
            automatic.setMinHeight(dp(48));
            automatic.setChecked(BackupJobs.automatic(this));
            automatic.setOnCheckedChangeListener((view, enabled) -> BackupJobs.configure(this, enabled));
            append(controlsCard, automatic, 0);
            append(settings, controlsCard, 12);

            Button now = button("立即備份到 Dropbox", true);
            now.setOnClickListener(view -> {
                BackupJobs.now(this);
                message("備份已排程。");
            });
            append(settings, now, 12);

            Button disconnect = button("解除連結 Dropbox", false);
            disconnect.setTextColor(danger);
            disconnect.setOnClickListener(view -> alert("解除連結 Dropbox？")
                    .setNegativeButton("取消", null).setPositiveButton("解除連結", (dialog, which) -> {
                        BackupJobs.disconnect(this);
                        showSettings();
                    }).show());
            append(settings, disconnect, 10);
        } else {
            String configuredKey = DropboxBackup.configuredAppKey(this);
            if (!configuredKey.isEmpty()) {
                Button connect = button("一鍵連結 Dropbox", true);
                connect.setOnClickListener(view -> startOneTapDropboxLink(configuredKey));
                append(settings, connect, 14);
                append(settings, text("點擊後將開啟 Dropbox 授權頁，按下「允許」即會自動返回並開始備份。",
                        12, secondary, false), 8);
                Button manual = button("使用其他 App Key 手動連結", false);
                manual.setOnClickListener(view -> startDropboxLink());
                append(settings, manual, 12);
            } else {
                Button connect = button("連結 Dropbox", true);
                connect.setOnClickListener(view -> startDropboxLink());
                append(settings, connect, 14);
            }
        }

        append(settings, sectionHeader("本機備份檔"), 20);
        LinearLayout localCard = groupedCard();
        addMenuRow(localCard, "symbols_outlined:folder_zip", "匯出備份檔（ZIP）",
                "儲存到本機或雲端硬碟", this::openBackupFile, false);
        addMenuRow(localCard, "symbols_outlined:restore", "從備份檔還原（ZIP）",
                "匯入或還原先前建立的備份 ZIP", this::openBackupRestore, true);
        append(settings, localCard, 6);
    }

    private void updateBackupStatus() {
        SharedPreferences prefs = DropboxBackup.preferences(this);
        long success = prefs.getLong("lastSuccess", 0);
        String status = DropboxBackup.isLinking(this) ? "正在完成 Dropbox 授權..."
                : DropboxBackup.connected(this) ? "Dropbox 已連結" : "尚未連結雲端帳戶";
        if (success != 0) status += "\n上次備份 " + DateFormat.getDateTimeInstance().format(new Date(success));
        String error = prefs.getString("lastError", "");
        if (!error.isEmpty()) status += "\n" + error;
        backupStatus.setText(status);
    }

    private void startOneTapDropboxLink(String appKey) {
        try {
            DropboxBackup.Flow flow = DropboxBackup.startOneTap(this, appKey);
            startActivity(new Intent(Intent.ACTION_VIEW, flow.authorization));
        } catch (Exception unavailable) {
            message("無法開啟 Dropbox 授權頁，請確認裝置有可用瀏覽器。");
        }
    }

    private void startDropboxLink() {
        LinearLayout wrapper = dialogContent();
        append(wrapper, text("在 Dropbox App Console 建立 App Folder 應用程式，啟用 files.content.write。",
                14, secondary, false), 0);
        EditText key = input("", "Dropbox App Key", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        append(wrapper, key, 10);
        AlertDialog dialog = alert("連結 Dropbox").setView(wrapper)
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
        AlertDialog dialog = alert("輸入 Dropbox 授權碼").setView(wrapper)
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

    // -------------------------------------------------------------------------
    // Category Settings & Icon Gallery
    // -------------------------------------------------------------------------

    private void showCategorySettings() {
        showCategorySettings(0);
    }

    private void showCategorySettings(int scrollY) {
        backupStatus = null;
        LinearLayout page = page();
        append(page, titleBar("交易類別",
                iconButton(R.drawable.icon_back, "返回設定", () -> openSettings(SettingsPage.ROOT)),
                headerAction("新增", () -> editCategory(null))), 0);
        ScrollView list = new ScrollView(this);
        LinearLayout rows = vertical();
        rows.setPadding(0, dp(8), 0, dp(16));
        List<Category> categories = ledger.categories();
        CategoryDrag drag = new CategoryDrag(list, rows, categories);
        for (int index = 0; index < categories.size(); index++) {
            Category category = categories.get(index);
            LinearLayout line = horizontal();
            line.setBackground(cardSurface(14));
            line.setPadding(dp(4), dp(4), dp(8), dp(4));
            int position = index;
            ImageButton handle = iconButton(R.drawable.icon_drag, "排序 " + category.name,
                    () -> drag.showActions(position));
            handle.setImageDrawable(tintedIcon(R.drawable.icon_drag, secondary));
            drag.setHandle(handle, line, position);
            line.addView(handle, new LinearLayout.LayoutParams(dp(48), dp(48)));

            LinearLayout clickable = horizontal();
            clickable.setMinimumHeight(dp(48));
            clickable.setPadding(dp(4), dp(6), dp(4), dp(6));
            clickable.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null, tile(surface, surface, 10)));
            clickable.setOnClickListener(view -> editCategory(category));
            clickable.setFocusable(true);
            clickable.setContentDescription("編輯類別 " + category.name);
            FrameLayout badge = categoryBadge(category.iconKey, action, withAlpha(action, 32), 34, 19);
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(34), dp(34));
            badgeLp.setMarginEnd(dp(12));
            clickable.addView(badge, badgeLp);
            TextView title = text(category.name, 16, foreground, true);
            title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            clickable.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1));
            addTrailingIcon(clickable, R.drawable.icon_next);

            line.addView(clickable, new LinearLayout.LayoutParams(0, WRAP, 1));
            append(rows, line, 8);
        }
        list.addView(rows);
        page.addView(list, new LinearLayout.LayoutParams(MATCH, 0, 1));
        showPage(page, true);
        if (scrollY > 0) list.post(() -> list.scrollTo(0, scrollY));
    }

    private final class CategoryDrag {
        private final ScrollView list;
        private final LinearLayout rows;
        private final List<Category> categories;
        private int target = -1;
        private int scrollStep;
        private float pointerY;
        private final Runnable autoScroll = new Runnable() {
            @Override public void run() {
                if (scrollStep == 0 || !list.isAttachedToWindow()) return;
                list.scrollBy(0, scrollStep);
                highlight(positionAt(pointerY));
                list.postOnAnimation(this);
            }
        };

        CategoryDrag(ScrollView list, LinearLayout rows, List<Category> categories) {
            this.list = list;
            this.rows = rows;
            this.categories = categories;
            list.setOnDragListener((view, event) -> onDrag(event));
        }

        void setHandle(ImageButton handle, View row, int position) {
            int threshold = ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
            float[] initialY = {0};
            handle.setOnLongClickListener(view -> start(row, position));
            handle.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    initialY[0] = event.getRawY();
                    view.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                        && Math.abs(event.getRawY() - initialY[0]) > threshold) {
                    view.cancelLongPress();
                    view.setPressed(false);
                    return start(row, position);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
        }

        private boolean start(View row, int position) {
            return categories.size() > 1 && row.startDragAndDrop(null, new View.DragShadowBuilder(row), position, 0);
        }

        void showActions(int position) {
            List<String> labels = new ArrayList<>();
            List<Integer> destinations = new ArrayList<>();
            if (position > 0) {
                labels.add("上移一格");
                destinations.add(position - 1);
            }
            if (position < categories.size() - 1) {
                labels.add("下移一格");
                destinations.add(position + 1);
            }
            if (labels.isEmpty()) return;
            alert("排序 " + categories.get(position).name)
                    .setItems(labels.toArray(new String[0]), (dialog, which) -> move(position, destinations.get(which)))
                    .setNegativeButton("取消", null).show();
        }

        private boolean onDrag(DragEvent event) {
            if (!(event.getLocalState() instanceof Integer)) return false;
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_LOCATION:
                    pointerY = event.getY();
                    highlight(positionAt(pointerY));
                    int step = pointerY < dp(42) ? -dp(8)
                            : pointerY > list.getHeight() - dp(42) ? dp(8) : 0;
                    if (scrollStep == 0 && step != 0) list.postOnAnimation(autoScroll);
                    scrollStep = step;
                    break;
                case DragEvent.ACTION_DROP:
                    move((int) event.getLocalState(), positionAt(event.getY()));
                    clear();
                    break;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    clear();
                    break;
                default:
                    break;
            }
            return true;
        }

        private int positionAt(float y) {
            float rowY = y + list.getScrollY();
            for (int index = 0; index < rows.getChildCount(); index++) {
                if (rowY < rows.getChildAt(index).getBottom()) return index;
            }
            return rows.getChildCount() - 1;
        }

        private void highlight(int next) {
            if (next == target) return;
            if (target >= 0) rows.getChildAt(target).setForeground(null);
            target = next;
            if (target >= 0) rows.getChildAt(target).setForeground(tile(Color.TRANSPARENT, action, 14));
        }

        private void clear() {
            scrollStep = 0;
            list.removeCallbacks(autoScroll);
            highlight(-1);
        }

        private void move(int source, int destination) {
            if (source == destination || destination < 0) return;
            try {
                if (ledger.moveCategory(categories.get(source).name, categories.get(destination).name)) {
                    BackupJobs.changed(MainActivity.this);
                    showCategorySettings(list.getScrollY());
                }
            } catch (RuntimeException failure) {
                message("類別順序未能儲存。");
            }
        }
    }

    private void editCategory(Category original) {
        LinearLayout wrapper = dialogContent();
        EditText name = input(original == null ? "" : original.name, "類別名稱", InputType.TYPE_CLASS_TEXT);
        name.setSingleLine(true);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        label(wrapper, "類別名稱", name, 0);
        String[] icon = {original == null ? Category.DEFAULT_ICON : original.iconKey};
        Button preview = fieldButton("");
        Runnable update = () -> {
            preview.setText("更換圖示");
            preview.setContentDescription("選擇圖示，目前是 " + materialIcons.nameOf(icon[0]));
            setCategoryIcons(preview, icon[0], R.drawable.icon_next, foreground);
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
        AlertDialog.Builder builder = alert(original == null ? "新增類別" : "編輯類別")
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
                        ledger.changeCategory(original == null ? null : original.name, value, icon[0]);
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

    private void chooseCategoryIcon(String current, Consumer<String> choose) {
        LinearLayout wrapper = dialogContent();
        wrapper.setFocusableInTouchMode(true);
        MaterialIcons.Style[] styles = MaterialIcons.Style.values();
        List<String> names = new ArrayList<>();
        for (MaterialIcons.Style style : styles) names.add(style.label);
        Spinner stylePicker = new Spinner(this, Spinner.MODE_DROPDOWN);
        stylePicker.setContentDescription("Material 圖示樣式");
        stylePicker.setMinimumHeight(dp(48));
        ArrayAdapter<String> styleNames = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        styleNames.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        stylePicker.setAdapter(styleNames);
        stylePicker.setSelection(materialIcons.styleOf(current).ordinal());
        append(wrapper, stylePicker, 0);

        EditText search = input("", "搜尋圖示英文名稱", InputType.TYPE_CLASS_TEXT);
        search.setSingleLine(true);
        append(wrapper, search, 8);
        ListView icons = new ListView(this);
        icons.setItemsCanFocus(true);
        icons.setDivider(new ColorDrawable(Color.TRANSPARENT));
        icons.setDividerHeight(dp(4));
        TextView empty = emptyMessage("找不到相符圖示");
        FrameLayout results = new FrameLayout(this);
        results.addView(icons, new FrameLayout.LayoutParams(MATCH, MATCH));
        results.addView(empty, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER));
        icons.setEmptyView(empty);
        wrapper.addView(results, new LinearLayout.LayoutParams(MATCH, pickerHeight()));
        AlertDialog dialog = alert("選擇圖示")
                .setView(wrapper).setNegativeButton("取消", null).create();

        IconRows adapter = new IconRows(current, selected -> {
            choose.accept(selected.key);
            hideKeyboard(search);
            dialog.dismiss();
        });
        results.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int columns = Math.max(1, (right - left + dp(4)) / dp(52));
            if (adapter.columns != columns) {
                adapter.columns = columns;
                adapter.notifyDataSetChanged();
            }
        });
        Runnable filter = () -> {
            MaterialIcons.Style style = styles[Math.max(0, stylePicker.getSelectedItemPosition())];
            adapter.icons = materialIcons.search(style, search.getText().toString(), current);
            icons.setAdapter(adapter);
        };
        stylePicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                filter.run();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { filter.run(); }
            @Override public void afterTextChanged(Editable text) {}
        });
        filter.run();
        wrapper.requestFocus();
        dialog.show();
    }

    private final class IconRows extends BaseAdapter {
        private List<MaterialIcons.Icon> icons = new ArrayList<>();
        private final String current;
        private final Consumer<MaterialIcons.Icon> choose;
        private int columns = 5;

        IconRows(String current, Consumer<MaterialIcons.Icon> choose) {
            this.current = current;
            this.choose = choose;
        }
        @Override public int getCount() { return (icons.size() + columns - 1) / columns; }
        @Override public MaterialIcons.Icon getItem(int row) { return icons.get(row * columns); }
        @Override public long getItemId(int row) { return row; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout row = recycled instanceof LinearLayout ? (LinearLayout) recycled : horizontal();
            if (row.getChildCount() != columns) {
                row.removeAllViews();
                for (int column = 0; column < columns; column++) {
                    ImageButton cell = new ImageButton(MainActivity.this);
                    cell.setScaleType(ImageView.ScaleType.CENTER);
                    cell.setFocusable(true);
                    cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                    LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(50), 1);
                    if (column > 0) size.setMarginStart(dp(4));
                    row.addView(cell, size);
                }
            }
            for (int column = 0; column < columns; column++) {
                ImageButton cell = (ImageButton) row.getChildAt(column);
                int index = position * columns + column;
                cell.setVisibility(index < icons.size() ? View.VISIBLE : View.INVISIBLE);
                if (index >= icons.size()) continue;
                MaterialIcons.Icon icon = icons.get(index);
                boolean selected = icon.key.equals(current);
                cell.setImageDrawable(materialIcons.drawable(icon.key, selected ? onActiveContainer : foreground, dp(27)));
                cell.setContentDescription(selected ? icon.name + "，目前選取" : icon.name);
                cell.setOnClickListener(view -> choose.accept(icon));
                cell.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                        tile(selected ? activeContainer : surface, selected ? action : hairline, 10), null));
            }
            return row;
        }
    }

    private int pickerHeight() {
        return dp(Math.min(360, getResources().getConfiguration().screenHeightDp / 2));
    }

    private void confirmCategoryRemoval(Category category) {
        alert("刪除「" + category.name + "」？")
                .setMessage("既有交易會保留這個類別，之後若需要也可重新建立同名類別。")
                .setNegativeButton("取消", null).setPositiveButton("刪除", (dialog, which) -> {
                    ledger.removeCategory(category.name);
                    BackupJobs.changed(this);
                    showCategorySettings();
                }).show();
    }

    // -------------------------------------------------------------------------
    // Import / Export / Full ZIP Backup & Restore (Route C)
    // -------------------------------------------------------------------------

    private void openBackupFile() {
        if (csvBusy) {
            message("正在處理檔案作業。");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "AccountBook-backup-" + LocalDate.now() + ".zip");
        try {
            csvBusy = true;
            startActivityForResult(intent, CREATE_BACKUP);
        } catch (android.content.ActivityNotFoundException unavailable) {
            csvBusy = false;
            message("無法選擇備份檔案位置。");
        }
    }

    private void openBackupRestore() {
        if (csvBusy) {
            message("正在處理檔案作業。");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        try {
            csvBusy = true;
            startActivityForResult(intent, PICK_BACKUP_ZIP);
        } catch (android.content.ActivityNotFoundException unavailable) {
            csvBusy = false;
            message("這台裝置缺少可選擇檔案的應用程式。");
        }
    }

    private void openCsv(int requestCode) {
        if (csvBusy) {
            message("正在處理檔案作業。");
            return;
        }
        boolean exporting = requestCode == CREATE_CSV || requestCode == CREATE_SAFE_CSV;
        Intent intent = new Intent(exporting ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(exporting ? "text/csv" : "*/*");
        if (requestCode == CREATE_CSV) {
            intent.putExtra(Intent.EXTRA_TITLE, "AccountBook-" + LocalDate.now() + ".csv");
        } else if (requestCode == CREATE_SAFE_CSV) {
            intent.putExtra(Intent.EXTRA_TITLE, "AccountBook-sheet-" + LocalDate.now() + ".csv");
        }
        try {
            csvBusy = true;
            startActivityForResult(intent, requestCode);
        } catch (android.content.ActivityNotFoundException missing) {
            csvBusy = false;
            message("這台裝置缺少可選擇檔案的應用程式。");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_CSV && request != CREATE_CSV && request != CREATE_SAFE_CSV
                && request != CREATE_BACKUP && request != PICK_BACKUP_ZIP) return;
        if (result != RESULT_OK || data == null || data.getData() == null) {
            csvBusy = false;
            return;
        }
        Uri uri = data.getData();
        csvBusy = true;
        if (request == CREATE_BACKUP) {
            writeBackupFile(uri);
        } else if (request == PICK_BACKUP_ZIP) {
            readBackupFile(uri);
        } else if (request == CREATE_CSV || request == CREATE_SAFE_CSV) {
            writeExport(uri, request == CREATE_SAFE_CSV);
        } else {
            readCsvImport(uri);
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
                    if (!isDestroyed() && !isFinishing()) message("已匯出完整備份檔。");
                });
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> csvFailed("無法匯出備份", "請確認儲存位置後再試。"));
            }
        }, "write-local-backup").start();
    }

    private void readBackupFile(Uri uri) {
        new Thread(() -> {
            try (InputStream stream = getContentResolver().openInputStream(uri)) {
                if (stream == null) throw new IOException("無法開啟這個備份檔。");
                BackupArchive.Snapshot snapshot = BackupArchive.read(stream);
                runOnUiThread(() -> previewBackupRestore(snapshot));
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> csvFailed("無法讀取備份檔",
                        failure.getMessage() == null ? "無法解析這個 ZIP 備份檔。" : failure.getMessage()));
            }
        }, "read-local-backup").start();
    }

    private void previewBackupRestore(BackupArchive.Snapshot snapshot) {
        if (isDestroyed() || isFinishing()) {
            csvBusy = false;
            return;
        }
        int entryCount = snapshot.ledger.entries.size();
        int categoryCount = snapshot.activeCategoryCount();
        String summary = "備份內容包含 " + entryCount + " 筆記錄與 " + categoryCount + " 個啟用類別。\n\n"
                + "• 合併匯入：保留現有帳本，加入未匯入過的記錄並補齊類別圖示。\n"
                + "• 覆蓋還原：清空目前帳本與類別，完整重建備份內容與類別排序。";
        alert("從備份檔還原")
                .setMessage(summary)
                .setNegativeButton("取消", (dialog, which) -> csvBusy = false)
                .setNeutralButton("覆蓋還原", (dialog, which) -> confirmReplaceRestore(snapshot))
                .setPositiveButton("合併匯入", (dialog, which) -> applyBackupRestore(snapshot, false))
                .setOnCancelListener(dialog -> csvBusy = false)
                .show();
    }

    private void confirmReplaceRestore(BackupArchive.Snapshot snapshot) {
        alert("確認覆蓋目前帳本？")
                .setMessage("這會以備份中的 " + snapshot.ledger.entries.size() + " 筆記錄與類別設定取代裝置上現有資料，無法復原。")
                .setNegativeButton("取消", (dialog, which) -> csvBusy = false)
                .setPositiveButton("確定覆蓋", (dialog, which) -> applyBackupRestore(snapshot, true))
                .setOnCancelListener(dialog -> csvBusy = false)
                .show();
    }

    private void applyBackupRestore(BackupArchive.Snapshot snapshot, boolean replaceExisting) {
        new Thread(() -> {
            try (Ledger worker = new Ledger(getApplicationContext())) {
                int count = worker.restoreBackup(snapshot, replaceExisting);
                if (count > 0 || replaceExisting) BackupJobs.changed(getApplicationContext());
                runOnUiThread(() -> {
                    csvBusy = false;
                    if (isDestroyed() || isFinishing()) return;
                    if (editor == null) renderScreen();
                    if (replaceExisting) {
                        message("已完整還原 " + count + " 筆記錄與類別設定。");
                    } else if (count == 0) {
                        message("已同步類別設定，記錄先前已匯入過。");
                    } else {
                        message("已合併匯入 " + count + " 筆記錄與類別設定。");
                    }
                });
            } catch (RuntimeException failure) {
                runOnUiThread(() -> csvFailed("還原失敗", "寫入帳本時發生錯誤，既有資料已保持完整。"));
            }
        }, "apply-local-backup").start();
    }

    private void readCsvImport(Uri uri) {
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

    private void writeExport(Uri uri, boolean spreadsheetSafe) {
        new Thread(() -> {
            int count;
            try (Ledger worker = new Ledger(getApplicationContext());
                 OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IOException("無法建立 CSV 檔案。");
                List<Entry> entries = worker.all();
                PiggyCsv.write(output, entries, spreadsheetSafe);
                count = entries.size();
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(() -> csvFailed("無法匯出", "無法寫入 CSV，請確認儲存位置後再試。"));
                return;
            }
            runOnUiThread(() -> {
                csvBusy = false;
                if (!isDestroyed() && !isFinishing()) {
                    message((spreadsheetSafe ? "已匯出試算表安全版 " : "已匯出 ") + count + " 筆。");
                }
            });
        }, "export-ledger-csv").start();
    }

    private void previewImport(PiggyCsv.Batch batch) {
        if (isDestroyed() || isFinishing()) {
            csvBusy = false;
            return;
        }
        AlertDialog dialog = alert("匯入舊帳")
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
                runOnUiThread(() -> importFailed("寫入時發生錯誤，既有帳本維持完整，請再試一次。"));
            }
        }, "write-ledger-csv").start();
    }

    private void importFailed(String reason) {
        csvFailed("無法匯入", reason == null ? "無法讀取 CSV。" : reason);
    }

    private void csvFailed(String title, String reason) {
        csvBusy = false;
        if (isDestroyed() || isFinishing()) return;
        alert(title).setMessage(reason).setPositiveButton("好", null).show();
    }

    // -------------------------------------------------------------------------
    // Shared Layout & Design System Primitives
    // -------------------------------------------------------------------------

    private void showEditor(Entry entry, LocalDate date) {
        rememberRecordPosition();
        Bundle values = new Bundle();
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
        DatePickerDialog picker = new DatePickerDialog(this, (view, year, monthIndex, day) ->
                select.accept(LocalDate.of(year, monthIndex + 1, day)),
                initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth());
        picker.setTitle(title);
        picker.show();
    }

    private LinearLayout page() {
        LinearLayout layout = vertical();
        layout.setBackgroundColor(background);
        layout.setPadding(dp(PAGE_INSET), dp(PAGE_VERTICAL_INSET), dp(PAGE_INSET), dp(PAGE_VERTICAL_INSET));
        layout.setFocusableInTouchMode(true);
        return layout;
    }

    private LinearLayout pageTitle(String title) {
        return titleBar(title, null, null);
    }

    private LinearLayout titleBar(String title, View left, View right) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(48));
        int side = dp(48);
        if (right != null) {
            int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
            right.measure(unspecified, unspecified);
            side = Math.max(side, right.getMeasuredWidth());
        }
        row.addView(left == null ? new View(this) : left, new LinearLayout.LayoutParams(side, dp(48)));
        TextView heading = text(title, 24, foreground, false);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        row.addView(heading, new LinearLayout.LayoutParams(0, WRAP, 1));
        row.addView(right == null ? new View(this) : right, new LinearLayout.LayoutParams(side, dp(48)));
        return row;
    }

    private Button headerAction(String label, Runnable action) {
        Button link = button(label, false);
        link.setTextSize(14);
        link.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        link.setMinWidth(dp(48));
        link.setPadding(dp(12), dp(6), dp(12), dp(6));
        link.setTextColor(this.action);
        link.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                pillSurface(withAlpha(this.action, 24), withAlpha(this.action, 55), 99), null));
        link.setOnClickListener(view -> action.run());
        return link;
    }

    private LinearLayout subpageTitle(String title, String backLabel, Runnable back) {
        return titleBar(title, iconButton(R.drawable.icon_back, backLabel, back), null);
    }

    private TextView sectionHeader(String title) {
        TextView view = text(title, 13, secondary, true);
        view.setPadding(dp(4), 0, dp(4), 0);
        return view;
    }

    private LinearLayout cardContainer(int radiusDp) {
        LinearLayout card = vertical();
        card.setBackground(cardSurface(radiusDp));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        return card;
    }

    private LinearLayout groupedCard() {
        LinearLayout card = vertical();
        card.setBackground(cardSurface(18));
        return card;
    }

    private void addMenuRow(LinearLayout card, String iconKey, String title, String subtitle,
                            Runnable onClick, boolean dividerAbove) {
        if (dividerAbove) append(card, hairlineDivider(), 0);
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setFocusable(true);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null, tile(surface, surface, 12)));
        row.setContentDescription(title + (subtitle == null || subtitle.isEmpty() ? "" : "，" + subtitle));
        row.setOnClickListener(view -> onClick.run());

        FrameLayout badge = categoryBadge(iconKey, action, withAlpha(action, 28), 38, 20);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        badgeLp.setMarginEnd(dp(14));
        row.addView(badge, badgeLp);

        LinearLayout texts = vertical();
        TextView titleView = text(title, 16, foreground, true);
        titleView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        append(texts, titleView, 0);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subView = text(subtitle, 13, secondary, false);
            subView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            append(texts, subView, 2);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1));
        addTrailingIcon(row, R.drawable.icon_next);
        append(card, row, 0);
    }

    private FrameLayout categoryBadge(String iconKey, int iconColor, int bgColor, int boxDp, int glyphDp) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(pillSurface(bgColor, Color.TRANSPARENT, 11));
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(materialIcons.drawable(iconKey, iconColor, dp(glyphDp)));
        icon.setScaleType(ImageView.ScaleType.CENTER);
        box.addView(icon, new FrameLayout.LayoutParams(dp(glyphDp), dp(glyphDp), Gravity.CENTER));
        return box;
    }

    private View hairlineDivider() {
        View divider = new View(this);
        divider.setBackgroundColor(hairline);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, dp(1));
        params.setMargins(dp(14), 0, dp(14), 0);
        divider.setLayoutParams(params);
        return divider;
    }

    private TextView emptyMessage(String value) {
        TextView empty = text(value, 15, secondary, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(16), dp(28), dp(16), dp(28));
        empty.setBackground(cardSurface(18));
        return empty;
    }

    private void showPage(LinearLayout page, boolean navigation) {
        if (!navigation) {
            setContentView(page);
            return;
        }
        LinearLayout root = vertical();
        root.addView(page, new LinearLayout.LayoutParams(MATCH, 0, 1));
        View sep = new View(this);
        sep.setBackgroundColor(hairline);
        root.addView(sep, new LinearLayout.LayoutParams(MATCH, dp(1)));
        LinearLayout bar = horizontal();
        bar.setBackgroundColor(navigationSurface);
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));
        for (Screen destination : Screen.values()) {
            bar.addView(navigationItem(destination), new LinearLayout.LayoutParams(0, dp(64), 1));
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
                tile(navigationSurface, navigationSurface, 14)));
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
        if (selected) indicator.setBackground(pillSurface(activeContainer, Color.TRANSPARENT, 99));
        ImageView icon = new ImageView(this);
        icon.setImageResource(destination.icon);
        icon.setColorFilter(selected ? onActiveContainer : secondary);
        indicator.addView(icon, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        item.addView(indicator, new LinearLayout.LayoutParams(dp(56), dp(30)));
        TextView label = text(destination.label, 12, selected ? foreground : secondary, selected);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams caption = new LinearLayout.LayoutParams(WRAP, WRAP);
        caption.topMargin = dp(3);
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
        LinearLayout.LayoutParams params = view.getLayoutParams() instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) view.getLayoutParams()
                : new LinearLayout.LayoutParams(MATCH, WRAP);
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

    private static <T extends TextView> T tabular(T view) {
        view.setFontFeatureSettings("tnum");
        return view;
    }

    private Button button(String value, boolean primary) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinHeight(dp(50));
        button.setMinimumHeight(dp(50));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setTextColor(primary ? onAction : foreground);
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                pillSurface(primary ? action : surfaceElevated, primary ? Color.TRANSPARENT : hairline, 16), null));
        return button;
    }

    private Button fieldButton(String value) {
        Button button = button(value, false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), cardSurface(14), null));
        return button;
    }

    private Drawable tintedIcon(int resource, int color) {
        if (resource == 0) return null;
        Drawable icon = getDrawable(resource).mutate();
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
        arrow.setImageDrawable(tintedIcon(resource, withAlpha(secondary, 190)));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(dp(20), dp(20));
        space.setMarginStart(dp(6));
        row.addView(arrow, space);
    }

    private void setCategoryIcons(Button button, String key, int trailing, int color) {
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(materialIcons.drawable(key, color, dp(24)), null,
                tintedIcon(trailing, secondary), null);
        button.setCompoundDrawablePadding(dp(12));
    }

    private AlertDialog.Builder alert(String title) {
        TextView heading = text(title, 19, foreground, true);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(dp(20), dp(20), dp(20), dp(12));
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return new AlertDialog.Builder(this).setCustomTitle(heading);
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
        input.setHintTextColor(withAlpha(secondary, 180));
        input.setText(value);
        input.setHint(hint);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        StateListDrawable outline = new StateListDrawable();
        GradientDrawable focused = pillSurface(surface, action, 12);
        focused.setStroke(dp(2), action);
        outline.addState(new int[]{android.R.attr.state_focused}, focused);
        outline.addState(new int[]{}, pillSurface(surface, hairline, 12));
        input.setBackground(outline);
        return input;
    }

    private void label(LinearLayout parent, String value, View field, int marginTop) {
        TextView label = text(value, 13, secondary, true);
        field.setId(View.generateViewId());
        label.setLabelFor(field.getId());
        append(parent, label, marginTop);
        append(parent, field, 6);
    }

    private GradientDrawable heroCardBackground() {
        int start = activeContainer;
        int end = blend(activeContainer, background, palette == Appearance.Palette.IVORY ? 0.10f : 0.28f);
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{start, end});
        drawable.setCornerRadius(dp(22));
        drawable.setStroke(dp(1), withAlpha(action, palette == Appearance.Palette.IVORY ? 95 : 80));
        return drawable;
    }

    private GradientDrawable cardSurface(int radius) {
        return pillSurface(surface, hairline, radius);
    }

    private GradientDrawable pillSurface(int fill, int stroke, int radius) {
        GradientDrawable tile = new GradientDrawable();
        tile.setColor(fill);
        if (stroke != Color.TRANSPARENT) tile.setStroke(dp(1), stroke);
        tile.setCornerRadius(dp(radius));
        return tile;
    }

    private GradientDrawable tile(int fill, int stroke, int radius) {
        GradientDrawable tile = new GradientDrawable();
        tile.setColor(fill);
        tile.setStroke(dp(1), stroke);
        tile.setCornerRadius(dp(radius));
        return tile;
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)), Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int blend(int base, int overlay, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(Color.red(base) * inv + Color.red(overlay) * ratio);
        int g = Math.round(Color.green(base) * inv + Color.green(overlay) * ratio);
        int b = Math.round(Color.blue(base) * inv + Color.blue(overlay) * ratio);
        return Color.rgb(r, g, b);
    }

    private static String iconFor(Map<String, String> iconMap, String category) {
        if (category == null) return Category.DEFAULT_ICON;
        String found = iconMap.get(category.trim().toLowerCase(Locale.ROOT));
        return found == null ? Category.DEFAULT_ICON : found;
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

    // -------------------------------------------------------------------------
    // Records List Adapter
    // -------------------------------------------------------------------------

    private static final class HistoryRow {
        final LocalDate date;
        final Entry entry;
        final boolean hasEntriesOnDay;

        HistoryRow(LocalDate date, Entry entry, boolean hasEntriesOnDay) {
            this.date = date;
            this.entry = entry;
            this.hasEntriesOnDay = hasEntriesOnDay;
        }
    }

    private class EntryRows extends BaseAdapter {
        private final List<HistoryRow> rows = new ArrayList<>();
        private final boolean addDates;
        private final Map<LocalDate, BigDecimal> dayTotals;
        private final Map<String, String> iconMap;

        EntryRows(List<Entry> entries, YearMonth visibleMonth,
                  Map<LocalDate, BigDecimal> dayTotals, Map<String, String> iconMap) {
            this.addDates = visibleMonth != null;
            this.dayTotals = dayTotals;
            this.iconMap = iconMap;
            if (addDates) {
                int entryIndex = 0;
                for (int day = visibleMonth.lengthOfMonth(); day > 0; day--) {
                    LocalDate date = visibleMonth.atDay(day);
                    int start = entryIndex;
                    while (entryIndex < entries.size() && date.equals(entries.get(entryIndex).date)) {
                        entryIndex++;
                    }
                    boolean hasEntries = entryIndex > start;
                    rows.add(new HistoryRow(date, null, hasEntries));
                    for (int i = start; i < entryIndex; i++) {
                        rows.add(new HistoryRow(date, entries.get(i), true));
                    }
                }
                return;
            }
            LocalDate priorDate = null;
            for (Entry entry : entries) {
                if (!entry.date.equals(priorDate)) {
                    rows.add(new HistoryRow(entry.date, null, true));
                    priorDate = entry.date;
                }
                rows.add(new HistoryRow(entry.date, entry, true));
            }
        }

        int positionOf(LocalDate date) {
            for (int position = 0; position < rows.size(); position++) {
                if (rows.get(position).date.equals(date)) return position;
            }
            return 0;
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
                DayHeaderRow header = recycled instanceof DayHeaderRow ? (DayHeaderRow) recycled : new DayHeaderRow();
                boolean today = addDates && record.date.equals(LocalDate.now());
                BigDecimal subtotal = dayTotals.get(record.date);

                header.dateText.setText(DAY.format(record.date));
                header.dateText.setTextColor(today ? action : (record.hasEntriesOnDay ? foreground : secondary));
                header.todayPill.setVisibility(today ? View.VISIBLE : View.GONE);

                if (record.hasEntriesOnDay && subtotal != null) {
                    header.subtotal.setVisibility(View.VISIBLE);
                    header.subtotal.setText("NT$ " + money(subtotal));
                } else {
                    header.subtotal.setVisibility(View.GONE);
                }

                header.addIcon.setVisibility(addDates ? View.VISIBLE : View.GONE);
                if (today) {
                    header.bar.setBackground(pillSurface(activeContainer, withAlpha(action, 75), 14));
                    header.addIcon.setColorFilter(onActiveContainer);
                } else if (record.hasEntriesOnDay) {
                    header.bar.setBackground(pillSurface(navigationSurface, Color.TRANSPARENT, 12));
                    header.addIcon.setColorFilter(action);
                } else {
                    header.bar.setBackground(pillSurface(withAlpha(surface, 130), hairline, 12));
                    header.addIcon.setColorFilter(withAlpha(secondary, 175));
                }
                header.setContentDescription(DATE.format(record.date)
                        + (subtotal != null ? "，當日支出 NT$ " + money(subtotal) : "")
                        + (addDates ? "，新增記錄" : ""));
                return header;
            }
            EntryRow row = recycled instanceof EntryRow ? (EntryRow) recycled : new EntryRow();
            Entry entry = record.entry;
            String iconKey = iconFor(iconMap, entry.category);
            row.badgeIcon.setImageDrawable(materialIcons.drawable(iconKey, action, dp(20)));

            String description = entry.note.trim().isEmpty() ? entry.category : entry.note;
            row.name.setText(description.isEmpty() ? entry.type : description);

            String category = entry.category.isEmpty() ? entry.type : entry.category.trim();
            StringBuilder detail = new StringBuilder(category);
            if (!"支出".equals(entry.type)) detail.append("  ·  ").append(entry.type);
            if (entry.fee != 0) detail.append("  ·  手續費 ").append(Entry.decimal(entry.fee));
            row.detail.setText(detail.toString());

            boolean foreign = !Currencies.TWD.equals(entry.currency);
            row.amount.setText((foreign ? entry.currency + " " : "NT$ ") + money(BigDecimal.valueOf(entry.amount, 2)));
            BigDecimal estimated = entry.twdAmount();
            row.equivalent.setVisibility(foreign ? View.VISIBLE : View.GONE);
            row.equivalent.setText(estimated == null ? "待換算" : "約 NT$ " + money(estimated));
            row.equivalent.setTextColor(estimated == null ? action : secondary);
            return row;
        }
    }

    private final class DayHeaderRow extends FrameLayout {
        final LinearLayout bar;
        final TextView dateText;
        final TextView todayPill;
        final TextView subtotal;
        final ImageView addIcon;

        DayHeaderRow() {
            super(MainActivity.this);
            setPadding(0, dp(10), 0, dp(4));
            bar = horizontal();
            bar.setMinimumHeight(dp(48));
            bar.setPadding(dp(14), dp(8), dp(12), dp(8));

            dateText = text("", 14, foreground, true);
            bar.addView(dateText, new LinearLayout.LayoutParams(WRAP, WRAP));

            todayPill = text("今天", 11, onAction, true);
            todayPill.setBackground(pillSurface(action, Color.TRANSPARENT, 99));
            todayPill.setPadding(dp(8), dp(2), dp(8), dp(2));
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(WRAP, WRAP);
            pillLp.setMarginStart(dp(8));
            bar.addView(todayPill, pillLp);

            View spacer = new View(MainActivity.this);
            bar.addView(spacer, new LinearLayout.LayoutParams(0, dp(1), 1));

            subtotal = tabular(text("", 13, secondary, true));
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(WRAP, WRAP);
            subLp.setMarginEnd(dp(8));
            bar.addView(subtotal, subLp);

            addIcon = new ImageView(MainActivity.this);
            addIcon.setImageResource(R.drawable.icon_add);
            addIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            bar.addView(addIcon, new LinearLayout.LayoutParams(dp(20), dp(20)));

            addView(bar, new FrameLayout.LayoutParams(MATCH, WRAP));
        }
    }

    private final class EntryRow extends FrameLayout {
        final ImageView badgeIcon;
        final TextView name;
        final TextView detail;
        final TextView amount;
        final TextView equivalent;

        EntryRow() {
            super(MainActivity.this);
            setPadding(0, dp(3), 0, dp(3));
            LinearLayout row = horizontal();
            row.setPadding(dp(12), dp(11), dp(12), dp(11));
            row.setBackground(cardSurface(16));

            FrameLayout badge = new FrameLayout(MainActivity.this);
            badge.setBackground(pillSurface(withAlpha(action, 26), Color.TRANSPARENT, 12));
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            badgeIcon = new ImageView(MainActivity.this);
            badgeIcon.setScaleType(ImageView.ScaleType.CENTER);
            badge.addView(badgeIcon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(40), dp(40));
            badgeLp.setMarginEnd(dp(12));
            row.addView(badge, badgeLp);

            LinearLayout descriptions = vertical();
            name = text("", 16, foreground, true);
            name.setMaxLines(1);
            name.setEllipsize(TextUtils.TruncateAt.END);
            detail = text("", 13, secondary, false);
            detail.setMaxLines(1);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            append(descriptions, name, 0);
            append(descriptions, detail, 2);
            row.addView(descriptions, new LinearLayout.LayoutParams(0, WRAP, 1));

            amount = tabular(text("", 17, foreground, true));
            equivalent = tabular(text("", 12, secondary, false));
            LinearLayout values = vertical();
            values.setGravity(Gravity.END);
            values.setPadding(dp(10), 0, 0, 0);
            values.addView(amount, new LinearLayout.LayoutParams(WRAP, WRAP));
            values.addView(equivalent, new LinearLayout.LayoutParams(WRAP, WRAP));
            row.addView(values, new LinearLayout.LayoutParams(WRAP, WRAP));

            addView(row, new FrameLayout.LayoutParams(MATCH, WRAP));
        }
    }

    // -------------------------------------------------------------------------
    // Add / Edit Entry Screen
    // -------------------------------------------------------------------------

    private final class Editor {
        final Bundle original;
        final long id;
        LocalDate date;
        String category;
        final String account;
        final String type;
        final long fee;
        String currency;
        FxQuote quote;
        boolean manualQuote;
        boolean fetching;
        final EditText amount;
        final EditText note;
        final Button dateButton;
        final Button categoryButton;
        final Button currencyPill;
        final LinearLayout fxRow;
        final TextView equivalent;
        final TextView fxAction;
        final LinearLayout keypad;

        Editor(Bundle values, Bundle original) {
            this.original = original == null ? new Bundle(values) : original;
            id = values.getLong("id");
            date = LocalDate.parse(values.getString("date"));
            category = values.getString("category", "");
            account = values.getString("account", "");
            type = values.getString("type", "支出");
            fee = Entry.cents(values.getString("fee", "0"));
            currency = values.getString("currency", Currencies.fromAccount(account));
            manualQuote = values.getBoolean("manualQuote", false);
            if (values.containsKey("fxRate") && values.containsKey("fxDate")) {
                quote = new FxQuote(new BigDecimal(values.getString("fxRate")),
                        LocalDate.parse(values.getString("fxDate")));
            }

            LinearLayout page = page();
            String backLabel = screen == Screen.ANALYSIS ? "返回分析" : "返回記錄";
            View rightHeader = id == 0 ? null : deleteHeaderButton();
            append(page, titleBar(id == 0 ? "新增記錄" : "編輯記錄",
                    iconButton(R.drawable.icon_back, backLabel, this::leaveEditor), rightHeader), 0);

            ScrollView scroller = new ScrollView(MainActivity.this);
            scroller.setClipToPadding(false);
            LinearLayout fields = vertical();
            fields.setPadding(0, dp(10), 0, dp(14));
            scroller.addView(fields, new ScrollView.LayoutParams(MATCH, WRAP));
            page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));

            // 1. Hero Amount Card with inline Currency Pill & FX bar
            LinearLayout amountCard = cardContainer(20);
            LinearLayout amountTop = horizontal();
            TextView amountCaption = text("消費金額", 13, secondary, true);
            amountTop.addView(amountCaption, new LinearLayout.LayoutParams(0, WRAP, 1));

            currencyPill = new Button(MainActivity.this);
            currencyPill.setText(currency);
            currencyPill.setAllCaps(false);
            currencyPill.setTextSize(13);
            currencyPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            currencyPill.setTextColor(onActiveContainer);
            currencyPill.setMinHeight(dp(40));
            currencyPill.setMinimumHeight(dp(40));
            currencyPill.setMinWidth(dp(64));
            currencyPill.setPadding(dp(12), dp(4), dp(10), dp(4));
            currencyPill.setStateListAnimator(null);
            currencyPill.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                    pillSurface(activeContainer, withAlpha(action, 70), 99), null));
            setButtonIcons(currencyPill, 0, R.drawable.icon_expand);
            currencyPill.setContentDescription("選擇幣別，目前 " + Currencies.label(currency));
            currencyPill.setOnClickListener(view -> {
                closeKeypad();
                hideKeyboard(currencyPill);
                chooseCurrency();
            });
            amountTop.addView(currencyPill, new LinearLayout.LayoutParams(WRAP, WRAP));
            append(amountCard, amountTop, 0);

            amount = tabular(new EditText(MainActivity.this));
            amount.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            amount.setSingleLine(true);
            amount.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
            amount.setTextSize(36);
            amount.setTypeface(Typeface.DEFAULT_BOLD);
            amount.setTextColor(foreground);
            amount.setHintTextColor(withAlpha(secondary, 130));
            amount.setHint("0");
            amount.setText(values.getString("amount", ""));
            amount.setBackground(null);
            amount.setPadding(0, dp(6), 0, dp(4));
            amount.setShowSoftInputOnFocus(false);
            amount.setSelectAllOnFocus(true);
            amount.setId(View.generateViewId());
            amountCaption.setLabelFor(amount.getId());
            append(amountCard, amount, 2);

            fxRow = horizontal();
            fxRow.setPadding(dp(10), dp(8), dp(10), dp(8));
            fxRow.setBackground(pillSurface(withAlpha(background, 120), hairline, 12));
            fxRow.setFocusable(true);
            fxRow.setOnClickListener(view -> openQuoteOptions());
            equivalent = tabular(text("", 13, secondary, false));
            fxRow.addView(equivalent, new LinearLayout.LayoutParams(0, WRAP, 1));
            fxAction = text("調整匯率", 12, action, true);
            fxAction.setPadding(dp(8), dp(4), dp(2), dp(4));
            fxRow.addView(fxAction, new LinearLayout.LayoutParams(WRAP, WRAP));
            append(amountCard, fxRow, 8);
            append(fields, amountCard, 0);

            // 2. Refined Calculator Keypad
            keypad = createKeypad();
            keypad.setVisibility(View.GONE);
            append(fields, keypad, 10);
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

            // 3. Grouped Metadata Card (Date / Category / Note)
            LinearLayout metaCard = groupedCard();

            dateButton = flatRowButton(DATE.format(date));
            setButtonIcons(dateButton, 0, R.drawable.icon_expand);
            dateButton.setContentDescription("消費日期，" + DATE.format(date));
            dateButton.setOnClickListener(view -> {
                closeKeypad();
                hideKeyboard(dateButton);
                chooseDate("消費日期", date, selected -> {
                    if (date.equals(selected)) return;
                    date = selected;
                    dateButton.setText(DATE.format(date));
                    dateButton.setContentDescription("消費日期，" + DATE.format(date));
                    quote = null;
                    manualQuote = false;
                    loadQuote();
                });
            });
            append(metaCard, metaFieldRow("日期", dateButton), 0);
            append(metaCard, hairlineDivider(), 0);

            categoryButton = flatRowButton(category.trim().isEmpty() ? "選擇類別" : category.trim());
            setButtonIcons(categoryButton, 0, R.drawable.icon_next);
            if (!category.trim().isEmpty()) {
                for (Category candidate : ledger.categories()) {
                    if (candidate.name.equalsIgnoreCase(category.trim())) {
                        updateCategoryButton(candidate);
                        break;
                    }
                }
            }
            categoryButton.setOnClickListener(view -> openCategory());
            append(metaCard, metaFieldRow("類別", categoryButton), 0);
            append(metaCard, hairlineDivider(), 0);

            note = new EditText(MainActivity.this);
            note.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            note.setMinHeight(dp(48));
            note.setTextSize(16);
            note.setTextColor(foreground);
            note.setHintTextColor(withAlpha(secondary, 170));
            note.setText(values.getString("note", ""));
            note.setHint("寫點備註（選填）");
            note.setBackground(null);
            note.setPadding(dp(4), dp(12), dp(4), dp(12));
            note.setOnFocusChangeListener((view, focused) -> { if (focused) closeKeypad(); });
            append(metaCard, metaFieldRow("備註", note), 0);
            append(fields, metaCard, 12);

            // Show compatibility banner if editing a legacy non-expense or fee-bearing record
            if (id != 0 && (!"支出".equals(type) || fee != 0)) {
                StringBuilder info = new StringBuilder("相容舊帳欄位：");
                info.append("類型「").append(type).append("」");
                if (fee != 0) info.append(" · 手續費 ").append(Entry.decimal(fee));
                info.append("（儲存時保留）");
                TextView legacyBanner = text(info.toString(), 12, secondary, false);
                legacyBanner.setBackground(pillSurface(withAlpha(surface, 170), hairline, 12));
                legacyBanner.setPadding(dp(12), dp(8), dp(12), dp(8));
                append(fields, legacyBanner, 10);
            }

            amount.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                    amount.setError(null);
                    displayQuote();
                }
                @Override public void afterTextChanged(Editable text) {}
            });

            // 4. Primary Bottom Action Bar
            Button save = button(id == 0 ? "儲存" : "儲存修改", true);
            save.setOnClickListener(view -> save(false));
            if (id == 0) {
                LinearLayout actions = horizontal();
                Button next = button("下一筆", false);
                next.setContentDescription("下一筆，儲存後繼續新增");
                setButtonIcons(next, 0, R.drawable.icon_next);
                next.setOnClickListener(view -> save(true));
                actions.addView(next, new LinearLayout.LayoutParams(0, WRAP, 1f));
                LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(0, WRAP, 1.25f);
                saveLp.setMarginStart(dp(10));
                actions.addView(save, saveLp);
                append(page, actions, 8);
            } else {
                append(page, save, 8);
            }
            showPage(page, false);
            amount.requestFocus();
            scroller.post(() -> { if (amount.hasFocus()) scroller.scrollTo(0, 0); });
            if (quote == null) loadQuote();
            else displayQuote();
        }

        private ImageButton deleteHeaderButton() {
            ImageButton del = iconButton(R.drawable.icon_delete, "刪除此筆記錄", this::confirmDelete);
            del.setImageDrawable(tintedIcon(R.drawable.icon_delete, danger));
            return del;
        }

        private void confirmDelete() {
            closeKeypad();
            hideKeyboard(note);
            alert("刪除這筆記錄？")
                    .setMessage("刪除後無法復原。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("刪除", (dialog, which) -> {
                        if (ledger.deleteEntry(id)) {
                            BackupJobs.changed(MainActivity.this);
                            openScreen(screen);
                            message("已刪除記錄。");
                        } else {
                            message("找不到要刪除的記錄。");
                        }
                    }).show();
        }

        private LinearLayout metaFieldRow(String title, View field) {
            LinearLayout row = horizontal();
            row.setPadding(dp(14), dp(2), dp(12), dp(2));
            TextView caption = text(title, 14, secondary, true);
            field.setId(View.generateViewId());
            caption.setLabelFor(field.getId());
            row.addView(caption, new LinearLayout.LayoutParams(dp(52), WRAP));
            row.addView(field, new LinearLayout.LayoutParams(0, WRAP, 1));
            return row;
        }

        private Button flatRowButton(String value) {
            Button btn = new Button(MainActivity.this);
            btn.setText(value);
            btn.setAllCaps(false);
            btn.setTextSize(16);
            btn.setTextColor(foreground);
            btn.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            btn.setMinHeight(dp(50));
            btn.setMinimumHeight(dp(50));
            btn.setPadding(dp(4), dp(8), dp(4), dp(8));
            btn.setStateListAnimator(null);
            btn.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null, tile(surface, surface, 10)));
            return btn;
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
            GridLayout grid = newGrid(2);
            grid.setPadding(dp(16), dp(8), dp(16), dp(8));
            ScrollView scroller = new ScrollView(MainActivity.this);
            scroller.addView(grid, new ScrollView.LayoutParams(MATCH, WRAP));
            AlertDialog dialog = alert("選擇類別")
                    .setView(scroller).setNegativeButton("取消", null).create();
            Button current = null;
            for (Category choice : choices) {
                boolean checked = choice.name.equalsIgnoreCase(selected);
                int color = checked ? onActiveContainer : foreground;
                Button cell = fieldButton(choice.name);
                cell.setMinimumHeight(dp(58));
                cell.setPadding(dp(10), dp(10), dp(10), dp(10));
                cell.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
                cell.setTextColor(color);
                cell.setSelected(checked);
                if (checked) {
                    cell.setContentDescription(choice.name + "，目前選取");
                    current = cell;
                }
                cell.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                        pillSurface(checked ? activeContainer : surface, checked ? action : hairline, 14), null));
                cell.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        materialIcons.drawable(choice.iconKey, checked ? onActiveContainer : action, dp(22)), null, null, null);
                cell.setCompoundDrawablePadding(dp(8));
                cell.setOnClickListener(view -> {
                    category = choice.name;
                    updateCategoryButton(choice);
                    categoryButton.setError(null);
                    if (id == 0) dialog.setOnDismissListener(ignored -> focusNote());
                    dialog.dismiss();
                });
                addGridCell(grid, cell);
            }
            if (choices.size() == 1) {
                View spacer = new View(MainActivity.this);
                spacer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                addGridCell(grid, spacer);
            }
            dialog.show();
            Button selectedTile = current;
            if (selectedTile != null) {
                scroller.post(() -> scroller.scrollTo(0, Math.max(0, selectedTile.getBottom() - scroller.getHeight())));
            }
        }

        private void focusNote() {
            if (editor != this || !note.isAttachedToWindow() || !note.requestFocus()) return;
            note.setSelection(note.length());
            if (note.hasWindowFocus()) {
                note.post(this::showNoteKeyboard);
                return;
            }
            ViewTreeObserver observer = note.getViewTreeObserver();
            observer.addOnWindowFocusChangeListener(new ViewTreeObserver.OnWindowFocusChangeListener() {
                @Override public void onWindowFocusChanged(boolean focused) {
                    if (!focused) return;
                    if (observer.isAlive()) observer.removeOnWindowFocusChangeListener(this);
                    note.post(Editor.this::showNoteKeyboard);
                }
            });
        }

        private void showNoteKeyboard() {
            if (editor != this || !note.hasFocus() || !note.hasWindowFocus()) return;
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.showSoftInput(note, InputMethodManager.SHOW_IMPLICIT);
        }

        private void updateCategoryButton(Category selected) {
            categoryButton.setText(selected.name);
            categoryButton.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    materialIcons.drawable(selected.iconKey, action, dp(22)), null,
                    tintedIcon(R.drawable.icon_next, secondary), null);
            categoryButton.setCompoundDrawablePadding(dp(10));
        }

        private void chooseCurrency() {
            List<String> primary = Arrays.asList(Currencies.TWD, "USD", "EUR");
            String[] labels = {Currencies.label(Currencies.TWD), Currencies.label("USD"), Currencies.label("EUR"),
                    primary.contains(currency) ? "其他幣別" : "其他幣別 · " + currency};
            alert("選擇幣別")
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
            AlertDialog dialog = alert("其他幣別")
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
            manualQuote = false;
            currencyPill.setText(currency);
            currencyPill.setContentDescription("選擇幣別，目前 " + Currencies.label(currency));
            loadQuote();
        }

        private void openQuoteOptions() {
            if (Currencies.TWD.equals(currency)) return;
            closeKeypad();
            hideKeyboard(note);
            LinearLayout wrapper = dialogContent();
            BigDecimal currentAmount = parsedPositiveAmount();
            EditText rateInput = tabular(input(quote == null ? "" : quote.rate.toPlainString(),
                    "例如 32.15", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL));
            rateInput.setSingleLine(true);
            label(wrapper, "匯率（1 " + currency + " = ? TWD）", rateInput, 0);

            EditText twdInput = null;
            if (currentAmount != null) {
                String initialTwd = quote == null ? "" : currentAmount.multiply(quote.rate)
                        .setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
                twdInput = tabular(input(initialTwd, "或直接輸入約當台幣",
                        InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL));
                twdInput.setSingleLine(true);
                label(wrapper, "或直接輸入約當台幣（NT$）", twdInput, 12);

                final EditText twdField = twdInput;
                final boolean[] syncing = {false};
                rateInput.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                        if (syncing[0]) return;
                        syncing[0] = true;
                        try {
                            BigDecimal r = new BigDecimal(s.toString().trim());
                            if (r.signum() > 0) {
                                twdField.setText(currentAmount.multiply(r).setScale(2, RoundingMode.HALF_UP)
                                        .stripTrailingZeros().toPlainString());
                            }
                        } catch (NumberFormatException ignored) {}
                        syncing[0] = false;
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                twdField.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                        if (syncing[0]) return;
                        syncing[0] = true;
                        try {
                            BigDecimal twd = new BigDecimal(s.toString().trim());
                            if (twd.signum() > 0) {
                                BigDecimal derived = twd.divide(currentAmount, 6, RoundingMode.HALF_UP)
                                        .stripTrailingZeros();
                                rateInput.setText(derived.toPlainString());
                            }
                        } catch (NumberFormatException | ArithmeticException ignored) {}
                        syncing[0] = false;
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
            }

            AlertDialog dialog = alert("設定 " + currency + " 匯率")
                    .setView(wrapper)
                    .setNegativeButton("取消", null)
                    .setNeutralButton("重新線上查詢", (d, which) -> {
                        quote = null;
                        manualQuote = false;
                        loadQuote();
                    })
                    .setPositiveButton("套用手動匯率", null)
                    .create();
            dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                try {
                    BigDecimal entered = new BigDecimal(rateInput.getText().toString().trim());
                    quote = new FxQuote(entered, date);
                    manualQuote = true;
                    fetching = false;
                    displayQuote();
                    dialog.dismiss();
                } catch (IllegalArgumentException invalid) {
                    rateInput.setError("請輸入大於 0 的有效匯率。");
                }
            }));
            dialog.show();
        }

        private BigDecimal parsedPositiveAmount() {
            try {
                BigDecimal value = new BigDecimal(AmountCalculation.evaluate(amount.getText().toString()));
                return value.signum() > 0 ? value : null;
            } catch (IllegalArgumentException | ArithmeticException incomplete) {
                return null;
            }
        }

        private void loadQuote() {
            fetching = !Currencies.TWD.equals(currency);
            displayQuote();
            if (!fetching) return;
            String requestedCurrency = currency;
            LocalDate requestedDate = date;
            requestQuote(requestedCurrency, requestedDate, result -> {
                if (editor != this || manualQuote
                        || !currency.equals(requestedCurrency) || !date.equals(requestedDate)) return;
                quote = result;
                fetching = false;
                displayQuote();
            });
        }

        private void displayQuote() {
            fxRow.setVisibility(Currencies.TWD.equals(currency) ? View.GONE : View.VISIBLE);
            if (Currencies.TWD.equals(currency)) return;
            if (fetching) {
                equivalent.setText("正在查詢約當台幣...");
                fxAction.setText("手動輸入");
            } else if (quote == null) {
                equivalent.setText("約當台幣待換算");
                fxAction.setText("重試 / 手動");
            } else {
                String source = (manualQuote ? "手動匯率" : "Frankfurter") + " · " + quote.quotedOn;
                fxAction.setText("調整匯率");
                try {
                    BigDecimal value = new BigDecimal(AmountCalculation.evaluate(amount.getText().toString()));
                    equivalent.setText("約 NT$ " + money(value.multiply(quote.rate).setScale(2, RoundingMode.HALF_UP))
                            + "\n1 " + currency + " = " + quote.rate.toPlainString() + " · " + source);
                } catch (IllegalArgumentException | ArithmeticException incomplete) {
                    equivalent.setText("1 " + currency + " ≈ NT$ " + quote.rate.toPlainString() + "\n" + source);
                }
            }
        }

        private LinearLayout createKeypad() {
            LinearLayout keypad = vertical();
            keypad.setPadding(dp(8), dp(6), dp(8), dp(8));
            keypad.setBackground(cardSurface(20));
            String[][] rows = {{"1", "2", "3", "+"}, {"4", "5", "6", "−"}, {"7", "8", "9", "×"},
                    {".", "0", "=", "÷"}, {"AC", "退格", "完成"}};
            int keyHeight = Math.max(dp(56), dp(12) + Math.round(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 34, getResources().getDisplayMetrics())));
            for (String[] keys : rows) {
                LinearLayout row = horizontal();
                for (int index = 0; index < keys.length; index++) {
                    String key = keys[index];
                    boolean isOperator = "+".equals(key) || "−".equals(key) || "×".equals(key)
                            || "÷".equals(key) || "=".equals(key);
                    boolean isDone = "完成".equals(key);
                    View button;
                    if ("退格".equals(key)) {
                        ImageButton erase = iconButton(R.drawable.key_backspace, "退格", () -> enterKey(key));
                        erase.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                                pillSurface(surfaceElevated, Color.TRANSPARENT, 14), null));
                        button = erase;
                    } else {
                        Button keyView = tabular(button(key, isDone));
                        keyView.setTextSize(isDone || "AC".equals(key) ? 18 : 26);
                        keyView.setTypeface(Typeface.DEFAULT, isDone ? Typeface.BOLD : Typeface.NORMAL);
                        keyView.setIncludeFontPadding(false);
                        keyView.setPadding(dp(3), dp(6), dp(3), dp(6));
                        int keyBg = isDone ? action
                                : isOperator ? activeContainer
                                : "AC".equals(key) ? surfaceElevated
                                : blend(surface, background, 0.35f);
                        int keyFg = isDone ? onAction : isOperator ? onActiveContainer : foreground;
                        keyView.setTextColor(keyFg);
                        keyView.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                                pillSurface(keyBg, Color.TRANSPARENT, 14), null));
                        keyView.setContentDescription(keyLabel(key));
                        keyView.setOnClickListener(view -> enterKey(key));
                        button = keyView;
                    }
                    button.setMinimumHeight(dp(56));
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
            Editable value = amount.getText();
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
            alert("捨棄未儲存的變更？")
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
            long cents = Entry.cents(calculated);
            if (cents <= 0) {
                alert(cents == 0 ? "金額為 0，確定儲存？" : "金額為負數（" + calculated + "），確定儲存？")
                        .setMessage("若為退款或折抵可照常儲存，否則請返回修正金額。")
                        .setNegativeButton("返回修改", null)
                        .setPositiveButton("仍要儲存", (dialog, which) -> commitSave(cents, nextEntry))
                        .show();
                return;
            }
            commitSave(cents, nextEntry);
        }

        private void commitSave(long cents, boolean nextEntry) {
            String originalCurrency = original.getString("currency", Currencies.fromAccount(account));
            String savedAccount = originalCurrency.equals(currency) ? account
                    : Currencies.TWD.equals(currency) ? DEFAULT_ACCOUNT : currency;
            try {
                ledger.save(new Entry(id, date, type, savedAccount, category, cents, fee,
                        note.getText().toString(), currency, quote));
            } catch (RuntimeException failure) {
                message("這筆記錄未能儲存。");
                return;
            }
            hideKeyboard(amount);
            month = YearMonth.from(date);
            BackupJobs.changed(MainActivity.this);
            recordsDate = date;
            if (nextEntry) showEditor(null, LocalDate.now());
            else openScreen(screen);
            message(id == 0 ? "已新增記錄。" : "已儲存修改。");
        }

        Bundle snapshot() {
            Bundle values = new Bundle();
            values.putLong("id", id);
            values.putString("date", date.toString());
            values.putString("amount", amount.getText().toString());
            values.putString("category", category);
            values.putString("note", note.getText().toString());
            values.putString("account", account);
            values.putString("type", type);
            values.putString("fee", Entry.decimal(fee));
            values.putString("currency", currency);
            values.putBoolean("manualQuote", manualQuote);
            if (quote != null) {
                values.putString("fxRate", quote.rate.toPlainString());
                values.putString("fxDate", quote.quotedOn.toString());
            }
            return values;
        }

        private boolean isDirty() {
            Bundle current = snapshot();
            for (String field : Arrays.asList("date", "amount", "category", "note")) {
                if (!Objects.equals(current.getString(field), original.getString(field))) return true;
            }
            if (!Objects.equals(current.getString("fxRate"), original.getString("fxRate"))) return true;
            return !currency.equals(original.getString("currency", Currencies.fromAccount(account)));
        }
    }
}
