package com.eliot.accountbook;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

final class Frankfurter {
    static FxQuote historical(String currency, LocalDate day) throws IOException {
        String code = Currencies.code(currency);
        URL endpoint = new URL("https://api.frankfurter.dev/v2/rate/" + code + "/TWD?date=" + day);
        HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("無法取得匯率");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    connection.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder payload = new StringBuilder();
                char[] chunk = new char[1024];
                int read;
                while ((read = reader.read(chunk)) != -1) {
                    payload.append(chunk, 0, read);
                    if (payload.length() > 65536) throw new IOException("匯率資料過長");
                }
                return parse(payload.toString(), code, day);
            }
        } finally {
            connection.disconnect();
        }
    }

    static FxQuote parse(String payload, String code, LocalDate day) throws IOException {
        try {
            JSONObject response = new JSONObject(payload);
            LocalDate quotedOn = LocalDate.parse(response.getString("date"));
            if (!code.equals(response.getString("base")) || !"TWD".equals(response.getString("quote"))
                    || quotedOn.isAfter(day) || quotedOn.isBefore(day.minusDays(14))) {
                throw new IOException("匯率日期或幣別不符");
            }
            return new FxQuote(new BigDecimal(response.getString("rate")), quotedOn);
        } catch (JSONException | RuntimeException malformed) {
            throw new IOException("匯率資料格式有誤", malformed);
        }
    }
}
