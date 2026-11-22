package com.eliot.accountbook;

final class Category {
    private static final String[] LEGACY_SYMBOLS = {
            "restaurant", "music_note", "fitness_center", "shopping_bag", "confirmation_number",
            "label", "medical_services", "school", "home", "directions_bus", "checkroom", "autorenew",
            "coffee", "flight", "pets", "redeem", "local_gas_station", "local_parking"
    };
    static final String DEFAULT_ICON = legacyIcon(5);

    static final Category[] DEFAULTS = {
            new Category("Eat", 0), new Category("Dance", 1), new Category("Body", 2),
            new Category("生活用品", 3), new Category("娛樂", 4),
            new Category("其他", 5), new Category("Medical", 6), new Category("進修", 7),
            new Category("房租", 8), new Category("交通", 9), new Category("服飾", 10),
            new Category("服務訂閱", 11)
    };

    final String name;
    final String iconKey;

    Category(String name, int legacyIndex) {
        this(name, legacyIcon(legacyIndex));
    }

    Category(String name, String iconKey) {
        this.name = name;
        this.iconKey = iconKey;
    }

    static String[] commonSymbols() {
        return LEGACY_SYMBOLS.clone();
    }

    static String legacyIcon(int index) {
        return "symbols_outlined:" + LEGACY_SYMBOLS[index >= 0 && index < LEGACY_SYMBOLS.length ? index : 5];
    }

    static int legacyIndex(String iconKey) {
        for (int index = 0; index < LEGACY_SYMBOLS.length; index++) {
            if (legacyIcon(index).equals(iconKey)) return index;
        }
        return 5;
    }
}
