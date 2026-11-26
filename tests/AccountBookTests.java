package com.eliot.accountbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class AccountBookTests {
    private static int passed;

    public static void main(String[] args) throws Exception {
        testAmountCalculation();
        testCsvRoundTripAndWeekdays();
        testCsvLimits();
        testCsvFormulaSanitization();
        testBackupArchiveRoundTripAndSecurity();
        testFrankfurterParsing();
        testMonthlySummary();
        System.out.println("ALL " + passed + " TESTS PASSED.");
    }

    private static void testAmountCalculation() {
        checkEq("700", AmountCalculation.evaluate("100+200×3"));
        checkEq("33.33", AmountCalculation.evaluate("100÷3"));
        checkEq("12.5", AmountCalculation.evaluate("25 − 12.5"));
        expectThrows(() -> AmountCalculation.evaluate("100÷0"), ArithmeticException.class);
        expectThrows(() -> AmountCalculation.evaluate("100+"), NumberFormatException.class);
        expectThrows(() -> AmountCalculation.evaluate(null), NumberFormatException.class);
        StringBuilder oversized = new StringBuilder();
        for (int i = 0; i < AmountCalculation.MAX_EXPRESSION_LENGTH + 1; i++) oversized.append('1');
        expectThrows(() -> AmountCalculation.evaluate(oversized.toString()), NumberFormatException.class);
        passed++;
    }

    private static void testCsvRoundTripAndWeekdays() throws Exception {
        String csv = "日期,類型,帳號,類別,金額,手續費,備註\r\n"
                + "2026/11/24 (週二),支出,台幣,Eat,180,0,拉麵,加蛋\r\n"
                + "2026/11/23 (Tue),支出,日幣,交通,1200,15,Suica\r\n"
                + "2026/11/22 (周日),收入,台幣,其他,500,0,退款\r\n";
        PiggyCsv.Batch batch = PiggyCsv.read(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        checkEq(3, batch.entries.size());
        checkEq("拉麵,加蛋", batch.entries.get(0).note);
        checkEq("JPY", batch.entries.get(1).currency);
        checkEq(1500L, batch.entries.get(1).fee);
        checkEq("收入", batch.entries.get(2).type);

        // Round-trip FX 10-column CSV
        Entry fxEntry = new Entry(0, LocalDate.of(2026, 11, 20), "支出", "USD", "Eat",
                1250, 0, "Coffee", "USD", new FxQuote(new BigDecimal("32.15"), LocalDate.of(2026, 11, 19)));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PiggyCsv.write(out, Collections.singletonList(fxEntry), false);
        PiggyCsv.Batch reloaded = PiggyCsv.read(new ByteArrayInputStream(out.toByteArray()));
        checkEq(1, reloaded.entries.size());
        checkEq("USD", reloaded.entries.get(0).currency);
        checkEq("32.15", reloaded.entries.get(0).quote.rate.toPlainString());
        passed++;
    }

    private static void testCsvLimits() {
        // 1. Byte size limit
        StringBuilder huge = new StringBuilder("日期,類型,帳號,類別,金額,手續費,備註\n");
        for (int i = 0; i < 40; i++) huge.append("2026/11/24 (週二),支出,台幣,Eat,100,0,hello\n");
        expectThrows(() -> PiggyCsv.read(new ByteArrayInputStream(huge.toString().getBytes(StandardCharsets.UTF_8)),
                true, 200, PiggyCsv.MAX_ROWS), IOException.class);

        // 2. Row count limit
        expectThrows(() -> PiggyCsv.read(new ByteArrayInputStream(huge.toString().getBytes(StandardCharsets.UTF_8)),
                true, PiggyCsv.MAX_BYTES, 10), IOException.class);

        // 3. Field length limit
        StringBuilder longField = new StringBuilder("日期,類型,帳號,類別,金額,手續費,備註\n2026/11/24 (週二),支出,台幣,Eat,100,0,");
        for (int i = 0; i < PiggyCsv.MAX_FIELD_CHARS + 5; i++) longField.append('a');
        expectThrows(() -> PiggyCsv.read(new ByteArrayInputStream(longField.toString().getBytes(StandardCharsets.UTF_8))),
                IOException.class);
        passed++;
    }

    private static void testCsvFormulaSanitization() throws Exception {
        checkEq("'=SUM(A1:A5)", PiggyCsv.neutralizeFormula("=SUM(A1:A5)"));
        checkEq("'+1+2", PiggyCsv.neutralizeFormula("+1+2"));
        checkEq("'-50", PiggyCsv.neutralizeFormula("-50"));
        checkEq("'@cmd", PiggyCsv.neutralizeFormula("@cmd"));
        checkEq("'  =1+1", PiggyCsv.neutralizeFormula("  =1+1"));
        checkEq("午餐 150", PiggyCsv.neutralizeFormula("午餐 150"));

        Entry tricky = new Entry(0, LocalDate.of(2026, 11, 24), "支出", "台幣", "Eat",
                15000, 0, "=HYPERLINK(\"http://evil\")", "TWD", null);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        PiggyCsv.write(raw, Collections.singletonList(tricky), false);
        String rawText = raw.toString("UTF-8");
        checkTrue(!rawText.startsWith("\uFEFF"), "Raw export should not include BOM");
        checkTrue(rawText.contains("\"=HYPERLINK(\"\"http://evil\"\")\""), "Raw export preserves exact text");

        ByteArrayOutputStream safe = new ByteArrayOutputStream();
        PiggyCsv.write(safe, Collections.singletonList(tricky), true);
        String safeText = safe.toString("UTF-8");
        checkTrue(safeText.startsWith("\uFEFF"), "Spreadsheet-safe export starts with UTF-8 BOM");
        checkTrue(safeText.contains("\"'=HYPERLINK(\"\"http://evil\"\")\""), "Spreadsheet-safe export prefixes apostrophe");
        passed++;
    }

    private static void testBackupArchiveRoundTripAndSecurity() throws Exception {
        List<Entry> entries = Arrays.asList(
                new Entry(1, LocalDate.of(2026, 11, 24), "支出", "台幣", "Eat", 12000, 0, "便當", "TWD", null),
                new Entry(2, LocalDate.of(2026, 11, 23), "支出", "JPY", "交通", 50000, 0, "電車", "JPY",
                        new FxQuote(new BigDecimal("0.215"), LocalDate.of(2026, 11, 23)))
        );
        List<BackupArchive.SavedCategory> categories = Arrays.asList(
                new BackupArchive.SavedCategory("Eat", 0, "symbols_outlined:ramen_dining", true),
                new BackupArchive.SavedCategory("交通", 9, "symbols_outlined:train", true),
                new BackupArchive.SavedCategory("舊分類", 5, "symbols_outlined:label", false)
        );
        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
        BackupArchive.write(zipBytes, entries, categories);

        BackupArchive.Snapshot snapshot = BackupArchive.readAny(new ByteArrayInputStream(zipBytes.toByteArray()));
        checkTrue(snapshot.fromZip, "ZIP should be auto-detected");
        checkEq(2, snapshot.ledger.entries.size());
        checkEq(3, snapshot.categories.size());
        checkEq(2, snapshot.activeCategoryCount());
        checkEq("symbols_outlined:ramen_dining", snapshot.categories.get(0).iconKey);
        checkEq("0.215", snapshot.ledger.entries.get(1).quote.rate.toPlainString());

        // Auto-detect plain Piggy CSV through readAny
        String plainCsv = "日期,類型,帳號,類別,金額,手續費,備註\r\n2026/11/24 (週二),支出,台幣,Eat,180,0,麵\r\n";
        BackupArchive.Snapshot csvSnap = BackupArchive.readAny(
                new ByteArrayInputStream(plainCsv.getBytes(StandardCharsets.UTF_8)));
        checkTrue(!csvSnap.fromZip, "CSV should be auto-detected as non-ZIP");
        checkEq(1, csvSnap.ledger.entries.size());
        checkEq(0, csvSnap.categories.size());

        // Reject ZIP Slip path traversal
        ByteArrayOutputStream evilZip = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(evilZip)) {
            zos.putNextEntry(new ZipEntry("../evil.txt"));
            zos.write("nope".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        expectThrows(() -> BackupArchive.read(new ByteArrayInputStream(evilZip.toByteArray())), IOException.class);

        // Reject oversized archive expansion
        expectThrows(() -> BackupArchive.read(new ByteArrayInputStream(zipBytes.toByteArray()), 100, 100),
                IOException.class);
        passed++;
    }

    private static void testFrankfurterParsing() throws Exception {
        String ok = "{\"base\":\"USD\",\"quote\":\"TWD\",\"date\":\"2026-11-23\",\"rate\":32.15}";
        FxQuote quote = Frankfurter.parse(ok, "USD", LocalDate.of(2026, 11, 24));
        checkEq("32.15", quote.rate.toPlainString());
        checkEq(LocalDate.of(2026, 11, 23), quote.quotedOn);

        // Reject future quote date
        expectThrows(() -> Frankfurter.parse(ok, "USD", LocalDate.of(2026, 11, 22)), IOException.class);
        // Reject mismatched currency
        expectThrows(() -> Frankfurter.parse(ok, "EUR", LocalDate.of(2026, 11, 24)), IOException.class);
        passed++;
    }

    private static void testMonthlySummary() {
        List<Entry> entries = Arrays.asList(
                new Entry(1, LocalDate.of(2026, 11, 24), "支出", "台幣", "Eat", 10000, 0, "", "TWD", null),
                new Entry(2, LocalDate.of(2026, 11, 24), "支出", "USD", "Eat", 1000, 0, "", "USD",
                        new FxQuote(new BigDecimal("32"), LocalDate.of(2026, 11, 24))),
                new Entry(3, LocalDate.of(2026, 11, 24), "支出", "EUR", "交通", 500, 0, "", "EUR", null),
                new Entry(4, LocalDate.of(2026, 11, 24), "收入", "台幣", "薪資", 500000, 0, "", "TWD", null)
        );
        MonthlySummary summary = MonthlySummary.spending(entries);
        checkEq("420.00", summary.expense.toPlainString());
        checkEq(1, summary.pending);
        checkTrue(summary.converted, "Should flag converted");
        passed++;
    }

    private static void checkEq(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected <" + expected + "> but got <" + actual + ">");
        }
    }

    private static void checkTrue(boolean condition, String msg) {
        if (!condition) throw new AssertionError(msg);
    }

    private interface Action { void run() throws Exception; }

    private static void expectThrows(Action action, Class<? extends Throwable> expected) {
        try {
            action.run();
        } catch (Throwable thrown) {
            if (expected.isInstance(thrown)) return;
            throw new AssertionError("Expected " + expected.getSimpleName() + " but got " + thrown, thrown);
        }
        throw new AssertionError("Expected " + expected.getSimpleName() + " to be thrown");
    }
}
