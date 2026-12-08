package com.parental.control.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final String PREFS = "makerr_device";
    private static final String KEY_INSTALL_ID = "installation_id";
    private static final String KEY_REGISTERED = "registered";
    private TextView status;
    private CheckBox consent;
    private Button registerButton;
    private SharedPreferences preferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        showSetup();
    }

    private void showSetup() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(24);
        layout.setPadding(padding, padding, padding, padding);
        scroll.addView(layout);

        TextView title = new TextView(this);
        title.setText("Maker");
        title.setTextSize(30);
        title.setPadding(0, 0, 0, dp(10));
        layout.addView(title, matchWrap());

        TextView subtitle = new TextView(this);
        subtitle.setText("إعداد جهاز الطفل");
        subtitle.setTextSize(21);
        subtitle.setPadding(0, 0, 0, dp(18));
        layout.addView(subtitle, matchWrap());

        TextView explanation = new TextView(this);
        explanation.setText(
                "بعد موافقتك، سيرسل التطبيق اسم الجهاز وطرازه وإصدار Android إلى خادم Maker، " +
                "وسيظهر إشعار بتسجيل الجهاز في بوت ولي الأمر. لا يحتاج هذا الإعداد إلى حساب أو كلمة مرور."
        );
        explanation.setTextSize(16);
        explanation.setPadding(0, 0, 0, dp(18));
        layout.addView(explanation, matchWrap());

        consent = new CheckBox(this);
        consent.setText("أفهم وأوافق على إرسال بيانات تعريف الجهاز المذكورة أعلاه إلى ولي الأمر.");
        consent.setTextSize(15);
        layout.addView(consent, matchWrap());

        registerButton = new Button(this);
        registerButton.setText("موافقة وربط الجهاز");
        layout.addView(registerButton, matchWrap());
        registerButton.setOnClickListener(v -> registerDevice());

        status = new TextView(this);
        status.setTextSize(15);
        status.setPadding(0, dp(18), 0, dp(8));
        layout.addView(status, matchWrap());

        if (preferences.getBoolean(KEY_REGISTERED, false)) {
            consent.setVisibility(android.view.View.GONE);
            registerButton.setText("إعادة إرسال حالة الجهاز");
            status.setText("هذا الجهاز مسجل مسبقاً في Maker.");
        } else {
            status.setText("لم يتم تسجيل الجهاز بعد.");
        }

        setContentView(scroll);
    }

    private void registerDevice() {
        if (!preferences.getBoolean(KEY_REGISTERED, false) && !consent.isChecked()) {
            status.setText("يرجى الموافقة أولاً حتى يتم تسجيل الجهاز.");
            return;
        }
        String base = BuildConfig.API_BASE_URL == null ? "" : BuildConfig.API_BASE_URL.trim();
        base = base.replaceAll("/+$", "");
        if (!base.startsWith("https://") || base.length() <= 8) {
            status.setText("خادم Maker لم يُضبط بعد. يلزم إعداد رابط الخادم قبل النشر.");
            return;
        }

        String installId = preferences.getString(KEY_INSTALL_ID, null);
        if (installId == null) {
            installId = UUID.randomUUID().toString().replace("-", "")
                    + UUID.randomUUID().toString().replace("-", "");
            preferences.edit().putString(KEY_INSTALL_ID, installId).apply();
        }

        String manufacturer = Build.MANUFACTURER == null ? "Android" : Build.MANUFACTURER;
        String model = Build.MODEL == null ? "جهاز Android" : Build.MODEL;
        String deviceName = (manufacturer + " " + model).trim();
        String androidVersion = Build.VERSION.RELEASE == null ? "غير معروف" : Build.VERSION.RELEASE;

        JSONObject body = new JSONObject();
        try {
            body.put("installation_id", installId);
            body.put("device_name", deviceName);
            body.put("model", model);
            body.put("android_version", androidVersion);
            body.put("consent", true);
        } catch (Exception error) {
            status.setText("تعذر تجهيز بيانات التسجيل.");
            return;
        }

        registerButton.setEnabled(false);
        status.setText("جارٍ تسجيل الجهاز...");
        String endpoint = base + "/v1/device/register";
        new Thread(() -> {
            HttpURLConnection connection = null;
            int responseCode = 0;
            String responseText = "";
            try {
                connection = (HttpURLConnection) new URL(endpoint).openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(12000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                responseCode = connection.getResponseCode();
                InputStream stream = responseCode >= 200 && responseCode < 400
                        ? connection.getInputStream() : connection.getErrorStream();
                if (stream != null) {
                    StringBuilder response = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) response.append(line);
                    }
                    responseText = response.toString();
                }
            } catch (Exception error) {
                responseText = error.getClass().getSimpleName() + ": " + error.getMessage();
            } finally {
                if (connection != null) connection.disconnect();
            }

            final int code = responseCode;
            final String message = responseText;
            runOnUiThread(() -> {
                registerButton.setEnabled(true);
                if (code >= 200 && code < 300) {
                    preferences.edit().putBoolean(KEY_REGISTERED, true).apply();
                    consent.setVisibility(android.view.View.GONE);
                    registerButton.setText("إعادة إرسال حالة الجهاز");
                    status.setText("تم تسجيل الجهاز بنجاح. سيظهر إشعار في بوت ولي الأمر.");
                } else {
                    status.setText("تعذر تسجيل الجهاز (" + code + ").\n" + message);
                }
            });
        }).start();
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
