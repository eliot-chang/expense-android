package com.eliot.accountbook;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

final class Ledger extends SQLiteOpenHelper {
    private static final String[] FIELDS =
            {"_id", "date", "type", "account", "category", "amount", "fee", "note",
                    "currency", "fx_rate", "fx_date"};

    Ledger(Context context) {
        super(context, "ledger.db", null, 2);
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
    }

    @Override
    public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        if (oldVersion != 1 || newVersion != 2) {
            throw new IllegalStateException("Unsupported schema version: " + newVersion);
        }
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

    List<Entry> all() {
        return entries(null, null);
    }

    List<Entry> inMonth(YearMonth month) {
        return entries("date >= ? AND date < ?", new String[]{
                month.atDay(1).toString(), month.plusMonths(1).atDay(1).toString()});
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

    void saveQuote(String currency, LocalDate transactionDate, FxQuote quote) {
        SQLiteDatabase database = getWritableDatabase();
        database.beginTransaction();
        try {
            ContentValues cache = quoteValues(quote);
            cache.put("currency", currency);
            cache.put("transaction_date", transactionDate.toString());
            database.insertWithOnConflict("rates", null, cache, SQLiteDatabase.CONFLICT_IGNORE);
            database.update("entries", quoteValues(quote), "currency = ? AND date = ? AND fx_rate IS NULL",
                    new String[]{currency, transactionDate.toString()});
            database.setTransactionSuccessful();
        } finally {
            database.endTransaction();
        }
    }

    List<String> choices(String column) {
        List<String> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query(true, "entries",
                new String[]{column}, column + " != ''", null, null, null, column, null)) {
            while (cursor.moveToNext()) result.add(cursor.getString(0));
        }
        return result;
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
                database.insertOrThrow("entries", null, values(entry, cachedOrSavedQuote(entry)));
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
