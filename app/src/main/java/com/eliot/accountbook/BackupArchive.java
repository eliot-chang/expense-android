package com.eliot.accountbook;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class BackupArchive {
    static final long MAX_ARCHIVE_BYTES = 15L * 1024 * 1024;
    static final int MAX_ENTRY_BYTES = 10 * 1024 * 1024;
    static final int MAX_ZIP_ENTRIES = 16;
    static final int MAX_CATEGORIES = 500;
    private static final int MAX_CATEGORY_NAME_CHARS = 80;

    static final class SavedCategory {
        final String name;
        final int legacyIcon;
        final String iconKey;
        final boolean active;

        SavedCategory(String name, int legacyIcon, String iconKey, boolean active) {
            this.name = name;
            this.legacyIcon = legacyIcon;
            this.iconKey = iconKey;
            this.active = active;
        }
    }

    static final class Snapshot {
        final boolean fromZip;
        final PiggyCsv.Batch ledger;
        final List<SavedCategory> categories;

        Snapshot(PiggyCsv.Batch ledger, List<SavedCategory> categories) {
            this(true, ledger, categories);
        }

        Snapshot(boolean fromZip, PiggyCsv.Batch ledger, List<SavedCategory> categories) {
            this.fromZip = fromZip;
            this.ledger = ledger;
            this.categories = categories;
        }

        int activeCategoryCount() {
            int count = 0;
            for (SavedCategory category : categories) {
                if (category.active) count++;
            }
            return count;
        }
    }

    static Snapshot readAny(InputStream input) throws IOException {
        BufferedInputStream buffered = new BufferedInputStream(input, 8192);
        buffered.mark(8);
        byte[] header = new byte[4];
        int read = buffered.read(header);
        buffered.reset();
        boolean isZip = read >= 4 && header[0] == 'P' && header[1] == 'K'
                && ((header[2] == 3 && header[3] == 4) || (header[2] == 5 && header[3] == 6));
        if (isZip) {
            return read(buffered);
        }
        return new Snapshot(false, PiggyCsv.read(buffered), new ArrayList<>());
    }

    static void write(OutputStream destination, List<Entry> entries, List<SavedCategory> categories)
            throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(destination)) {
            zip.putNextEntry(new ZipEntry("ledger.csv"));
            PiggyCsv.write(zip, entries, false);
            zip.closeEntry();

            JSONArray array = new JSONArray();
            for (SavedCategory category : categories) {
                array.put(new JSONObject()
                        .put("name", category.name)
                        .put("icon", category.legacyIcon)
                        .put("iconKey", category.iconKey)
                        .put("active", category.active));
            }
            zip.putNextEntry(new ZipEntry("categories.json"));
            zip.write(array.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.finish();
        } catch (JSONException invalid) {
            throw new IOException("無法建立類別備份。", invalid);
        }
    }

    static Snapshot read(InputStream input) throws IOException {
        return read(input, MAX_ARCHIVE_BYTES, MAX_ENTRY_BYTES);
    }

    static Snapshot read(InputStream input, long maxArchiveBytes, int maxEntryBytes) throws IOException {
        byte[] ledgerBytes = null;
        byte[] categoriesBytes = null;
        long totalRead = 0;
        int entryCount = 0;

        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw new IOException("備份檔內容過多，無法識別為 AccountBook 備份。");
                }
                String name = entry.getName();
                if (name == null || name.contains("..") || name.startsWith("/") || name.contains("\\")) {
                    throw new IOException("備份檔包含不安全的檔案路徑。");
                }
                if (entry.isDirectory()) {
                    zip.closeEntry();
                    continue;
                }
                if ("ledger.csv".equals(name)) {
                    if (ledgerBytes != null) throw new IOException("備份檔包含重複的帳本檔案。");
                    ledgerBytes = readBounded(zip, maxEntryBytes, maxArchiveBytes - totalRead);
                    totalRead += ledgerBytes.length;
                } else if ("categories.json".equals(name)) {
                    if (categoriesBytes != null) throw new IOException("備份檔包含重複的類別檔案。");
                    categoriesBytes = readBounded(zip, Math.min(maxEntryBytes, 1024 * 1024), maxArchiveBytes - totalRead);
                    totalRead += categoriesBytes.length;
                } else {
                    totalRead += skipBounded(zip, maxArchiveBytes - totalRead);
                }
                zip.closeEntry();
            }
        }

        if (ledgerBytes == null) {
            throw new IOException("這不是有效的 AccountBook 備份檔（缺少 ledger.csv）。");
        }
        PiggyCsv.Batch batch = PiggyCsv.read(new ByteArrayInputStream(ledgerBytes), false,
                maxEntryBytes, PiggyCsv.MAX_ROWS);
        List<SavedCategory> categories = categoriesBytes == null
                ? new ArrayList<>()
                : parseCategories(new String(categoriesBytes, StandardCharsets.UTF_8));
        return new Snapshot(batch, categories);
    }

    private static List<SavedCategory> parseCategories(String payload) throws IOException {
        try {
            JSONArray array = new JSONArray(payload);
            if (array.length() > MAX_CATEGORIES) {
                throw new IOException("備份檔中的類別數量超過上限（最多 " + MAX_CATEGORIES + " 個）。");
            }
            List<SavedCategory> result = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            for (int index = 0; index < array.length(); index++) {
                JSONObject item = array.getJSONObject(index);
                String name = item.optString("name", "").trim();
                if (name.isEmpty() || name.length() > MAX_CATEGORY_NAME_CHARS) {
                    throw new IOException("備份檔中的類別名稱格式有誤。");
                }
                String normalized = name.toLowerCase(Locale.ROOT);
                if (!seen.add(normalized)) continue;
                int legacyIcon = item.optInt("icon", 5);
                String iconKey = item.optString("iconKey", "").trim();
                if (iconKey.isEmpty() || iconKey.length() > 120) {
                    iconKey = Category.legacyIcon(legacyIcon);
                }
                boolean active = item.optBoolean("active", true);
                result.add(new SavedCategory(name, Category.legacyIndex(iconKey), iconKey, active));
            }
            return result;
        } catch (JSONException malformed) {
            throw new IOException("備份檔中的類別資料格式有誤。", malformed);
        }
    }

    private static byte[] readBounded(InputStream input, int maxEntryBytes, long remainingArchiveBytes)
            throws IOException {
        long cap = Math.min(maxEntryBytes, remainingArchiveBytes);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        long total = 0;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > cap) {
                throw new IOException("備份檔解壓後體積超過上限。");
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static long skipBounded(InputStream input, long remainingArchiveBytes) throws IOException {
        byte[] buffer = new byte[4096];
        int read;
        long total = 0;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > remainingArchiveBytes) {
                throw new IOException("備份檔解壓後體積超過上限。");
            }
        }
        return total;
    }
}
