package com.parental.control.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final String PREFS = "makerr_private";
    private static final String KEY_SERVER = "server_url";
    private static final String KEY_TOKEN = "access_token";

    private SharedPreferences preferences;
    private EditText serverUrl;
    private EditText emailInput;
    private EditText passwordInput;
    private TextView status;
    private LinearLayout content;
    private String accessToken = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        accessToken = preferences.getString(KEY_TOKEN, "");
        renderScreen();
    }

    private void renderScreen() {
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(22);
        content.setPadding(padding, padding, padding, padding);
        scroll.addView(content);

        TextView heading = new TextView(this);
        heading.setText("Maker — الرقابة الأبوية");
        heading.setTextSize(25);
        heading.setPadding(0, 0, 0, dp(12));
        content.addView(heading, matchWrap());

        TextView intro = new TextView(this);
        intro.setText("إدارة حساب ولي الأمر وربط الأجهزة بطريقة واضحة وبموافقة مستخدم الجهاز.");
        intro.setTextSize(15);
        intro.setPadding(0, 0, 0, dp(18));
        content.addView(intro, matchWrap());

        serverUrl = new EditText(this);
        serverUrl.setSingleLine(true);
        serverUrl.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        serverUrl.setHint("رابط الخادم HTTPS");
        serverUrl.setText(preferences.getString(KEY_SERVER, ""));
        content.addView(serverUrl, matchWrap());

        if (accessToken.isEmpty()) {
            renderAuthentication();
        } else {
            renderParentDashboard();
        }

        status = new TextView(this);
        status.setText("جاهز");
        status.setTextSize(14);
        status.setPadding(0, dp(18), 0, dp(12));
        content.addView(status, matchWrap());
        setContentView(scroll);
    }

    private void renderAuthentication() {
        emailInput = new EditText(this);
        emailInput.setSingleLine(true);
        emailInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailInput.setHint("البريد الإلكتروني");
        content.addView(emailInput, matchWrap());

        passwordInput = new EditText(this);
        passwordInput.setSingleLine(true);
        passwordInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setHint("كلمة المرور — 12 حرفاً على الأقل");
        content.addView(passwordInput, matchWrap());

        Button login = makeButton("تسجيل الدخول");
        content.addView(login, matchWrap());
        login.setOnClickListener(v -> authenticate("/v1/auth/login", login));

        Button register = makeButton("إنشاء حساب ولي أمر");
        content.addView(register, matchWrap());
        register.setOnClickListener(v -> authenticate("/v1/auth/register", register));
    }

    private void renderParentDashboard() {
        TextView account = new TextView(this);
        account.setText("تم تسجيل الدخول. هذا القسم مخصص لإدارة حساب ولي الأمر.");
        account.setTextSize(16);
        account.setPadding(0, dp(12), 0, dp(12));
        content.addView(account, matchWrap());

        Button pairing = makeButton("إنشاء رمز ربط لجهاز الطفل");
        content.addView(pairing, matchWrap());
        pairing.setOnClickListener(v -> createPairingCode(pairing));

        Button devices = makeButton("عرض الأجهزة المرتبطة");
        content.addView(devices, matchWrap());
        devices.setOnClickListener(v -> loadDevices(devices));

        Button logout = makeButton("تسجيل الخروج");
        content.addView(logout, matchWrap());
        logout.setOnClickListener(v -> {
            accessToken = "";
            preferences.edit().remove(KEY_TOKEN).apply();
            renderScreen();
        });
    }

    private void authenticate(String path, Button button) {
        String base = getBaseUrl();
        String email = emailInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        if (base == null) {
            setStatus("أدخل رابط الخادم الصحيح الذي يبدأ بـ https://");
            return;
        }
        if (email.isEmpty() || password.length() < 12) {
            setStatus("أدخل البريد الإلكتروني وكلمة مرور من 12 حرفاً على الأقل.");
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("email", email);
            body.put("password", password);
        } catch (Exception ignored) {
            setStatus("تعذر تجهيز بيانات الطلب.");
            return;
        }

        setBusy(button, true, "جارٍ الاتصال...");
        request("POST", path, body, null, result -> {
            setBusy(button, false, null);
            if (result.code >= 200 && result.code < 300) {
                try {
                    String token = result.json.getString("access_token");
                    accessToken = token;
                    preferences.edit().putString(KEY_SERVER, base)
                            .putString(KEY_TOKEN, token).apply();
                    renderScreen();
                } catch (Exception error) {
                    setStatus("استجابة الخادم غير مكتملة.");
                }
            } else {
                setStatus("فشل الطلب (" + result.code + "): " + result.message);
            }
        });
    }

    private void createPairingCode(Button button) {
        if (getBaseUrl() == null) {
            setStatus("أدخل رابط الخادم HTTPS أولاً.");
            return;
        }
        setBusy(button, true, "جارٍ إنشاء الرمز...");
        request("POST", "/v1/pairing/code", new JSONObject(), accessToken, result -> {
            setBusy(button, false, null);
            if (result.code >= 200 && result.code < 300) {
                try {
                    String code = result.json.getString("pairing_code");
                    int seconds = result.json.optInt("expires_in_seconds", 600);
                    setStatus("رمز الربط (صالح لمدة " + (seconds / 60) + " دقائق):\n" + code
                            + "\nأدخله على جهاز الطفل أثناء إعداد ظاهر وبموافقة مستخدمه.");
                } catch (Exception error) {
                    setStatus("تعذر قراءة رمز الربط.");
                }
            } else {
                setStatus("تعذر إنشاء الرمز (" + result.code + "): " + result.message);
            }
        });
    }

    private void loadDevices(Button button) {
        if (getBaseUrl() == null) {
            setStatus("أدخل رابط الخادم HTTPS أولاً.");
            return;
        }
        setBusy(button, true, "جارٍ تحميل الأجهزة...");
        request("GET", "/v1/devices", null, accessToken, result -> {
            setBusy(button, false, null);
            if (result.code >= 200 && result.code < 300) {
                try {
                    JSONArray devices = result.array;
                    if (devices == null || devices.length() == 0) {
                        setStatus("لا توجد أجهزة مرتبطة حتى الآن.");
                        return;
                    }
                    StringBuilder text = new StringBuilder("الأجهزة المرتبطة:\n");
                    for (int i = 0; i < devices.length(); i++) {
                        JSONObject device = devices.getJSONObject(i);
                        text.append("• ").append(device.optString("name", "جهاز"))
                                .append(" — ").append(device.optString("platform", "android"))
                                .append(" — رقم ").append(device.optInt("id")).append("\n");
                    }
                    setStatus(text.toString());
                } catch (Exception error) {
                    setStatus("تعذر قراءة قائمة الأجهزة.");
                }
            } else {
                setStatus("تعذر تحميل الأجهزة (" + result.code + "): " + result.message);
            }
        });
    }

    private void request(String method, String path, JSONObject body, String token, RequestCallback callback) {
        String base = getBaseUrl();
        if (base == null) {
            callback.onResult(new ApiResult(0, null, null, "رابط الخادم غير صحيح"));
            return;
        }
        new Thread(() -> {
            HttpURLConnection connection = null;
            ApiResult result;
            try {
                connection = (HttpURLConnection) new URL(base + path).openConnection();
                connection.setRequestMethod(method);
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(12000);
                connection.setRequestProperty("Accept", "application/json");
                if (token != null && !token.isEmpty()) {
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                }
                if (body != null) {
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    try (OutputStream output = connection.getOutputStream()) {
                        output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 400
                        ? connection.getInputStream() : connection.getErrorStream();
                StringBuilder response = new StringBuilder();
                if (stream != null) {
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) response.append(line);
                    }
                }
                String raw = response.toString();
                JSONObject json = null;
                JSONArray array = null;
                String message = raw;
                try {
                    if (raw.startsWith("[")) array = new JSONArray(raw);
                    else if (raw.startsWith("{")) {
                        json = new JSONObject(raw);
                        message = json.optString("detail", raw);
                    }
                } catch (Exception ignored) { }
                result = new ApiResult(code, json, array, message);
            } catch (Exception error) {
                result = new ApiResult(0, null, null,
                        error.getClass().getSimpleName() + ": " + error.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
            }
            ApiResult finalResult = result;
            runOnUiThread(() -> callback.onResult(finalResult));
        }).start();
    }

    private String getBaseUrl() {
        String value = serverUrl.getText().toString().trim().replaceAll("/+$", "");
        if (!value.startsWith("https://") || value.length() <= 8) return null;
        preferences.edit().putString(KEY_SERVER, value).apply();
        return value;
    }

    private void setStatus(String message) {
        if (status != null) status.setText(message);
    }

    private void setBusy(Button button, boolean busy, String message) {
        button.setEnabled(!busy);
        if (message != null) setStatus(message);
    }

    private Button makeButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        return button;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private interface RequestCallback {
        void onResult(ApiResult result);
    }

    private static class ApiResult {
        final int code;
        final JSONObject json;
        final JSONArray array;
        final String message;

        ApiResult(int code, JSONObject json, JSONArray array, String message) {
            this.code = code;
            this.json = json;
            this.array = array;
            this.message = message == null ? "" : message;
        }
    }
}
