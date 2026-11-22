package com.eliot.accountbook;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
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
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Locale ZH = Locale.TAIWAN;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu/MM/dd（E）", ZH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("uuuu 年 M 月", ZH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M 月 d 日  E", ZH);
    private static final List<String> CATEGORIES = Arrays.asList(
            "Eat", "Dance", "Body", "生活用品", "娛樂", "其他", "Medical",
            "進修", "房租", "交通", "服飾", "服務訂閱");
    private static final int[] CATEGORY_COLORS = {
            0xff347357, 0xff6866b6, 0xffc46f42, 0xff2e7a93, 0xffad5477, 0xff698345,
            0xffb48a2d, 0xffaa513e, 0xff5377a7, 0xff728f85, 0xff8c658a, 0xffb67581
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
    private boolean calendarOpen;
    private boolean csvBusy;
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
        Bundle savedEditor = state == null ? null : state.getBundle("editor");
        if (state != null) {
            screen = Screen.valueOf(state.getString("screen", Screen.ADD.name()));
            month = YearMonth.parse(state.getString("month", month.toString()));
            calendarOpen = state.getBoolean("calendar");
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
        state.putBoolean("calendar", calendarOpen);
        if (editor != null) {
            state.putBundle("editor", editor.snapshot());
            state.putBundle("original", editor.original);
        }
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        fxExecutor.shutdownNow();
        ledger.close();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (editor != null) {
            editor.back();
        } else if (screen != Screen.RECORDS) {
            openScreen(Screen.RECORDS);
        } else {
            super.onBackPressed();
        }
    }

    private void openScreen(Screen next) {
        attemptedMonthQuotes.clear();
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
        Button calendar = button(calendarOpen ? "收合月曆" : "選日期新增", false);
        calendar.setOnClickListener(view -> {
            calendarOpen = !calendarOpen;
            showRecords();
        });
        append(page, calendar, 8);

        ListView list = new ListView(this);
        list.setDivider(null);
        if (calendarOpen) list.addHeaderView(calendar(), null, false);
        if (entries.isEmpty()) {
            list.addFooterView(emptyMessage("這個月還沒有記錄"), null, false);
        }
        list.setAdapter(new EntryRows(entries));
        list.setOnItemClickListener((items, view, position, id) -> {
            Object item = items.getItemAtPosition(position);
            if (item instanceof HistoryRow) {
                HistoryRow row = (HistoryRow) item;
                calendarOpen = false;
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
        Button previous = button("‹", false);
        previous.setContentDescription("上個月");
        previous.setTextSize(22);
        previous.setOnClickListener(view -> changeMonth(month.minusMonths(1)));
        row.addView(previous, new LinearLayout.LayoutParams(dp(48), WRAP));
        Button label = button(MONTH.format(month), false);
        label.setContentDescription(MONTH.format(month) + "，選擇月份");
        label.setOnClickListener(view -> chooseDate("選擇月份", month.atDay(1),
                date -> changeMonth(YearMonth.from(date))));
        LinearLayout.LayoutParams center = new LinearLayout.LayoutParams(0, WRAP, 1);
        center.setMargins(dp(8), 0, dp(8), 0);
        row.addView(label, center);
        Button next = button("›", false);
        next.setContentDescription("下個月");
        next.setTextSize(22);
        next.setOnClickListener(view -> changeMonth(month.plusMonths(1)));
        row.addView(next, new LinearLayout.LayoutParams(dp(48), WRAP));
        return row;
    }

    private void changeMonth(YearMonth selected) {
        month = selected;
        attemptedMonthQuotes.clear();
        renderScreen();
    }

    private LinearLayout calendar() {
        LinearLayout grid = vertical();
        grid.setPadding(0, dp(4), 0, dp(8));
        LinearLayout weekdays = horizontal();
        for (String name : Arrays.asList("日", "一", "二", "三", "四", "五", "六")) {
            TextView label = text(name, 13, secondary, true);
            label.setGravity(Gravity.CENTER);
            weekdays.addView(label, new LinearLayout.LayoutParams(0, dp(28), 1));
        }
        append(grid, weekdays, 0);
        LocalDate today = LocalDate.now();
        int start = month.atDay(1).getDayOfWeek().getValue() % 7;
        int cells = start + month.lengthOfMonth();
        for (int offset = 0; offset < cells; offset += 7) {
            LinearLayout week = horizontal();
            for (int cell = offset; cell < offset + 7; cell++) {
                int day = cell - start + 1;
                View item = new View(this);
                if (day >= 1 && day <= month.lengthOfMonth()) {
                    LocalDate date = month.atDay(day);
                    Button dateButton = button(Integer.toString(day), false);
                    dateButton.setPadding(0, 0, 0, 0);
                    dateButton.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
                            date.equals(today) ? tile(activeContainer, activeContainer, 32) : null, null));
                    dateButton.setContentDescription(DATE.format(date) + "，新增記錄");
                    dateButton.setOnClickListener(view -> {
                        calendarOpen = false;
                        showEditor(null, date, false);
                    });
                    item = dateButton;
                }
                week.addView(item, new LinearLayout.LayoutParams(0, dp(48), 1));
            }
            append(grid, week, 0);
        }
        return grid;
    }

    private void showAnalysis() {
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
        showPage(page, true);
        refreshPendingQuotes(entries);
    }

    private View spendingTotal(MonthlySummary summary) {
        LinearLayout card = vertical();
        card.setBackground(tile(activeContainer, activeContainer, 20));
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        append(card, text("本月支出", 14, onActiveContainer, true), 0);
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
            for (Map.Entry<String, BigDecimal> category : categories) {
                if (category.getValue().signum() <= 0) break;
                sweeps.add(category.getValue().multiply(BigDecimal.valueOf(360))
                        .divide(positiveTotal, 6, RoundingMode.HALF_UP).floatValue());
                colors.add(categoryColor(category.getKey()));
            }
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH, dp(210));
            size.topMargin = dp(8);
            card.addView(new SpendingPie(this, sweeps, colors), size);
        }
        for (Map.Entry<String, BigDecimal> category : categories) {
            BigDecimal value = category.getValue();
            String share = value.signum() > 0 ? value.multiply(BigDecimal.valueOf(100))
                    .divide(positiveTotal, 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%" : "";
            append(card, categoryLine(category.getKey(), value, share), 10);
        }
        return card;
    }

    private int categoryColor(String label) {
        int index = CATEGORIES.indexOf(label);
        return CATEGORY_COLORS[index >= 0 ? index : Math.floorMod(label.hashCode(), CATEGORY_COLORS.length)];
    }

    private LinearLayout categoryLine(String category, BigDecimal amount, String share) {
        LinearLayout row = horizontal();
        View dot = new View(this);
        int color = categoryColor(category);
        dot.setBackground(tile(color, color, 6));
        LinearLayout.LayoutParams dotSize = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotSize.rightMargin = dp(10);
        row.addView(dot, dotSize);
        row.addView(text(category.isEmpty() ? "未分類" : category, 15, foreground, false),
                new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView value = text(money(amount) + (share.isEmpty() ? "" : "  ·  " + share), 15, foreground, true);
        row.addView(value, new LinearLayout.LayoutParams(WRAP, WRAP));
        return row;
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
                worker.saveQuote(currency, date, result);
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
        ScrollView scroller = new ScrollView(this);
        scroller.addView(settings);
        page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));
        showPage(page, true);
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
        if (request != PICK_CSV && request != CREATE_CSV) return;
        if (result != RESULT_OK || data == null || data.getData() == null) {
            csvBusy = false;
            return;
        }
        Uri uri = data.getData();
        csvBusy = true;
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
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return heading;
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
        input.setBackground(tile(surface, border, 8));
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

        EntryRows(List<Entry> entries) {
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
        @Override public int getItemViewType(int position) { return getItem(position).entry == null ? 0 : 1; }
        @Override public int getCount() { return rows.size(); }
        @Override public HistoryRow getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            HistoryRow record = getItem(position);
            if (record.entry == null) {
                TextView day = recycled instanceof TextView ? (TextView) recycled : text("", 15, secondary, true);
                day.setMinHeight(dp(48));
                day.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                day.setPadding(dp(10), 0, dp(10), 0);
                day.setText(DAY.format(record.date) + "   ＋");
                day.setContentDescription(DATE.format(record.date) + "，新增記錄");
                return day;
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
                LinearLayout heading = horizontal();
                Button back = button("返回", false);
                back.setOnClickListener(view -> back());
                heading.addView(back, new LinearLayout.LayoutParams(WRAP, WRAP));
                TextView title = pageTitle(id == 0 ? "新增記錄" : "編輯記錄");
                title.setPadding(dp(12), 0, 0, 0);
                heading.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1));
                append(page, heading, 0);
            }

            ScrollView scroller = new ScrollView(MainActivity.this);
            scroller.setClipToPadding(false);
            LinearLayout fields = vertical();
            fields.setPadding(0, dp(14), 0, dp(12));
            scroller.addView(fields, new ScrollView.LayoutParams(MATCH, WRAP));
            page.addView(scroller, new LinearLayout.LayoutParams(MATCH, 0, 1));

            amount = input(values.getString("amount", ""), "0",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            amount.setSingleLine(true);
            amount.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
            amount.setTextSize(27);
            amount.setShowSoftInputOnFocus(false);
            amount.setSelectAllOnFocus(true);
            label(fields, "金額", amount, 0);
            keypad = createKeypad();
            keypad.setVisibility(View.GONE);
            append(fields, keypad, 6);
            amount.setOnFocusChangeListener((view, focused) -> {
                if (focused) {
                    hideKeyboard(amount);
                    keypad.setVisibility(View.VISIBLE);
                } else {
                    closeKeypad();
                }
            });
            amount.setOnClickListener(view -> keypad.setVisibility(View.VISIBLE));
            amount.setOnKeyListener((view, keyCode, event) -> {
                if (keyCode != KeyEvent.KEYCODE_ENTER && keyCode != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
                if (event.getAction() == KeyEvent.ACTION_UP) finishAmount();
                return true;
            });

            categoryButton = fieldButton(category.trim().isEmpty() ? "選擇類別" : category.trim());
            categoryButton.setOnClickListener(view -> openCategory());
            label(fields, "類別", categoryButton, 13);

            note = input(values.getString("note", ""), "選填", InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            label(fields, "備註", note, 13);

            Button dateButton = fieldButton(DATE.format(date));
            dateButton.setOnClickListener(view -> {
                closeKeypad();
                hideKeyboard(note);
                chooseDate("消費日期", date, selected -> {
                    if (date.equals(selected)) return;
                    date = selected;
                    dateButton.setText(DATE.format(date));
                    quote = null;
                    loadQuote();
                });
            });
            label(fields, "消費日期", dateButton, 13);

            currencyButton = fieldButton(Currencies.label(currency));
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

            Button save = button(id == 0 ? "儲存記錄" : "儲存修改", true);
            save.setOnClickListener(view -> save());
            append(page, save, 5);
            showPage(page, topLevel);
            page.requestFocus();
            if (quote == null) loadQuote();
            else displayQuote();
        }

        private void openCategory() {
            closeKeypad();
            hideKeyboard(amount);
            String selected = category.trim();
            chooseValue("類別", categoryChoices(selected), selected, value -> {
                category = value;
                categoryButton.setText(value);
                categoryButton.setError(null);
            });
        }

        private void chooseCurrency() {
            List<String> options = new ArrayList<>(Currencies.COMMON);
            if (!options.contains(currency)) options.add(currency);
            String[] labels = new String[options.size()];
            for (int i = 0; i < options.size(); i++) labels[i] = Currencies.label(options.get(i));
            new AlertDialog.Builder(MainActivity.this).setTitle("選擇幣別")
                    .setSingleChoiceItems(labels, options.indexOf(currency), (dialog, index) -> {
                        selectCurrency(options.get(index));
                        dialog.dismiss();
                    })
                    .setNeutralButton("其他幣別", (dialog, which) ->
                            customValue("幣別", value -> selectCurrency(Currencies.code(value))))
                    .setNegativeButton("取消", null).show();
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
                    {".", "0", "=", "÷"}, {"清除", "退格", "完成"}};
            for (String[] keys : rows) {
                LinearLayout row = horizontal();
                for (int index = 0; index < keys.length; index++) {
                    String key = keys[index];
                    Button button = button(key, "完成".equals(key));
                    button.setFocusable(true);
                    LinearLayout.LayoutParams margin = new LinearLayout.LayoutParams(0, WRAP, 1);
                    if (index != 0) margin.leftMargin = dp(5);
                    row.addView(button, margin);
                    button.setOnClickListener(view -> enterKey(key));
                }
                append(keypad, row, 4);
            }
            return keypad;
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
            if ("清除".equals(key)) {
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
            leave(() -> openScreen(Screen.RECORDS));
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

        private void save() {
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
            openScreen(Screen.RECORDS);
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

    private List<String> categoryChoices(String selected) {
        LinkedHashSet<String> values = new LinkedHashSet<>(CATEGORIES);
        for (String category : ledger.choices("category")) {
            if (!category.trim().isEmpty()) values.add(category.trim());
        }
        if (!selected.isEmpty()) values.add(selected);
        return new ArrayList<>(values);
    }

    private void chooseValue(String label, List<String> values, String selected, Consumer<String> set) {
        new AlertDialog.Builder(this).setTitle("選擇" + label)
                .setSingleChoiceItems(values.toArray(new String[0]), values.indexOf(selected), (dialog, which) -> {
                    set.accept(values.get(which));
                    dialog.dismiss();
                })
                .setNeutralButton("自訂" + label, (dialog, which) -> customValue(label, set))
                .setNegativeButton("取消", null).show();
    }

    private void customValue(String label, Consumer<String> set) {
        EditText value = input("", "幣別".equals(label) ? "幣別代碼，例如 CHF" : label, InputType.TYPE_CLASS_TEXT);
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setPadding(dp(20), dp(8), dp(20), 0);
        wrapper.addView(value, new FrameLayout.LayoutParams(MATCH, WRAP));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("自訂" + label)
                .setView(wrapper).setNegativeButton("取消", null).setPositiveButton("確定", null).create();
        dialog.setOnShowListener(shown -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                String edited = value.getText().toString().trim();
                if (edited.isEmpty()) value.setError("請填寫" + label + "。");
                else {
                    try {
                        set.accept(edited);
                        dialog.dismiss();
                    } catch (IllegalArgumentException invalid) {
                        value.setError("請輸入有效的幣別代碼。");
                    }
                }
            });
            value.requestFocus();
        });
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
    }
}
