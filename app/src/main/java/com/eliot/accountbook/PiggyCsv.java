package com.eliot.accountbook;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PushbackReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class PiggyCsv {
    private static final List<String> HEADER =
            Arrays.asList("日期", "類型", "帳號", "類別", "金額", "手續費", "備註");
    private static final List<String> FX_HEADER = Arrays.asList(
            "日期", "類型", "帳號", "類別", "金額", "手續費", "備註", "幣別", "約當台幣匯率", "匯率日期");
    private static final DateTimeFormatter EXPORT_DATE =
            DateTimeFormatter.ofPattern("uuuu/M/d", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DISPLAY_DATE =
            DateTimeFormatter.ofPattern("uuuu/M/d (E)", Locale.TAIWAN);

    static final class Batch {
        final String fingerprint;
        final List<Entry> entries;

        Batch(String fingerprint, List<Entry> entries) {
            this.fingerprint = fingerprint;
            this.entries = entries;
        }
    }

    static Batch read(InputStream input) throws IOException {
        MessageDigest hasher = sha256();
        List<Entry> entries = new ArrayList<>();
        try (DigestInputStream bytes = new DigestInputStream(input, hasher);
             PushbackReader reader = new PushbackReader(new BufferedReader(new InputStreamReader(
                     bytes, StandardCharsets.UTF_8.newDecoder()
                     .onMalformedInput(CodingErrorAction.REPORT)
                     .onUnmappableCharacter(CodingErrorAction.REPORT))), 1)) {
            int first = reader.read();
            if (first != -1 && first != '\uFEFF') reader.unread(first);
            List<String> header = row(reader);
            boolean hasCurrency = FX_HEADER.equals(header);
            if (!hasCurrency && !HEADER.equals(header)) {
                throw new IOException("CSV 欄位與 Piggy Accounting 的匯出格式不同。");
            }
            List<String> values;
            int rowNumber = 1;
            while ((values = row(reader)) != null) {
                rowNumber++;
                if (values.size() == 1 && values.get(0).trim().isEmpty()) continue;
                try {
                    entries.add(parse(values, hasCurrency));
                } catch (RuntimeException invalid) {
                    throw new IOException("CSV 第 " + rowNumber + " 筆資料列的日期或欄位格式有誤。", invalid);
                }
            }
        }
        if (entries.isEmpty()) throw new IOException("CSV 裡沒有可以匯入的紀錄。");
        StringBuilder fingerprint = new StringBuilder(64);
        for (byte part : hasher.digest()) {
            fingerprint.append(Character.forDigit((part & 0xf0) >> 4, 16));
            fingerprint.append(Character.forDigit(part & 0x0f, 16));
        }
        return new Batch(fingerprint.toString(), entries);
    }

    static void write(OutputStream output, List<Entry> entries) throws IOException {
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        boolean hasCurrency = false;
        for (Entry entry : entries) {
            if (!Currencies.TWD.equals(entry.currency) || !entry.currency.equals(Currencies.fromAccount(entry.account))) {
                hasCurrency = true;
                break;
            }
        }
        writeRow(writer, hasCurrency ? FX_HEADER : HEADER);
        for (Entry entry : entries) {
            List<String> fields = new ArrayList<>(Arrays.asList(DISPLAY_DATE.format(entry.date),
                    entry.type, entry.account, entry.category,
                    Entry.decimal(entry.amount), Entry.decimal(entry.fee), entry.note));
            if (hasCurrency) {
                fields.add(entry.currency);
                fields.add(entry.quote == null ? "" : entry.quote.rate.toPlainString());
                fields.add(entry.quote == null ? "" : entry.quote.quotedOn.toString());
            }
            writeRow(writer, fields);
        }
        writer.flush();
    }

    private static void writeRow(BufferedWriter writer, List<String> fields) throws IOException {
        for (int i = 0; i < fields.size(); i++) {
            if (i != 0) writer.write(',');
            String field = fields.get(i);
            boolean quote = field.indexOf(',') >= 0 || field.indexOf('"') >= 0
                    || field.indexOf('\r') >= 0 || field.indexOf('\n') >= 0;
            if (quote) {
                writer.write('"');
                writer.write(field.replace("\"", "\"\""));
                writer.write('"');
            } else {
                writer.write(field);
            }
        }
        writer.write("\r\n");
    }

    private static Entry parse(List<String> values, boolean hasCurrency) {
        if (values.size() < HEADER.size() || (hasCurrency && values.size() != FX_HEADER.size())) {
            throw new IllegalArgumentException("Invalid columns");
        }
        String day = values.get(0).trim().replaceFirst("\\s*\\(週.\\)$", "");
        LocalDate date = LocalDate.parse(day, EXPORT_DATE);
        String type = values.get(1).trim();
        if (type.isEmpty()) throw new IllegalArgumentException("Missing type");
        long amount = Entry.cents(values.get(4).trim());
        String feeText = values.get(5).trim();
        long fee = feeText.isEmpty() ? 0 : Entry.cents(feeText);
        String account = values.get(2);
        String currency = hasCurrency ? Currencies.code(values.get(7)) : Currencies.fromAccount(account);
        FxQuote quote = null;
        if (hasCurrency && (!values.get(8).isEmpty() || !values.get(9).isEmpty())) {
            LocalDate quotedOn = LocalDate.parse(values.get(9));
            if (Currencies.TWD.equals(currency) || quotedOn.isAfter(date)) {
                throw new IllegalArgumentException("Invalid quote");
            }
            quote = new FxQuote(new java.math.BigDecimal(values.get(8)), quotedOn);
        }
        // Piggy Accounting can export unquoted commas in the trailing note.
        String note = hasCurrency ? values.get(6) : String.join(",", values.subList(6, values.size()));
        return new Entry(0, date, type, account, values.get(3), amount, fee, note, currency, quote);
    }

    private static List<String> row(PushbackReader reader) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean atFieldStart = true;
        int next;
        while ((next = reader.read()) != -1) {
            char character = (char) next;
            if (quoted && character == '"') {
                int following = reader.read();
                if (following == '"') {
                    field.append('"');
                } else {
                    quoted = false;
                    if (following != -1) reader.unread(following);
                }
            } else if (quoted) {
                field.append(character);
            } else if (atFieldStart && character == '"') {
                quoted = true;
                atFieldStart = false;
            } else if (character == ',') {
                fields.add(field.toString());
                field.setLength(0);
                atFieldStart = true;
            } else if (character == '\n' || character == '\r') {
                if (character == '\r') {
                    int following = reader.read();
                    if (following != '\n' && following != -1) reader.unread(following);
                }
                fields.add(field.toString());
                return fields;
            } else {
                field.append(character);
                atFieldStart = false;
            }
        }
        if (quoted) throw new IOException("CSV 有未結束的引號。");
        if (fields.isEmpty() && atFieldStart) return null;
        fields.add(field.toString());
        return fields;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
