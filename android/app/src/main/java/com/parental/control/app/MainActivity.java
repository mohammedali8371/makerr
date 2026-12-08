package com.parental.control.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private EditText serverUrl;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(24);
        page.setPadding(padding, padding, padding, padding);

        TextView heading = new TextView(this);
        heading.setText("Maker — الرقابة الأبوية");
        heading.setTextSize(24);
        page.addView(heading, matchWrap());

        TextView explanation = new TextView(this);
        explanation.setText("نسخة اختبارية أولية. لا تبدأ الكاميرا أو الميكروفون أو تجمع بيانات الجهاز. أدخل عنوان HTTPS للخادم ثم اختبر الاتصال.");
        explanation.setTextSize(16);
        explanation.setPadding(0, dp(16), 0, dp(16));
        page.addView(explanation, matchWrap());

        serverUrl = new EditText(this);
        serverUrl.setSingleLine(true);
        serverUrl.setHint("https://your-service.onrender.com");
        serverUrl.setInputType( android.text.InputType.TYPE_TEXT_VARIATION_URI );
        page.addView(serverUrl, matchWrap());

        Button checkButton = new Button(this);
        checkButton.setText("اختبار اتصال الخادم");
        page.addView(checkButton, matchWrap());

        status = new TextView(this);
        status.setText("الحالة: لم يتم الاختبار بعد");
        status.setTextSize(16);
        status.setPadding(0, dp(18), 0, 0);
        page.addView(status, matchWrap());

        checkButton.setOnClickListener(view -> checkServer(checkButton));
        setContentView(page);
    }

    private void checkServer(Button button) {
        String base = serverUrl.getText().toString().trim();
        if (!base.startsWith("https://") || base.length() <= "https://".length()) {
            status.setText("أدخل رابط HTTPS صحيحاً للخادم.");
            return;
        }

        button.setEnabled(false);
        status.setText("جارٍ فحص الخادم...");
        new Thread(() -> {
            HttpURLConnection connection = null;
            String result;
            try {
                URL url = new URL(base.replaceAll("/+$", "") + "/health");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 400
                        ? connection.getInputStream() : connection.getErrorStream();
                StringBuilder body = new StringBuilder();
                if (stream != null) {
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                }
                result = "رمز الاستجابة: " + code + "\n" + body;
            } catch (Exception error) {
                result = "تعذر الاتصال: " + error.getClass().getSimpleName()
                        + " — " + error.getMessage();
            } finally {
                if (connection != null) connection.disconnect();
            }

            final String message = result;
            runOnUiThread(() -> {
                status.setText(message);
                button.setEnabled(true);
            });
        }).start();
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
