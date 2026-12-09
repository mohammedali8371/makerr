package com.aivideostudio;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private EditText promptInput;
    private TextView status;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildScreen();
    }

    private void buildScreen() {
        int pad = dp(18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(0xFFF4F5F8);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);

        TextView title = new TextView(this);
        title.setText("AI VIDEO STUDIO");
        title.setTextSize(25);
        title.setTextColor(0xFF172554);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(20), 0, dp(8));
        content.addView(title, matchWrap());

        TextView subtitle = new TextView(this);
        subtitle.setText("مخرجك الذكي داخل CapCut");
        subtitle.setTextSize(18);
        subtitle.setTextColor(0xFF334155);
        subtitle.setGravity(Gravity.CENTER);
        content.addView(subtitle, matchWrap());

        TextView promptLabel = new TextView(this);
        promptLabel.setText("اكتب وصف الفيديو الذي تريد إنتاجه");
        promptLabel.setTextSize(16);
        promptLabel.setTextColor(0xFF111827);
        promptLabel.setPadding(0, dp(26), 0, dp(8));
        content.addView(promptLabel, matchWrap());

        promptInput = new EditText(this);
        promptInput.setHint("مثال: اصنع فيديو وثائقي عن العودة بالزمن، دقيقة واحدة، تعليق عربي وموسيقى غامضة...");
        promptInput.setTextSize(15);
        promptInput.setGravity(Gravity.TOP | Gravity.RIGHT);
        promptInput.setMinLines(5);
        promptInput.setPadding(pad, pad, pad, pad);
        content.addView(promptInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));

        Button plan = new Button(this);
        plan.setText("تحليل البرومبت وتجهيز خطة المشاهد");
        plan.setOnClickListener(v -> {
            String prompt = promptInput.getText().toString().trim();
            if (prompt.isEmpty()) {
                status.setText("اكتب وصف الفيديو أولاً.");
            } else {
                status.setText("تم حفظ وصفك محلياً. مرحلة تحليل البرومبت وتوليد خطة المشاهد قيد التطوير؛ لا يتم إرسال أي بيانات إلى خادم خارجي.");
            }
        });
        content.addView(plan, matchWrap());

        Button accessibility = new Button(this);
        accessibility.setText("تفعيل مساعد CapCut");
        accessibility.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        content.addView(accessibility, matchWrap());

        Button openCapCut = new Button(this);
        openCapCut.setText("فتح CapCut");
        openCapCut.setOnClickListener(v -> {
            Intent launch = getPackageManager().getLaunchIntentForPackage("com.lemon.lvoverseas");
            if (launch == null) {
                status.setText("لم يتم العثور على CapCut. ثبّت التطبيق الرسمي أولاً.");
            } else {
                startActivity(launch);
            }
        });
        content.addView(openCapCut, matchWrap());

        status = new TextView(this);
        status.setText("الحالة: النسخة التأسيسية. لا يوجد اتصال API أو مفاتيح.");
        status.setTextSize(14);
        status.setTextColor(0xFF475569);
        status.setPadding(0, dp(20), 0, dp(10));
        content.addView(status, matchWrap());

        TextView note = new TextView(this);
        note.setText("مهم: المساعد لا ينفذ أي ضغطات داخل CapCut قبل تفعيل خدمة إمكانية الوصول من إعدادات الهاتف. لن يصدّر أو ينشر أي فيديو دون اختيارك.");
        note.setTextSize(13);
        note.setTextColor(0xFF64748B);
        content.addView(note, matchWrap());

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
