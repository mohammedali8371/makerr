package com.aivideostudio;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int PICK_MEDIA = 410;
    private EditText promptInput;
    private TextView status;
    private TextView planView;
    private TextView mediaView;
    private PromptPlanner.Plan currentPlan;
    private final List<Uri> selectedMedia = new ArrayList<>();
    private final BroadcastReceiver geminiReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshGeminiResult(); }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildScreen();
        registerReceiver(geminiReceiver, new IntentFilter("com.aivideostudio.GEMINI_BRIDGE_UPDATE"));
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(geminiReceiver); } catch (IllegalArgumentException ignored) { }
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        if (status != null) updateStatus();
    }

    private void buildScreen() {
        int pad = dp(18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(0xFFF4F6FA);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);

        TextView title = new TextView(this);
        title.setText("AI VIDEO STUDIO");
        title.setTextSize(25);
        title.setTextColor(0xFF172554);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(18), 0, dp(6));
        content.addView(title, matchWrap());

        TextView subtitle = new TextView(this);
        subtitle.setText("مخرجك الذكي لمساعدتك في المونتاج على CapCut");
        subtitle.setTextSize(16);
        subtitle.setTextColor(0xFF334155);
        subtitle.setGravity(Gravity.CENTER);
        content.addView(subtitle, matchWrap());

        addSection(content, "1 — اكتب فكرة الفيديو");
        promptInput = new EditText(this);
        promptInput.setHint("مثال: فيديو وثائقي غامض عن العودة بالزمن، مدته دقيقة، عمودي 9:16، تعليق صوتي عربي...");
        promptInput.setTextSize(15);
        promptInput.setGravity(Gravity.TOP | Gravity.RIGHT);
        promptInput.setMinLines(4);
        promptInput.setPadding(pad, pad, pad, pad);
        content.addView(promptInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(135)));

        Button plan = button("حلّل الفكرة وأنشئ خطة المشاهد");
        plan.setOnClickListener(v -> createPlan());
        content.addView(plan, matchWrap());

        addSection(content, "2 — جهّز الصور والفيديوهات");
        Button chooseMedia = button("اختيار الصور والفيديوهات من الهاتف");
        chooseMedia.setOnClickListener(v -> chooseMedia());
        content.addView(chooseMedia, matchWrap());

        mediaView = new TextView(this);
        mediaView.setText("لم تختر وسائط بعد.");
        mediaView.setTextColor(0xFF475569);
        mediaView.setTextSize(14);
        mediaView.setPadding(0, dp(6), 0, dp(8));
        content.addView(mediaView, matchWrap());

        addSection(content, "3 — قوالب Canva والتصاميم");
        Button canvaSetup = button("تفعيل مساعد Canva");
        canvaSetup.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        content.addView(canvaSetup, matchWrap());
        Button canvaTemplates = button("فتح مكتبة قوالب Canva");
        canvaTemplates.setOnClickListener(v -> openCanvaTemplates());
        content.addView(canvaTemplates, matchWrap());

        addSection(content, "4 — الحركة والمؤثرات عبر Alight Motion");
        Button alightSetup = button("تفعيل مساعد Alight Motion");
        alightSetup.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        content.addView(alightSetup, matchWrap());
        Button alightOpen = button("فتح Alight Motion");
        alightOpen.setOnClickListener(v -> openAlightMotion());
        content.addView(alightOpen, matchWrap());

        addSection(content, "5 — ربط Gemini الذكي");
        Button geminiSetup = button("تفعيل مساعد Gemini");
        geminiSetup.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        content.addView(geminiSetup, matchWrap());
        Button geminiTest = button("اختبار Gemini — إرسال طلب تجريبي");
        geminiTest.setOnClickListener(v -> launchGeminiTest());
        content.addView(geminiTest, matchWrap());

        addSection(content, "6 — افتح CapCut ونفّذ المونتاج");
        Button accessibility = button("إعداد مساعد CapCut");
        accessibility.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        content.addView(accessibility, matchWrap());

        Button openTemplates = button("فتح CapCut لاختيار قالب عام");
        openTemplates.setOnClickListener(v -> openCapCut());
        content.addView(openTemplates, matchWrap());

        Button copy = button("نسخ خطة المشاهد");
        copy.setOnClickListener(v -> copyPlan());
        content.addView(copy, matchWrap());

        addSection(content, "خطة المونتاج");
        planView = new TextView(this);
        planView.setText("ستظهر هنا المشاهد والتوقيتات والنصوص المقترحة بعد تحليل الفكرة.");
        planView.setTextSize(14);
        planView.setTextColor(0xFF172033);
        planView.setBackgroundColor(0xFFFFFFFF);
        planView.setPadding(pad, pad, pad, pad);
        content.addView(planView, matchWrap());

        status = new TextView(this);
        status.setTextSize(13);
        status.setTextColor(0xFF475569);
        status.setPadding(0, dp(16), 0, dp(8));
        content.addView(status, matchWrap());
        updateStatus();

        TextView note = new TextView(this);
        note.setText("ملاحظة: ربط Gemini تجريبي ويعتمد على عناصر واجهته؛ قد يحتاج إرسال الطلب أو نسخ الرد يدوياً إذا تغيّر تصميم التطبيق أو منع الوصول إلى النص. لا يتم رفع ملفات الوسائط تلقائياً ولا تصدير فيديو دون موافقتك.");
        note.setTextSize(12);
        note.setTextColor(0xFF64748B);
        content.addView(note, matchWrap());

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }


    private void launchGeminiTest() {
        String request = promptInput.getText().toString().trim();
        if (request.isEmpty()) request = "أجب بالعربية باختصار: اكتب فكرة فيديو تعليمية من ثلاثة مشاهد.";
        getSharedPreferences("gemini_bridge", MODE_PRIVATE).edit()
                .putString("pending_request", request).putString("state", "starting").putString("response", "")
                .putLong("request_token", System.currentTimeMillis()).apply();
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
        if (launch == null) {
            Toast.makeText(this, "لم يتم العثور على تطبيق Gemini. ثبّته أو حدّثه أولاً.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivity(launch);
            status.setText("Gemini: تم فتح التطبيق. ينتظر MAKERR ظهور حقل الكتابة لإدخال الطلب.");
        } catch (Exception ex) {
            Toast.makeText(this, "تعذر فتح Gemini: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshGeminiResult() {
        if (status == null) return;
        android.content.SharedPreferences prefs = getSharedPreferences("gemini_bridge", MODE_PRIVATE);
        String state = prefs.getString("state", "idle");
        String response = prefs.getString("response", "");
        String label;
        switch (state) {
            case "opened_waiting_input": label = "Gemini مفتوح؛ لم يتم العثور على حقل الكتابة بعد."; break;
            case "request_inserted": label = "تم إدخال الطلب في Gemini؛ يجري البحث عن زر الإرسال."; break;
            case "request_sent_waiting_response": label = "تم إرسال الطلب؛ ننتظر اكتمال رد Gemini."; break;
            case "response_candidate":
                label = "تم التقاط نص ظاهر من Gemini (مرشح للمراجعة):";
                if (!response.isEmpty()) planView.setText(response);
                break;
            case "input_not_accessible": label = "تعذر الوصول إلى حقل الكتابة. أكمل الإرسال يدوياً داخل Gemini."; break;
            case "interrupted": label = "توقفت خدمة Gemini بواسطة النظام."; break;
            default: label = "حالة Gemini: " + state;
        }
        status.setText(label);
    }

    private void createPlan() {
        try {
            currentPlan = PromptPlanner.create(promptInput.getText().toString());
            planView.setText(currentPlan.toReadableText());
            Toast.makeText(this, "تم إنشاء الخطة محلياً", Toast.LENGTH_SHORT).show();
        } catch (IllegalArgumentException ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void chooseMedia() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_MEDIA);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_MEDIA || resultCode != RESULT_OK || data == null) return;
        selectedMedia.clear();
        try {
            if (data.getClipData() != null) {
                ClipData clip = data.getClipData();
                for (int i = 0; i < clip.getItemCount(); i++) addSelectedUri(clip.getItemAt(i).getUri(), data);
            } else if (data.getData() != null) {
                addSelectedUri(data.getData(), data);
            }
        } catch (Exception ignored) { }
        mediaView.setText("تم اختيار " + selectedMedia.size() + " ملف/ملفات. ستظل الملفات على هاتفك.");
    }

    private void addSelectedUri(Uri uri, Intent data) {
        if (uri == null) return;
        selectedMedia.add(uri);
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        } catch (SecurityException ignored) { }
    }

    private void openCanvaTemplates() {
        try {
            Intent app = getPackageManager().getLaunchIntentForPackage("com.canva.editor");
            if (app != null) {
                app.putExtra("template_category", "video");
                startActivity(app);
            } else {
                Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.canva.com/templates/"));
                startActivity(web);
            }
            Toast.makeText(this, "اختر قالب الفيديو من Canva ثم احفظه أو شاركه إلى MAKERR/CapCut.", Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            Toast.makeText(this, "تعذر فتح Canva: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openAlightMotion() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.alightcreative.motion");
        if (launch == null) {
            Toast.makeText(this, "لم يتم العثور على Alight Motion. ثبّته أولاً.", Toast.LENGTH_LONG).show();
            return;
        }
        try { startActivity(launch); }
        catch (Exception ex) { Toast.makeText(this, "تعذر فتح Alight Motion: " + ex.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void openCapCut() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.lemon.lvoverseas");
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage("com.lemon.lvoverseas.huawei");
        if (launch == null) {
            Toast.makeText(this, "لم يتم العثور على CapCut. تأكد من تثبيته.", Toast.LENGTH_LONG).show();
        } else {
            startActivity(launch);
        }
    }

    private void copyPlan() {
        if (currentPlan == null) {
            Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("AI Video Studio plan", currentPlan.toReadableText()));
        Toast.makeText(this, "تم نسخ الخطة", Toast.LENGTH_SHORT).show();
    }

    private void updateStatus() {
        boolean enabled = false;
        AccessibilityManager manager = (AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
        if (manager != null) {
            String target = getPackageName() + "/" + CapCutAutomationService.class.getName();
            for (android.accessibilityservice.AccessibilityServiceInfo info :
                    manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
                if (info.getId() != null && info.getId().equalsIgnoreCase(target)) enabled = true;
            }
        }
        status.setText(enabled
                ? "حالة المساعد: خدمة إمكانية الوصول مفعّلة."
                : "حالة المساعد: غير مفعّلة. يمكنك تفعيلها من الزر أعلاه.");
    }

    private void addSection(LinearLayout parent, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextSize(17);
        heading.setTextColor(0xFF1D4ED8);
        heading.setPadding(0, dp(20), 0, dp(8));
        parent.addView(heading, matchWrap());
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        return b;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
