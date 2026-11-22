package com.eliot.accountbook;

import java.util.Currency;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class Currencies {
    static final String TWD = "TWD";
    static List<String> otherCodes() {
        List<String> codes = new ArrayList<>();
        for (Currency currency : Currency.getAvailableCurrencies()) {
            String code = currency.getCurrencyCode();
            if (currency.getDefaultFractionDigits() >= 0 && !code.equals(TWD)
                    && !code.equals("USD") && !code.equals("EUR")) codes.add(code);
        }
        codes.sort(Comparator.comparing(Currencies::label, java.text.Collator.getInstance(Locale.ENGLISH)));
        return codes;
    }

    private static final Map<String, String> LEGACY = new LinkedHashMap<>();

    static {
        LEGACY.put("台幣", TWD);
        LEGACY.put("新台幣", TWD);
        LEGACY.put("臺幣", TWD);
        LEGACY.put("歐元", "EUR");
        LEGACY.put("日幣", "JPY");
        LEGACY.put("日圓", "JPY");
        LEGACY.put("美金", "USD");
        LEGACY.put("美元", "USD");
        LEGACY.put("韓元", "KRW");
        LEGACY.put("港幣", "HKD");
        LEGACY.put("人民幣", "CNY");
        LEGACY.put("泰銖", "THB");
        LEGACY.put("新加坡幣", "SGD");
        LEGACY.put("澳幣", "AUD");
        LEGACY.put("英鎊", "GBP");
        LEGACY.put("越南盾", "VND");
    }

    static String fromAccount(String name) {
        String value = name.trim();
        String mapped = LEGACY.get(value);
        if (mapped != null) return mapped;
        try {
            return code(value);
        } catch (IllegalArgumentException unknown) {
            return TWD;
        }
    }

    static String code(String value) {
        String iso = value.trim().toUpperCase(Locale.ROOT);
        Currency currency = Currency.getInstance(iso);
        if (currency.getDefaultFractionDigits() < 0) throw new IllegalArgumentException("Unsupported currency");
        return iso;
    }

    static String label(String code) {
        if (TWD.equals(code)) return "新台幣 TWD";
        if ("USD".equals(code)) return "美元 USD";
        if ("EUR".equals(code)) return "歐元 EUR";
        return Currency.getInstance(code).getDisplayName(Locale.ENGLISH) + " · " + code;
    }
}
