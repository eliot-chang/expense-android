package com.eliot.accountbook;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class MonthlySummary {
    BigDecimal expense = BigDecimal.ZERO;
    int pending;
    boolean converted;
    final Map<String, BigDecimal> categories = new TreeMap<>();
    final Map<YearMonth, BigDecimal> months = new TreeMap<>();
    final Map<LocalDate, BigDecimal> days = new TreeMap<>();

    static MonthlySummary spending(List<Entry> entries) {
        MonthlySummary summary = new MonthlySummary();
        for (Entry entry : entries) {
            if (!"支出".equals(entry.type)) continue;
            BigDecimal amount = entry.twdAmount();
            if (amount == null) {
                summary.pending++;
                continue;
            }
            summary.converted |= !Currencies.TWD.equals(entry.currency);
            summary.expense = summary.expense.add(amount);
            summary.categories.merge(entry.category.trim(), amount, BigDecimal::add);
            summary.months.merge(YearMonth.from(entry.date), amount, BigDecimal::add);
            summary.days.merge(entry.date, amount, BigDecimal::add);
        }
        return summary;
    }
}
