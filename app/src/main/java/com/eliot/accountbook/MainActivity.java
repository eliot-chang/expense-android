package com.eliot.accountbook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.content.pm.PackageManager;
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
import android.view.ContextThemeWrapper;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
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
import android.widget.Spinner;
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
import java.time.temporal.ChronoUnit;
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
    private static final int PAGE_INSET = 20;
    private static final int PAGE_VERTICAL_INSET = 16;
    private static final int SECTION_GAP = 16;
    private static final int ROW_GAP = 12;
    private static final Locale ZH = Locale.TAIWAN;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu/MM/dd（E）", ZH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("uuuu 年 M 月", ZH);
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
    private enum SettingsPage { ROOT, CATEGORIES, DATA, BACKUP, APPEARANCE }

    private SettingsPage settingsPage = SettingsPage.ROOT;
    private Appearance.Palette palette;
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
            }
        }
        if (savedEditor == null) {
            renderScreen();
        } else {
            editor = new Editor(savedEditor, state.getBundle("original"));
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
        if (next != Screen.SETTINGS) settingsPage = SettingsPage.ROOT;
        if (next != Screen.SETTINGS) backupStatus = null;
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

    private void showRecords() {
        rememberRecordPosition();
        LinearLayout page = page();
        append(page, pageTitle("記錄"), 0);
        List<Entry> entries = ledger.inMonth(month);
        appendMonthlyOverview(page, MonthlySummary.spending(entries));
        ListView list = new ListView(this);
        list.setDivider(null);
        EntryRows rows = new EntryRows(entries, month);
        list.setAdapter(rows);
        list.setOnItemClickListener((items, view, position, id) -> {
            HistoryRow row = rows.getItem(position);
            showEditor(row.entry, row.date);
        });
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(MATCH, 0, 1);
        listParams.topMargin = dp(ROW_GAP);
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
        AlertDialog dialog = alert(title).setView(wrapper)
                .setNegativeButton("取消", null).create();
        for (int number = 1; number <= 12; number++) {
            int selectedMonth = number;
            Button cell = button(number + " 月", false);
            cell.setOnClickListener(view -> {
                dialog.dismiss();
                choose.accept(YearMonth.of(year[0], selectedMonth));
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
        appendMonthlyOverview(page, summary);
        LinearLayout report = vertical();
        ScrollView scroller = new ScrollView(this);
        scroller.addView(report);
        LinearLayout.LayoutParams body = new LinearLayout.LayoutParams(MATCH, 0, 1);
        body.topMargin = dp(ROW_GAP);
        page.addView(scroller, body);
        append(report, categoryChart(summary, "支出類別"), 0);
        append(report, dailyChart(summary), SECTION_GAP);
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private void appendMonthlyOverview(LinearLayout page, MonthlySummary summary) {
        append(page, monthControls(), ROW_GAP);
        append(page, spendingTotal(summary), ROW_GAP);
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
        append(page, range, 10);

        ScrollView scroller = new ScrollView(this);
        LinearLayout report = vertical();
        scroller.addView(report);
        page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));
        List<Entry> entries = ledger.inMonths(trendStart, trendEnd);
        MonthlySummary summary = MonthlySummary.spending(entries);
        append(report, spendingTotal(summary, "區間總支出"), 14);
        append(report, monthlyChart(summary), 12);
        append(report, categoryChart(summary, "區間分類支出"), 12);
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private String trendRangeLabel() {
        return MONTH.format(trendStart) + " 至 " + MONTH.format(trendEnd);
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
        LinearLayout card = vertical();
        card.setBackground(tile(surface, surface, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        append(card, text("金額（NT$）", 12, secondary, false), 0);
        YearMonth first = trendStart;
        int count = Math.toIntExact(ChronoUnit.MONTHS.between(first, trendEnd) + 1);
        double[] values = new double[count];
        String[] labels = new String[count];
        for (int index = 0; index < count; index++) {
            YearMonth selected = first.plusMonths(index);
            values[index] = summary.months.getOrDefault(selected, BigDecimal.ZERO).doubleValue();
            labels[index] = selected.getYear() + "/" + selected.getMonthValue();
        }
        TextView readout = text("", 14, secondary, false);
        readout.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        SpendingBars bars = new SpendingBars(this, values, labels, "每月支出柱狀圖，橫軸為月份，縱軸為新台幣金額",
                secondary, border, action, index -> {
                    YearMonth selected = first.plusMonths(index);
                    readout.setText(MONTH.format(selected) + "  ·  NT$ "
                            + money(summary.months.getOrDefault(selected, BigDecimal.ZERO)));
                });
        card.addView(bars, new LinearLayout.LayoutParams(MATCH, dp(216)));
        TextView axis = text("月份", 12, secondary, false);
        axis.setGravity(Gravity.END);
        append(card, axis, 0);
        append(card, readout, 4);
        return card;
    }

    private void showCategoryDetails() {
        LinearLayout page = page();
        append(page, subpageTitle(categoryLabel(analysisCategory), monthlyTrend ? "返回每月支出趨勢" : "返回分析", () -> {
            analysisCategory = null;
            showAnalysis();
        }), 0);
        append(page, text(monthlyTrend ? trendRangeLabel() : MONTH.format(month), 16, secondary, false), 4);
        List<Entry> entries = new ArrayList<>();
        List<Entry> source = monthlyTrend ? ledger.inMonths(trendStart, trendEnd) : ledger.inMonth(month);
        for (Entry entry : source) {
            if ("支出".equals(entry.type) && entry.category.trim().equals(analysisCategory)) entries.add(entry);
        }
        append(page, spendingTotal(MonthlySummary.spending(entries), "類別支出"), 10);
        ListView list = new ListView(this);
        list.setDivider(null);
        if (entries.isEmpty()) list.addFooterView(emptyMessage("這個類別沒有記錄"), null, false);
        list.setAdapter(new EntryRows(entries, null));
        list.setOnItemClickListener((items, item, position, id) -> {
            HistoryRow row = (HistoryRow) items.getItemAtPosition(position);
            if (row != null && row.entry != null) showEditor(row.entry, row.date);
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

    private View categoryChart(MonthlySummary summary, String title) {
        LinearLayout card = vertical();
        card.setBackground(tile(surface, surface, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        append(card, text(title, 18, foreground, true), 0);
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
                    selected.setText(day + " 日  ·  NT$ "
                            + money(summary.days.getOrDefault(chartMonth.atDay(day), BigDecimal.ZERO)));
                });
        card.addView(bars, new LinearLayout.LayoutParams(MATCH, dp(178)));
        TextView x = text("日期", 12, secondary, false);
        x.setGravity(Gravity.END);
        append(card, x, 0);
        append(card, selected, 4);
        LocalDate today = LocalDate.now();
        int days = chartMonth.isAfter(YearMonth.from(today)) ? 0
                : (chartMonth.equals(YearMonth.from(today)) ? today.getDayOfMonth() : chartMonth.lengthOfMonth());
        String average = "—";
        if (days > 0) {
            LocalDate lastDay = chartMonth.atDay(days);
            BigDecimal elapsedExpense = BigDecimal.ZERO;
            for (Map.Entry<LocalDate, BigDecimal> day : summary.days.entrySet()) {
                if (!day.getKey().isAfter(lastDay)) elapsedExpense = elapsedExpense.add(day.getValue());
            }
            average = (summary.converted ? "約 " : "") + "NT$ "
                    + money(elapsedExpense.divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP));
        }
        append(card, text("每日平均支出  " + average, 16, foreground, true), 10);
        String basis = days == 0 ? "這個月尚未開始" : "按 " + days + " 天計算，含無支出日";
        if (summary.pending > 0) basis += "，待換算金額未計入";
        append(card, text(basis, 13, secondary, false), 4);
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
        addSettingsLink(content, "交易類別", SettingsPage.CATEGORIES);
        addSettingsLink(content, "資料管理", SettingsPage.DATA);
        addSettingsLink(content, "雲端備份", SettingsPage.BACKUP);
        addSettingsLink(content, "外觀", SettingsPage.APPEARANCE);
        append(content, text("版本 " + versionName(), 14, secondary, false), SECTION_GAP);
        append(content, text("更新日期 " + getString(R.string.release_date), 14, secondary, false), 6);
        showPage(page, true);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException unavailable) {
            return "—";
        }
    }

    private void addSettingsLink(LinearLayout content, String label, SettingsPage destination) {
        Button link = fieldButton(label);
        setButtonIcons(link, 0, R.drawable.icon_next);
        link.setOnClickListener(view -> openSettings(destination));
        append(content, link, ROW_GAP);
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
        Button export = button("匯出 CSV", true);
        export.setOnClickListener(view -> openCsv(true));
        append(content, export, SECTION_GAP);
        Button importCsv = button("匯入 CSV", false);
        importCsv.setOnClickListener(view -> openCsv(false));
        append(content, importCsv, ROW_GAP);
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
        append(content, text("App 圖示", 17, foreground, true), SECTION_GAP);
        Appearance.Launcher launcher = Appearance.launcher(this);
        for (Appearance.Launcher option : Appearance.Launcher.values()) {
            LinearLayout row = appearanceOption(option.label, option == launcher, () -> {
                if (option != launcher) changeLauncher(option);
            });
            ImageView preview = new ImageView(this);
            preview.setImageResource(option.icon);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(preview, 0, new LinearLayout.LayoutParams(dp(38), dp(38)));
            append(content, row, ROW_GAP);
        }
        append(content, text("更換圖示後，重新開啟 App 會回到外觀頁。", 13, secondary, false), 8);
        append(content, text("介面配色", 17, foreground, true), SECTION_GAP);
        for (Appearance.Palette option : Appearance.Palette.values()) {
            LinearLayout row = appearanceOption(option.label, option == palette, () -> {
                if (option == palette) return;
                Appearance.setPalette(this, option);
                recreate();
            });
            ContextThemeWrapper preview = new ContextThemeWrapper(this, option.style);
            TypedArray colors = preview.obtainStyledAttributes(R.styleable.AppPalette);
            int previewBackground;
            int previewAction;
            try {
                previewBackground = colors.getColor(R.styleable.AppPalette_paletteBackground, 0);
                previewAction = colors.getColor(R.styleable.AppPalette_paletteAction, 0);
            } finally {
                colors.recycle();
            }
            View swatch = new View(this);
            swatch.setBackground(tile(previewAction, previewBackground, 12));
            row.addView(swatch, 0, new LinearLayout.LayoutParams(dp(24), dp(24)));
            append(content, row, ROW_GAP);
        }
        showPage(page, true);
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
        row.setMinimumHeight(dp(58));
        row.setPadding(dp(12), dp(7), dp(12), dp(7));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null,
                tile(surface, border, 12)));
        row.setSelected(chosen);
        row.setFocusable(true);
        row.setContentDescription(label + (chosen ? "，目前使用" : ""));
        row.setOnClickListener(view -> select.run());
        TextView name = text(label, 16, foreground, true);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(0, WRAP, 1);
        title.setMarginStart(dp(12));
        row.addView(name, title);
        if (chosen) {
            TextView checked = text("使用中", 13, action, true);
            checked.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(checked);
        }
        return row;
    }

    private void addBackupSettings(LinearLayout settings) {
        backupStatus = text("", 14, secondary, false);
        backupStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        append(settings, backupStatus, SECTION_GAP);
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
            disconnect.setOnClickListener(view -> alert("解除連結 Dropbox？")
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
        List<Category> categories = ledger.categories();
        CategoryDrag drag = new CategoryDrag(list, rows, categories);
        for (int index = 0; index < categories.size(); index++) {
            Category category = categories.get(index);
            LinearLayout line = horizontal();
            int position = index;
            ImageButton handle = iconButton(R.drawable.icon_drag, "排序 " + category.name,
                    () -> drag.showActions(position));
            drag.setHandle(handle, line, position);
            line.addView(handle, new LinearLayout.LayoutParams(dp(48), dp(48)));
            Button row = fieldButton(category.name);
            setCategoryIcons(row, category.iconKey, R.drawable.icon_next, foreground);
            row.setOnClickListener(view -> editCategory(category));
            line.addView(row, new LinearLayout.LayoutParams(0, WRAP, 1));
            append(rows, line, ROW_GAP);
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
            if (target >= 0) rows.getChildAt(target).setForeground(tile(Color.TRANSPARENT, action, 8));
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
        icons.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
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
                        tile(selected ? activeContainer : surface, selected ? action : border, 8), null));
            }
            return row;
        }
    }

    private int pickerHeight() {
        return dp(Math.min(360, getResources().getConfiguration().screenHeightDp / 2));
    }

    private void confirmCategoryRemoval(Category category) {
        alert("刪除「" + category.name + "」？")
                .setMessage("既有交易會保留這個類別。")
                .setNegativeButton("取消", null).setPositiveButton("刪除", (dialog, which) -> {
                    ledger.removeCategory(category.name);
                    BackupJobs.changed(this);
                    showCategorySettings();
                }).show();
    }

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
        alert(title)
                .setMessage(reason)
                .setPositiveButton("好", null).show();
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
        TextView heading = text(title, 28, foreground, false);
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
        link.setMinWidth(dp(48));
        link.setPadding(dp(4), 0, dp(4), 0);
        link.setTextColor(this.action);
        link.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), null,
                tile(surface, surface, 16)));
        link.setOnClickListener(view -> action.run());
        return link;
    }

    private LinearLayout subpageTitle(String title, String backLabel, Runnable back) {
        return titleBar(title, iconButton(R.drawable.icon_back, backLabel, back), null);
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

    private void setCategoryIcons(Button button, String key, int trailing, int color) {
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(materialIcons.drawable(key, color, dp(26)), null,
                tintedIcon(trailing, color), null);
        button.setCompoundDrawablePadding(dp(12));
    }

    private AlertDialog.Builder alert(String title) {
        TextView heading = text(title, 20, foreground, true);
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

        EntryRows(List<Entry> entries, YearMonth visibleMonth) {
            addDates = visibleMonth != null;
            if (addDates) {
                int entryIndex = 0;
                for (int day = visibleMonth.lengthOfMonth(); day > 0; day--) {
                    LocalDate date = visibleMonth.atDay(day);
                    rows.add(new HistoryRow(date, null));
                    while (entryIndex < entries.size() && date.equals(entries.get(entryIndex).date)) {
                        rows.add(new HistoryRow(date, entries.get(entryIndex++)));
                    }
                }
                return;
            }
            LocalDate priorDate = null;
            for (Entry entry : entries) {
                if (!entry.date.equals(priorDate)) {
                    rows.add(new HistoryRow(entry.date, null));
                    priorDate = entry.date;
                }
                rows.add(new HistoryRow(entry.date, entry));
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
                FrameLayout group = recycled instanceof FrameLayout ? (FrameLayout) recycled : new FrameLayout(MainActivity.this);
                LinearLayout line;
                if (group.getChildCount() == 0) {
                    group.setPadding(0, dp(10), 0, dp(4));
                    line = horizontal();
                    line.setMinimumHeight(dp(48));
                    line.setPadding(dp(12), 0, dp(12), 0);
                    line.addView(text("", 15, secondary, true), new LinearLayout.LayoutParams(0, WRAP, 1));
                    if (addDates) addTrailingIcon(line, R.drawable.icon_add);
                    group.addView(line, new FrameLayout.LayoutParams(MATCH, WRAP));
                } else {
                    line = (LinearLayout) group.getChildAt(0);
                }
                boolean today = addDates && record.date.equals(LocalDate.now());
                TextView label = (TextView) line.getChildAt(0);
                label.setText(DAY.format(record.date) + (today ? " · 今天" : ""));
                label.setTextColor(today ? action : secondary);
                int fill = today ? activeContainer : navigationSurface;
                line.setBackground(tile(fill, fill, 10));
                group.setContentDescription(DATE.format(record.date) + (addDates ? "，新增記錄" : ""));
                return group;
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
            setPadding(0, dp(4), 0, dp(4));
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
            String backLabel = screen == Screen.ANALYSIS ? "返回分析" : "返回記錄";
            append(page, subpageTitle(id == 0 ? "新增記錄" : "編輯記錄", backLabel, this::leaveEditor), 0);

            ScrollView scroller = new ScrollView(MainActivity.this);
            scroller.setClipToPadding(false);
            LinearLayout fields = vertical();
            fields.setPadding(0, dp(SECTION_GAP), 0, dp(SECTION_GAP));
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
            if (!category.trim().isEmpty()) {
                for (Category candidate : ledger.categories()) {
                    if (candidate.name.equalsIgnoreCase(category.trim())) {
                        updateCategoryButton(candidate);
                        break;
                    }
                }
            }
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
            showPage(page, false);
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
                cell.setMinimumHeight(dp(60));
                cell.setPadding(dp(8), dp(10), dp(8), dp(10));
                cell.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
                cell.setTextColor(color);
                cell.setSelected(checked);
                if (checked) {
                    cell.setContentDescription(choice.name + "，目前選取");
                    current = cell;
                }
                cell.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                        tile(checked ? activeContainer : surface, checked ? action : border, 12), null));
                cell.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        materialIcons.drawable(choice.iconKey, color, dp(24)), null, null, null);
                cell.setCompoundDrawablePadding(dp(6));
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
            setCategoryIcons(categoryButton, selected.iconKey, R.drawable.icon_next, foreground);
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
                        keyView.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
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
