package com.eliot.accountbook;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class DropboxBackup {
    static final String REDIRECT_SCHEME = "com.eliot.accountbook";
    static final String REDIRECT_HOST = "dropbox-auth";
    static final String REDIRECT_URI = REDIRECT_SCHEME + "://" + REDIRECT_HOST;
    private static final long PENDING_TTL_MS = 10L * 60 * 1000;

    private static final String KEY_NAME = "accountbook-dropbox-backup";
    private static final String TOKEN_ENDPOINT = "https://api.dropboxapi.com/oauth2/token";
    private static final String UPLOAD_ENDPOINT = "https://content.dropboxapi.com/2/files/upload";
    private static final String BACKUP_PATH = "/accountbook-backup.zip";
    private static final int URL_FLAGS = Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING;

    static final class Flow {
        final String appKey;
        final String verifier;
        final String redirectUri;
        final String state;
        final Uri authorization;

        Flow(String appKey) throws GeneralSecurityException {
            this(appKey, null);
        }

        Flow(String appKey, String redirectUri) throws GeneralSecurityException {
            if (!isValidAppKey(appKey)) throw new IllegalArgumentException("App Key 格式有誤");
            this.appKey = appKey;
            this.redirectUri = redirectUri;
            SecureRandom rng = new SecureRandom();
            byte[] random = new byte[32];
            rng.nextBytes(random);
            verifier = Base64.encodeToString(random, URL_FLAGS);
            String challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII)), URL_FLAGS);

            Uri.Builder builder = Uri.parse("https://www.dropbox.com/oauth2/authorize").buildUpon()
                    .appendQueryParameter("client_id", appKey)
                    .appendQueryParameter("response_type", "code")
                    .appendQueryParameter("token_access_type", "offline")
                    .appendQueryParameter("scope", "files.content.write")
                    .appendQueryParameter("code_challenge_method", "S256")
                    .appendQueryParameter("code_challenge", challenge);
            if (redirectUri != null && !redirectUri.isEmpty()) {
                byte[] stateBytes = new byte[24];
                rng.nextBytes(stateBytes);
                this.state = Base64.encodeToString(stateBytes, URL_FLAGS);
                builder.appendQueryParameter("redirect_uri", redirectUri)
                        .appendQueryParameter("state", this.state);
            } else {
                this.state = null;
            }
            authorization = builder.build();
        }
    }

    static boolean isValidAppKey(String key) {
        return key != null && key.matches("[A-Za-z0-9_-]{8,80}");
    }

    static String configuredAppKey(Context context) {
        String key = context.getString(R.string.dropbox_app_key).trim();
        return isValidAppKey(key) ? key : "";
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("dropbox-backup", Context.MODE_PRIVATE);
    }

    static boolean connected(Context context) {
        return preferences(context).contains("refresh");
    }

    static boolean isLinking(Context context) {
        return preferences(context).getBoolean("linking", false);
    }

    static boolean takeBackupReturn(Context context) {
        SharedPreferences prefs = preferences(context);
        if (!prefs.getBoolean("returnToBackup", false)) return false;
        prefs.edit().remove("returnToBackup").apply();
        return true;
    }

    static Flow startOneTap(Context context, String appKey) throws GeneralSecurityException {
        Flow flow = new Flow(appKey, REDIRECT_URI);
        preferences(context).edit()
                .putString("pendingAppKey", flow.appKey)
                .putString("pendingVerifier", flow.verifier)
                .putString("pendingState", flow.state)
                .putLong("pendingCreatedAt", System.currentTimeMillis())
                .putBoolean("linking", false)
                .remove("lastError")
                .commit();
        return flow;
    }

    static void handleCallback(Context context, Uri uri) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = preferences(app);
        if (uri == null || !REDIRECT_SCHEME.equals(uri.getScheme()) || !REDIRECT_HOST.equals(uri.getHost())) {
            return;
        }
        String pendingKey = prefs.getString("pendingAppKey", "");
        String pendingVerifier = prefs.getString("pendingVerifier", "");
        String pendingState = prefs.getString("pendingState", "");
        long createdAt = prefs.getLong("pendingCreatedAt", 0L);

        // Immediately consume pending PKCE state so every authorization callback is single-use.
        SharedPreferences.Editor clearPending = prefs.edit()
                .remove("pendingAppKey")
                .remove("pendingVerifier")
                .remove("pendingState")
                .remove("pendingCreatedAt")
                .putBoolean("returnToBackup", true);

        String error = uri.getQueryParameter("error");
        if (error != null && !error.isEmpty()) {
            clearPending.putBoolean("linking", false)
                    .putString("lastError", "access_denied".equals(error)
                            ? "已取消 Dropbox 授權" : "Dropbox 授權未完成，請再試一次")
                    .commit();
            return;
        }

        String returnedState = uri.getQueryParameter("state");
        String code = uri.getQueryParameter("code");
        long age = System.currentTimeMillis() - createdAt;
        boolean stateValid = returnedState != null && !pendingState.isEmpty()
                && MessageDigest.isEqual(
                        pendingState.getBytes(StandardCharsets.UTF_8),
                        returnedState.getBytes(StandardCharsets.UTF_8));
        if (!stateValid || age < 0 || age > PENDING_TTL_MS
                || !isValidAppKey(pendingKey) || pendingVerifier.isEmpty()
                || code == null || code.trim().isEmpty()) {
            clearPending.putBoolean("linking", false)
                    .putString("lastError", "授權驗證已逾時或無效，請重新點擊一鍵連結 Dropbox")
                    .commit();
            return;
        }

        clearPending.putBoolean("linking", true).remove("lastError").commit();
        final String authCode = code.trim();
        new Thread(() -> {
            try {
                String refresh = exchangeCode(pendingKey, pendingVerifier, REDIRECT_URI, authCode);
                connect(app, pendingKey, refresh);
                BackupJobs.configure(app, true);
                BackupJobs.now(app);
            } catch (Exception unavailable) {
                preferences(app).edit()
                        .putBoolean("linking", false)
                        .putString("lastError", "無法完成 Dropbox 授權，請確認網路與 Redirect URI 後再試")
                        .apply();
            }
        }, "dropbox-callback-exchange").start();
    }

    static String exchange(Flow flow, String code) throws IOException, JSONException {
        return exchangeCode(flow.appKey, flow.verifier, flow.redirectUri, code);
    }

    private static String exchangeCode(String appKey, String verifier, String redirectUri, String code)
            throws IOException, JSONException {
        List<String> params = new ArrayList<>(Arrays.asList(
                "grant_type", "authorization_code",
                "client_id", appKey,
                "code_verifier", verifier,
                "code", code));
        if (redirectUri != null && !redirectUri.isEmpty()) {
            params.add("redirect_uri");
            params.add(redirectUri);
        }
        return token(params.toArray(new String[0])).getString("refresh_token");
    }

    static void connect(Context context, String key, String refresh) throws GeneralSecurityException, IOException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey());
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(refresh.getBytes(StandardCharsets.UTF_8));
        byte[] record = Arrays.copyOf(iv, iv.length + encrypted.length);
        System.arraycopy(encrypted, 0, record, iv.length, encrypted.length);
        preferences(context).edit()
                .putString("appKey", key)
                .putString("refresh", Base64.encodeToString(record, URL_FLAGS))
                .putBoolean("automatic", true)
                .putBoolean("linking", false)
                .remove("pendingAppKey")
                .remove("pendingVerifier")
                .remove("pendingState")
                .remove("pendingCreatedAt")
                .remove("lastError")
                .remove("lastSuccess")
                .apply();
    }

    static void disconnect(Context context) {
        preferences(context).edit().clear().apply();
    }

    static void backup(Context context, String credential) throws IOException, JSONException, GeneralSecurityException {
        File zip = File.createTempFile("accountbook-backup-", ".zip", context.getCacheDir());
        try {
            try (Ledger ledger = new Ledger(context)) {
                ledger.writeBackup(new FileOutputStream(zip));
            }
            String key = preferences(context).getString("appKey", "");
            String access = token("grant_type", "refresh_token", "client_id", key,
                    "refresh_token", decrypt(credential)).getString("access_token");
            if (!credential.equals(preferences(context).getString("refresh", ""))
                    || Thread.currentThread().isInterrupted()) return;
            upload(access, zip);
        } finally {
            zip.delete();
        }
    }

    private static String decrypt(String credential) throws GeneralSecurityException, IOException {
        byte[] record = Base64.decode(credential, URL_FLAGS);
        if (record.length <= 12) throw new GeneralSecurityException("Invalid encrypted credential");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, Arrays.copyOf(record, 12)));
        return new String(cipher.doFinal(record, 12, record.length - 12), StandardCharsets.UTF_8);
    }

    private static SecretKey secretKey() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY_NAME)) return (SecretKey) store.getKey(KEY_NAME, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_NAME,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    private static JSONObject token(String... fields) throws IOException, JSONException {
        Uri.Builder form = new Uri.Builder();
        for (int i = 0; i < fields.length; i += 2) form.appendQueryParameter(fields[i], fields[i + 1]);
        byte[] bytes = form.build().getEncodedQuery().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = post(TOKEN_ENDPOINT);
        try {
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream output = connection.getOutputStream()) { output.write(bytes); }
            check(connection);
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[2048];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (body.size() + size > 65536) throw new IOException("授權回應過長");
                    body.write(buffer, 0, size);
                }
                return new JSONObject(body.toString("UTF-8"));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void upload(String access, File file) throws IOException, JSONException {
        HttpURLConnection connection = post(UPLOAD_ENDPOINT);
        try {
            connection.setRequestProperty("Authorization", "Bearer " + access);
            connection.setRequestProperty("Content-Type", "application/octet-stream");
            connection.setRequestProperty("Dropbox-API-Arg", new JSONObject().put("path", BACKUP_PATH)
                    .put("mode", "overwrite").put("mute", true).toString());
            connection.setFixedLengthStreamingMode(file.length());
            try (InputStream input = new FileInputStream(file); OutputStream output = connection.getOutputStream()) {
                byte[] bytes = new byte[16384];
                int size;
                while ((size = input.read(bytes)) != -1) output.write(bytes, 0, size);
            }
            check(connection);
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection post(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setDoOutput(true);
        return connection;
    }

    private static void check(HttpURLConnection connection) throws IOException {
        int status = connection.getResponseCode();
        if (status >= 200 && status < 300) return;
        throw new HttpFailure(status);
    }

    static final class HttpFailure extends IOException {
        final int status;
        HttpFailure(int status) {
            super("Dropbox 回應 " + status);
            this.status = status;
        }
    }
}
