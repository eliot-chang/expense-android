package com.eliot.accountbook;

import java.math.BigDecimal;
import java.time.LocalDate;

final class Entry {
    final long id;
    final LocalDate date;
    final String type;
    final String account;
    final String category;
    final long amount;
    final long fee;
    final String note;
    final String currency;
    final FxQuote quote;

    Entry(long id, LocalDate date, String type, String account, String category,
          long amount, long fee, String note) {
        this(id, date, type, account, category, amount, fee, note, Currencies.fromAccount(account), null);
    }

    Entry(long id, LocalDate date, String type, String account, String category,
          long amount, long fee, String note, String currency, FxQuote quote) {
        this.id = id;
        this.date = date;
        this.type = type;
        this.account = account;
        this.category = category;
        this.amount = amount;
        this.fee = fee;
        this.note = note;
        this.currency = Currencies.code(currency);
        this.quote = quote;
    }

    BigDecimal twdAmount() {
        BigDecimal original = BigDecimal.valueOf(amount, 2);
        if (Currencies.TWD.equals(currency)) return original;
        return quote == null ? null : original.multiply(quote.rate).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    static long cents(String value) {
        if (!value.matches("[+-]?[0-9]{1,14}(?:\\.[0-9]{1,2})?")) {
            throw new NumberFormatException("金額格式錯誤");
        }
        return new BigDecimal(value).movePointRight(2).longValueExact();
    }

    static String decimal(long cents) {
        return BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString();
    }
}
