package com.eliot.accountbook;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class Ledger extends SQLiteOpenHelper {
    private static final String[] FIELDS =
            {"_id", "date", "type", "account", "category", "amount", "fee", "note",
                    "currency", "fx_rate", "fx_date"};

    Ledger(Context context) {
        super(context, "ledger.db", null, 4);
    }

    @Override
    public void onCreate(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE entries (_id INTEGER PRIMARY KEY, date TEXT NOT NULL, "
                + "type TEXT NOT NULL, account TEXT NOT NULL, category TEXT NOT NULL, "
                + "amount INTEGER NOT NULL, fee INTEGER NOT NULL, note TEXT NOT NULL, "
                + "currency TEXT NOT NULL DEFAULT 'TWD', fx_rate TEXT, fx_date TEXT)");
        database.execSQL("CREATE INDEX entries_date ON entries(date DESC, _id DESC)");
        database.execSQL("CREATE TABLE imports (fingerprint TEXT PRIMARY KEY)");
        createRates(database);
        createCategories(database);
    }

    @Override
    public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        if (newVersion != 4 || oldVersion < 1 || oldVersion > 3) {
            throw new IllegalStateException("Unsupported schema version: " + newVersion);
        }
        if (oldVersion == 1) upgradeCurrencies(database);
        if (oldVersion < 3) {
            createCategories(database);
        } else {
            database.execSQL("ALTER TABLE categories ADD COLUMN icon_key TEXT");
            database.execSQL("ALTER TABLE categories ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0");
            database.execSQL("UPDATE categories SET sort_order = rowid");
        }
    }

    private void upgradeCurrencies(SQLiteDatabase database) {
        database.execSQL("ALTER TABLE entries ADD COLUMN currency TEXT NOT NULL DEFAULT 'TWD'");
        database.execSQL("ALTER TABLE entries ADD COLUMN fx_rate TEXT");
        database.execSQL("ALTER TABLE entries ADD COLUMN fx_date TEXT");
        createRates(database);
        List<String> accounts = new ArrayList<>();
        try (Cursor cursor = database.rawQuery("SELECT DISTINCT account FROM entries", null)) {
            while (cursor.moveToNext()) accounts.add(cursor.getString(0));
        }
        for (String account : accounts) {
            String currency = Currencies.fromAccount(account);
            if (!Currencies.TWD.equals(currency)) {
                database.execSQL("UPDATE entries SET currency = ? WHERE account = ?",
                        new Object[]{currency, account});
            }
        }
    }

    private void createRates(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE rates (currency TEXT NOT NULL, transaction_date TEXT NOT NULL, "
                + "fx_rate TEXT NOT NULL, fx_date TEXT NOT NULL, PRIMARY KEY(currency, transaction_date))");
        database.execSQL("CREATE INDEX entries_pending_rate ON entries(currency, date) WHERE fx_rate IS NULL");
    }

    private void createCategories(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE categories (name TEXT NOT NULL COLLATE NOCASE PRIMARY KEY, "
                + "icon INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1, "
                + "icon_key TEXT, sort_order INTEGER NOT NULL)");
        for (Category category : Category.DEFAULTS) {
            insertCategory(database, category.name, Category.legacyIndex(category.iconKey));
        }
        try (Cursor cursor = database.rawQuery("SELECT DISTINCT trim(category) FROM entries "
                + "WHERE trim(category) != ''", null)) {
            while (cursor.moveToNext()) insertCategory(database, cursor.getString(0), 5);
        }
    }

    private static void insertCategory(SQLiteDatabase database, String name, int icon) {
        if (name.trim().isEmpty()) return;
        database.execSQL("INSERT OR IGNORE INTO categories (name, icon, sort_order) "
                        + "VALUES (?, ?, (SELECT COALESCE(MAX(sort_order), 0) + 1 FROM categories))",
                new Object[]{name.trim(), icon});
    }

    private static void ensureActiveCategory(SQLiteDatabase database, String name, int icon) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) return;
        try (Cursor exists = database.query("categories", new String[]{"active"}, "name = ?",
                new String[]{trimmed}, null, null, null)) {
            if (exists.moveToFirst()) {
                if (exists.getInt(0) == 0) {
                    database.execSQL("UPDATE categories SET active = 1, "
                                    + "sort_order = (SELECT COALESCE(MAX(sort_order), 0) + 1 FROM categories) "
                                    + "WHERE name = ?",
                            new Object[]{trimmed});
                }
                return;
            }
        }
        insertCategory(database, trimmed, icon);
    }

    List<Category> categories() {
        List<Category> categories = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT name, icon, icon_key FROM categories WHERE active = 1 ORDER BY sort_order, rowid", null)) {
            while (cursor.moveToNext()) {
                categories.add(new Category(cursor.getString(0), categoryIconKey(cursor)));
            }
        }
        return categories;
    }

    Map<String, String> categoryIconMap() {
        Map<String, String> icons = new LinkedHashMap<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT name, icon, icon_key FROM categories ORDER BY active DESC, sort_order, rowid", null)) {
            while (cursor.moveToNext()) {
                String normalized = cursor.getString(0).trim().toLowerCase(Locale.ROOT);
                if (!icons.containsKey(normalized)) {
                    icons.put(normalized, categoryIconKey(cursor));
                }
            }
        }
        return icons;
    }

    private static String categoryIconKey(Cursor cursor) {
        return cursor.isNull(2) ? Category.legacyIcon(cursor.getInt(1)) : cursor.getString(2);
    }

    void changeCategory(String oldName, String name, String iconKey) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            boolean renamed = oldName != null && !oldName.equalsIgnoreCase(name);
            boolean reactivatedNew = false;
            if (oldName == null || renamed) {
                try (Cursor exists = database.query("categories", new String[]{"active"}, "name = ?",
                        new String[]{name}, null, null, null)) {
                    if (exists.moveToFirst()) {
                        if (exists.getInt(0) == 1) {
                            throw new IllegalArgumentException("類別名稱已存在。");
                        }
                        if (renamed) {
                            // Remove previously soft-deleted ghost row so rename can claim the name cleanly.
                            database.delete("categories", "name = ?", new String[]{name});
                            insertCategory(database, name, Category.legacyIndex(iconKey));
                        } else {
                            reactivatedNew = true;
                        }
                    } else {
                        insertCategory(database, name, Category.legacyIndex(iconKey));
                    }
                }
            }
            ContentValues values = new ContentValues();
            values.put("name", name);
            values.put("icon", Category.legacyIndex(iconKey));
            values.put("icon_key", iconKey);
            values.put("active", 1);
            if (renamed) {
                try (Cursor original = database.query("categories", new String[]{"sort_order"}, "name = ?",
                        new String[]{oldName}, null, null, null)) {
                    if (original.moveToFirst()) values.put("sort_order", original.getLong(0));
                }
            } else if (reactivatedNew) {
                values.put("sort_order", nextSortOrder(database));
            }
            String match = renamed || oldName == null ? name : oldName;
            database.update("categories", values, "name = ?", new String[]{match});
            if (oldName != null) {
                ContentValues entry = new ContentValues();
                entry.put("category", name);
                database.update("entries", entry, "trim(category) = ? COLLATE NOCASE", new String[]{oldName});
                if (renamed) database.delete("categories", "name = ?", new String[]{oldName});
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    private static long nextSortOrder(SQLiteDatabase database) {
        try (Cursor cursor = database.rawQuery("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM categories", null)) {
            return cursor.moveToFirst() ? cursor.getLong(0) : 1;
        }
    }

    boolean moveCategory(String source, String destination) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            List<String> names = new ArrayList<>();
            List<Long> slots = new ArrayList<>();
            try (Cursor cursor = database.rawQuery(
                    "SELECT name, sort_order FROM categories WHERE active = 1 ORDER BY sort_order, rowid", null)) {
                while (cursor.moveToNext()) {
                    names.add(cursor.getString(0));
                    slots.add(cursor.getLong(1));
                }
            }
            int from = names.indexOf(source);
            int to = names.indexOf(destination);
            if (from < 0 || to < 0 || from == to) return false;
            names.add(to, names.remove(from));
            for (int position = Math.min(from, to); position <= Math.max(from, to); position++) {
                database.execSQL("UPDATE categories SET sort_order = ? WHERE name = ?",
                        new Object[]{slots.get(position), names.get(position)});
            }
            database.setTransactionSuccessful();
            return true;
        } finally {
            database.endTransaction();
        }
    }

    void removeCategory(String name) {
        ContentValues values = new ContentValues();
        values.put("active", 0);
        getWritableDatabase().update("categories", values, "name = ?", new String[]{name});
    }

    void writeBackup(OutputStream destination) throws IOException {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransactionNonExclusive();
        try {
            List<Entry> entries = all();
            List<BackupArchive.SavedCategory> saved = new ArrayList<>();
            try (Cursor cursor = database.rawQuery(
                    "SELECT name, icon, icon_key, active FROM categories ORDER BY sort_order, rowid", null)) {
                while (cursor.moveToNext()) {
                    saved.add(new BackupArchive.SavedCategory(
                            cursor.getString(0), cursor.getInt(1), categoryIconKey(cursor), cursor.getInt(3) != 0));
                }
            }
            BackupArchive.write(destination, entries, saved);
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    int restoreBackup(BackupArchive.Snapshot snapshot, boolean replaceExisting) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            if (replaceExisting) {
                database.delete("entries", null, null);
                database.delete("imports", null, null);
                database.delete("categories", null, null);
                if (snapshot.categories.isEmpty()) {
                    for (Category category : Category.DEFAULTS) {
                        insertCategory(database, category.name, Category.legacyIndex(category.iconKey));
                    }
                } else {
                    long order = 1;
                    for (BackupArchive.SavedCategory category : snapshot.categories) {
                        ContentValues values = new ContentValues();
                        values.put("name", category.name);
                        values.put("icon", category.legacyIcon);
                        values.put("icon_key", category.iconKey);
                        values.put("active", category.active ? 1 : 0);
                        values.put("sort_order", order++);
                        database.insertWithOnConflict("categories", null, values, SQLiteDatabase.CONFLICT_REPLACE);
                    }
                }
                if (!snapshot.ledger.entries.isEmpty()) {
                    ContentValues source = new ContentValues();
                    source.put("fingerprint", snapshot.ledger.fingerprint);
                    database.insertWithOnConflict("imports", null, source, SQLiteDatabase.CONFLICT_IGNORE);
                }
                for (Entry entry : snapshot.ledger.entries) {
                    cacheEntryQuote(database, entry);
                    database.insertOrThrow("entries", null, values(entry, cachedOrSavedQuote(entry)));
                    if (snapshot.categories.isEmpty()) {
                        ensureActiveCategory(database, entry.category, 5);
                    }
                }
                database.setTransactionSuccessful();
                return snapshot.ledger.entries.size();
            }

            // Merge mode: update/insert categories from backup and import unseen entries batch.
            for (BackupArchive.SavedCategory category : snapshot.categories) {
                try (Cursor exists = database.query("categories", new String[]{"active"}, "name = ?",
                        new String[]{category.name}, null, null, null)) {
                    if (exists.moveToFirst()) {
                        ContentValues values = new ContentValues();
                        values.put("icon", category.legacyIcon);
                        values.put("icon_key", category.iconKey);
                        if (category.active) values.put("active", 1);
                        database.update("categories", values, "name = ?", new String[]{category.name});
                    } else {
                        ContentValues values = new ContentValues();
                        values.put("name", category.name);
                        values.put("icon", category.legacyIcon);
                        values.put("icon_key", category.iconKey);
                        values.put("active", category.active ? 1 : 0);
                        values.put("sort_order", nextSortOrder(database));
                        database.insertOrThrow("categories", null, values);
                    }
                }
            }
            if (snapshot.ledger.entries.isEmpty()) {
                database.setTransactionSuccessful();
                return 0;
            }
            ContentValues source = new ContentValues();
            source.put("fingerprint", snapshot.ledger.fingerprint);
            long id = database.insertWithOnConflict("imports", null, source, SQLiteDatabase.CONFLICT_IGNORE);
            if (id == -1) {
                database.setTransactionSuccessful();
                return 0;
            }
            for (Entry entry : snapshot.ledger.entries) {
                cacheEntryQuote(database, entry);
                database.insertOrThrow("entries", null, values(entry, cachedOrSavedQuote(entry)));
                ensureActiveCategory(database, entry.category, 5);
            }
            database.setTransactionSuccessful();
            return snapshot.ledger.entries.size();
        } finally {
            database.endTransaction();
        }
    }

    private static void cacheEntryQuote(SQLiteDatabase database, Entry entry) {
        if (entry.quote == null || Currencies.TWD.equals(entry.currency)) return;
        ContentValues cache = quoteValues(entry.quote);
        cache.put("currency", entry.currency);
        cache.put("transaction_date", entry.date.toString());
        database.insertWithOnConflict("rates", null, cache, SQLiteDatabase.CONFLICT_IGNORE);
    }

    List<Entry> all() {
        return entries(null, null);
    }

    List<Entry> inMonth(YearMonth month) {
        return inMonths(month, month);
    }

    List<Entry> inMonths(YearMonth first, YearMonth last) {
        return entries("date >= ? AND date < ?", new String[]{
                first.atDay(1).toString(), last.plusMonths(1).atDay(1).toString()});
    }

    private List<Entry> entries(String selection, String[] arguments) {
        List<Entry> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("entries", FIELDS, selection, arguments,
                null, null, "date DESC, _id DESC")) {
            while (cursor.moveToNext()) {
                FxQuote quote = cursor.isNull(9) ? null
                        : new FxQuote(new BigDecimal(cursor.getString(9)), LocalDate.parse(cursor.getString(10)));
                result.add(new Entry(cursor.getLong(0), LocalDate.parse(cursor.getString(1)),
                        cursor.getString(2), cursor.getString(3), cursor.getString(4),
                        cursor.getLong(5), cursor.getLong(6), cursor.getString(7), cursor.getString(8), quote));
            }
        }
        return result;
    }

    FxQuote cachedQuote(String currency, LocalDate date) {
        try (Cursor cursor = getReadableDatabase().query("rates", new String[]{"fx_rate", "fx_date"},
                "currency = ? AND transaction_date = ?", new String[]{currency, date.toString()},
                null, null, null)) {
            if (!cursor.moveToFirst()) return null;
            return new FxQuote(new BigDecimal(cursor.getString(0)), LocalDate.parse(cursor.getString(1)));
        }
    }

    int saveQuote(String currency, LocalDate transactionDate, FxQuote quote) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            ContentValues cache = quoteValues(quote);
            cache.put("currency", currency);
            cache.put("transaction_date", transactionDate.toString());
            database.insertWithOnConflict("rates", null, cache, SQLiteDatabase.CONFLICT_IGNORE);
            int updated = database.update("entries", quoteValues(quote), "currency = ? AND date = ? AND fx_rate IS NULL",
                    new String[]{currency, transactionDate.toString()});
            database.setTransactionSuccessful();
            return updated;
        } finally {
            database.endTransaction();
        }
    }

    void save(Entry entry) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            ContentValues values = values(entry, cachedOrSavedQuote(entry));
            if (entry.id == 0) {
                database.insertOrThrow("entries", null, values);
            } else if (database.update("entries", values, "_id = ?",
                    new String[]{Long.toString(entry.id)}) != 1) {
                throw new IllegalStateException("找不到要修改的紀錄。");
            }
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    boolean deleteEntry(long id) {
        if (id <= 0) return false;
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            int removed = database.delete("entries", "_id = ?", new String[]{Long.toString(id)});
            database.setTransactionSuccessful();
            return removed == 1;
        } finally {
            database.endTransaction();
        }
    }

    int addImport(PiggyCsv.Batch batch) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            ContentValues source = new ContentValues();
            source.put("fingerprint", batch.fingerprint);
            long id = database.insertWithOnConflict("imports", null, source, SQLiteDatabase.CONFLICT_IGNORE);
            if (id == -1) {
                database.setTransactionSuccessful();
                return 0;
            }
            for (Entry entry : batch.entries) {
                cacheEntryQuote(database, entry);
                database.insertOrThrow("entries", null, values(entry, cachedOrSavedQuote(entry)));
                ensureActiveCategory(database, entry.category, 5);
            }
            database.setTransactionSuccessful();
            return batch.entries.size();
        } finally {
            database.endTransaction();
        }
    }

    private FxQuote cachedOrSavedQuote(Entry entry) {
        return entry.quote != null || Currencies.TWD.equals(entry.currency)
                ? entry.quote : cachedQuote(entry.currency, entry.date);
    }

    private static ContentValues quoteValues(FxQuote quote) {
        ContentValues values = new ContentValues();
        values.put("fx_rate", quote.rate.toPlainString());
        values.put("fx_date", quote.quotedOn.toString());
        return values;
    }

    private static ContentValues values(Entry entry, FxQuote quote) {
        ContentValues values = new ContentValues();
        values.put("date", entry.date.toString());
        values.put("type", entry.type);
        values.put("account", entry.account);
        values.put("category", entry.category);
        values.put("amount", entry.amount);
        values.put("fee", entry.fee);
        values.put("note", entry.note);
        values.put("currency", entry.currency);
        if (quote == null) {
            values.putNull("fx_rate");
            values.putNull("fx_date");
        } else {
            values.putAll(quoteValues(quote));
        }
        return values;
    }
}
