package com.eliot.accountbook;

final class Category {
    static final int[] ICONS = {R.drawable.cat_eat, R.drawable.cat_dance, R.drawable.cat_body,
            R.drawable.cat_home_goods, R.drawable.cat_fun, R.drawable.cat_other,
            R.drawable.cat_medical, R.drawable.cat_learning, R.drawable.cat_home,
            R.drawable.cat_transport, R.drawable.cat_clothes, R.drawable.cat_subscribe,
            R.drawable.cat_coffee, R.drawable.cat_flight, R.drawable.cat_pets,
            R.drawable.cat_gift, R.drawable.cat_fuel, R.drawable.cat_parking};
    static final String[] ICON_LABELS = {"餐飲", "音樂／舞蹈", "運動", "生活用品", "娛樂", "標籤",
            "醫療", "學習", "住家", "交通", "服飾", "訂閱", "咖啡",
            "旅行", "寵物", "禮物", "加油", "停車"};
    static final Category[] DEFAULTS = {
            new Category("Eat", 0), new Category("Dance", 1), new Category("Body", 2),
            new Category("生活用品", 3), new Category("娛樂", 4),
            new Category("其他", 5), new Category("Medical", 6),
            new Category("進修", 7), new Category("房租", 8),
            new Category("交通", 9), new Category("服飾", 10),
            new Category("服務訂閱", 11)
    };

    final String name;
    final int icon;

    Category(String name, int icon) {
        this.name = name;
        this.icon = icon >= 0 && icon < ICON_LABELS.length ? icon : 5;
    }
}
