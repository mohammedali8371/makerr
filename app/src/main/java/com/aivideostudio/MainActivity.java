package com.aivideostudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.accessibility.AccessibilityManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int PICK_MEDIA = 410;
    private static final int EXPORT_TEXT = 411;
    private String pendingExportText = null;
    private EditText promptInput;
    private TextView status, planView, mediaView, geminiOutput, accessibilityStatus;
    private LinearLayout planContainer;
    private PromptPlanner.Plan currentPlan;
    private boolean restoringDraft = false;
    private final List<Uri> selectedMedia = new ArrayList<>();

    private final BroadcastReceiver geminiReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshGeminiResult(); }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildScreen();
        restoreDraft();
        try { registerReceiver(geminiReceiver, new IntentFilter("com.aivideostudio.GEMINI_BRIDGE_UPDATE")); }
        catch (Exception ignored) { }
        handleIncomingShare(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingShare(intent);
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(geminiReceiver); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override protected void onPause() {
        if (promptInput != null) saveDraft();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (status != null) updateStatus();
        refreshAccessibilityStatus();
        refreshGeminiResult();
    }

    private void buildScreen() {
        int pad = dp(18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF3F4F8);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, dp(12), pad, dp(28));
        scroll.addView(content);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(pad, dp(25), pad, dp(25));
        hero.setBackground(gradient(0xFF171A3A, 0xFF4931A5, dp(24)));
        TextView logo = text("MAKERR", 29, 0xFFFFFFFF, true);
        logo.setGravity(Gravity.CENTER);
        hero.addView(logo, matchWrap());
        TextView tagline = text("استوديو صناعة الفيديو بالذكاء الاصطناعي", 15, 0xFFE3E4FF, false);
        tagline.setGravity(Gravity.CENTER);
        tagline.setPadding(0, dp(6), 0, dp(12));
        hero.addView(tagline, matchWrap());
        TextView chips = text("فكرة  •  مشاهد  •  وسائط  •  مونتاج", 12, 0xFFFFFFFF, true);
        chips.setGravity(Gravity.CENTER);
        hero.addView(chips, matchWrap());
        content.addView(hero, matchWrap());

        addSection(content, "ابدأ مشروعك");
        promptInput = new EditText(this);
        promptInput.setHint("اكتب فكرة الفيديو، مثلاً: قصة غامضة عن العودة بالزمن، دقيقة واحدة، عمودي...");
        promptInput.setTextSize(15);
        promptInput.setGravity(Gravity.TOP | Gravity.RIGHT);
        promptInput.setTextColor(0xFF172033);
        promptInput.setHintTextColor(0xFF8992A5);
        promptInput.setMinLines(4);
        promptInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (!restoringDraft) saveDraft();
            }
        });
        promptInput.setPadding(dp(15), dp(14), dp(15), dp(14));
        promptInput.setBackground(rounded(0xFFFFFFFF, 0xFFE1E5EF, dp(16)));
        content.addView(promptInput, new LinearLayout.LayoutParams(-1, dp(125)));

        Button makePlan = actionButton("إنشاء خطة المشاهد", 0xFF5B45D6);
        makePlan.setOnClickListener(v -> createPlan());
        content.addView(makePlan, buttonParams());

        Button automate = actionButton("ابدأ مساعد الإنتاج التلقائي", 0xFF18845B);
        automate.setOnClickListener(v -> startProductionAssistant());
        content.addView(automate, buttonParams());
        Button continueCanva = actionButton("تابع إلى Canva بعد رد الذكاء الاصطناعي", 0xFF5B45D6);
        continueCanva.setOnClickListener(v -> startCanvaAfterAiReview());
        content.addView(continueCanva, buttonParams());
        Button stopAutomation = actionButton("إيقاف الأتمتة", 0xFF9B3345);
        stopAutomation.setOnClickListener(v -> stopProductionAssistant());
        content.addView(stopAutomation, buttonParams());
        Button capcutStage = actionButton("تابع إلى مرحلة CapCut", 0xFF2866A8);
        capcutStage.setOnClickListener(v -> startCapCutAutomation());
        content.addView(capcutStage, buttonParams());

        addSection(content, "ملفات مشروعك");
        LinearLayout mediaCard = card();
        TextView mediaTitle = text("الوسائط والصور والفيديو", 16, 0xFF202842, true);
        mediaCard.addView(mediaTitle, matchWrap());
        mediaView = text("لم تتم إضافة وسائط بعد. يمكنك الاختيار من الهاتف أو مشاركة تصميم من Canva إلى MAKERR.", 13, 0xFF647087, false);
        mediaView.setPadding(0, dp(7), 0, dp(8));
        mediaCard.addView(mediaView, matchWrap());
        Button pick = actionButton("اختيار صور وفيديوهات من الهاتف", 0xFF27345B);
        pick.setOnClickListener(v -> chooseMedia());
        mediaCard.addView(pick, buttonParams());
        Button shareImport = actionButton("إرشادات الاستيراد من Canva", 0xFF27345B);
        shareImport.setOnClickListener(v -> Toast.makeText(this, "في Canva اختر مشاركة أو تنزيل، ثم مشاركة إلى MAKERR. سيستقبل التطبيق الملفات التي يرسلها Canva مثل الصور أو الفيديو أو PDF؛ لا يمكن تحويلها تلقائياً إلى مشروع Canva قابل للتحرير.", Toast.LENGTH_LONG).show());
        mediaCard.addView(shareImport, buttonParams());
        Button sendCapCut = actionButton("إرسال الوسائط مباشرة إلى CapCut", 0xFF18845B);
        sendCapCut.setOnClickListener(v -> shareProjectToCapCut());
        mediaCard.addView(sendCapCut, buttonParams());
        content.addView(mediaCard, matchWrap());

        addSection(content, "مساعدات التطبيقات");
        LinearLayout apps = card();
        addAppRow(apps, "Canva", "القوالب والتصميم", "فتح Canva", this::openCanvaTemplates);
        addDivider(apps);
        addAppRow(apps, "CapCut", "تركيب المقاطع والصوت والتصدير", "فتح CapCut", this::openCapCut);
        addDivider(apps);
        addAppRow(apps, "Alight Motion", "الحركة والمؤثرات", "فتح Alight Motion", this::openAlightMotion);
        addDivider(apps);
        addAppRow(apps, "Gemini", "المساعدة في كتابة المحتوى", "فتح مساعد Gemini", this::launchGeminiTest);
        content.addView(apps, matchWrap());

        Button accessibility = actionButton("تفعيل خدمات MAKERR", 0xFF6B7280);
        accessibility.setOnClickListener(v -> showAccessibilitySetup());
        content.addView(accessibility, buttonParams());
        accessibilityStatus = text("حالة الخدمات: جارٍ التحقق...", 13, 0xFF647087, false);
        accessibilityStatus.setPadding(dp(10), dp(10), dp(10), dp(10));
        content.addView(accessibilityStatus, matchWrap());

        addSection(content, "خطة المونتاج");
        planContainer = new LinearLayout(this);
        planContainer.setOrientation(LinearLayout.VERTICAL);
        planContainer.setPadding(dp(14), dp(14), dp(14), dp(14));
        planContainer.setBackground(rounded(0xFFFFFFFF, 0xFFE1E5EF, dp(18)));
        planView = text("بعد كتابة الفكرة اضغط «إنشاء خطة المشاهد» لعرض ترتيب المشاهد والتوقيتات والنصوص المقترحة.", 14, 0xFF566176, false);
        planContainer.addView(planView, matchWrap());
        content.addView(planContainer, matchWrap());
        geminiOutput = text("لم يصل رد من Gemini بعد.", 13, 0xFF59647A, false);
        geminiOutput.setPadding(dp(12), dp(10), dp(12), dp(10));
        geminiOutput.setBackground(rounded(0xFFF9F8FF, 0xFFE4E0F5, dp(14)));
        content.addView(geminiOutput, matchWrap());

        Button copy = actionButton("نسخ خطة المشاهد", 0xFF27345B);
        copy.setOnClickListener(v -> copyPlan());
        content.addView(copy, buttonParams());
        Button send = actionButton("مشاركة الخطة والوسائط إلى تطبيق مونتاج", 0xFF5B45D6);
        send.setOnClickListener(v -> shareProject());
        content.addView(send, buttonParams());
        Button exportSrt = actionButton("تصدير الترجمة SRT", 0xFF27345B);
        exportSrt.setOnClickListener(v -> exportSubtitles());
        content.addView(exportSrt, buttonParams());
        Button exportPrompts = actionButton("تصدير أوصاف توليد الصور لكل مشهد", 0xFF27345B);
        exportPrompts.setOnClickListener(v -> exportImagePrompts());
        content.addView(exportPrompts, buttonParams());
        Button exportPlan = actionButton("حفظ ملف المشروع النصي", 0xFF27345B);
        exportPlan.setOnClickListener(v -> exportFullPlan());
        content.addView(exportPlan, buttonParams());

        status = text("جاهز لإنشاء مشروعك", 12, 0xFF647087, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(15), 0, dp(8));
        content.addView(status, matchWrap());

        TextView footer = text("مساعد الإنتاج ينفذ خطوات واجهة محددة بعد تفعيل Accessibility. قد تتطلب بعض الخطوات اختياراً منك حسب إصدار التطبيقات. لا يتم التصدير أو النشر دون موافقتك.", 11, 0xFF8790A1, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(8), dp(6), dp(8), dp(6));
        content.addView(footer, matchWrap());

        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        updateStatus();
    }

    private void addAppRow(LinearLayout parent, String name, String detail, String buttonText, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(name, 15, 0xFF202842, true);
        TextView sub = text(detail, 12, 0xFF788297, false);
        info.addView(title, matchWrap());
        info.addView(sub, matchWrap());
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        Button open = actionButton(buttonText, 0xFF27345B);
        open.setTextSize(11);
        open.setOnClickListener(v -> action.run());
        row.addView(open, new LinearLayout.LayoutParams(dp(112), dp(44)));
        parent.addView(row, matchWrap());
    }

    private void createPlan() {
        try {
            currentPlan = PromptPlanner.create(promptInput.getText().toString());
            saveDraft();
            renderPlan(currentPlan);
            Toast.makeText(this, "تم إنشاء خطة المشاهد على هاتفك", Toast.LENGTH_SHORT).show();
        } catch (IllegalArgumentException ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void renderPlan(PromptPlanner.Plan plan) {
        planContainer.removeAllViews();
        TextView summary = text("المدة: " + plan.durationSeconds + " ثانية   •   المقاس: " + plan.format
                + "\nالأسلوب: " + plan.mood + "   •   اللغة: " + plan.language, 13, 0xFF5B45D6, true);
        summary.setPadding(0, 0, 0, dp(10));
        planContainer.addView(summary, matchWrap());
        for (PromptPlanner.Scene scene : plan.scenes) {
            LinearLayout sceneCard = new LinearLayout(this);
            sceneCard.setOrientation(LinearLayout.VERTICAL);
            sceneCard.setPadding(dp(12), dp(10), dp(12), dp(10));
            sceneCard.setBackground(rounded(0xFFF6F7FC, 0xFFE7E9F2, dp(13)));
            TextView heading = text("المشهد " + scene.number + "  •  " + scene.startSeconds + "–" + scene.endSeconds + " ثانية", 14, 0xFF30256D, true);
            sceneCard.addView(heading, matchWrap());
            sceneCard.addView(text(scene.title, 13, 0xFF27324A, true), matchWrap());
            sceneCard.addView(text("الصورة: " + scene.visual, 12, 0xFF59647A, false), matchWrap());
            sceneCard.addView(text("النص: " + scene.text, 12, 0xFF59647A, false), matchWrap());
            sceneCard.addView(text("الصوت: " + scene.audio, 12, 0xFF59647A, false), matchWrap());
            sceneCard.addView(text("وصف الصورة: " + scene.imagePrompt, 11, 0xFF7165A6, false), matchWrap());
            LinearLayout.LayoutParams lp = matchWrap();
            lp.bottomMargin = dp(9);
            planContainer.addView(sceneCard, lp);
        }
        TextView prompt = text("الفكرة الأصلية: " + plan.originalPrompt, 12, 0xFF7B8496, false);
        planContainer.addView(prompt, matchWrap());
        planView = summary;
    }

    private void chooseMedia() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*", "audio/*", "application/pdf"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_MEDIA);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_MEDIA && resultCode == RESULT_OK && data != null) {
            addUrisFromIntent(data);
            refreshMediaLabel();
        } else if (requestCode == EXPORT_TEXT && resultCode == RESULT_OK && data != null) {
            writeExport(data.getData());
        }
    }

    private void handleIncomingShare(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            addUrisFromIntent(intent);
            refreshMediaLabel();
            if (!selectedMedia.isEmpty()) Toast.makeText(this, "استقبل MAKERR الملفات المشتركة. يمكنك مراجعتها ثم مشاركتها إلى تطبيق المونتاج.", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("unchecked")
    private void addUrisFromIntent(Intent data) {
        if (data == null) return;
        try {
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) addUri(clip.getItemAt(i).getUri(), data);
            }
            Uri one = data.getParcelableExtra(Intent.EXTRA_STREAM);
            if (one == null) one = data.getData();
            addUri(one, data);
            ArrayList<Uri> many = data.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (many != null) for (Uri uri : many) addUri(uri, data);
        } catch (Exception ignored) { }
    }

    private void addUri(Uri uri, Intent source) {
        if (uri == null || selectedMedia.contains(uri)) return;
        selectedMedia.add(uri);
        try {
            int flags = source.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if ((source.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0 && flags != 0)
                getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (Exception ignored) { }
        saveDraft();
    }

    private void refreshMediaLabel() {
        if (mediaView != null) mediaView.setText("الملفات المضافة: " + selectedMedia.size()
                + "\nيمكنك مراجعتها ومشاركتها إلى CapCut أو تطبيق آخر. لا يتم رفعها إلى الإنترنت.");
    }

    private void restoreDraft() {
        restoringDraft = true;
        try {
            android.content.SharedPreferences prefs = getSharedPreferences("makerr_project", MODE_PRIVATE);
            String prompt = prefs.getString("prompt", "");
            if (!prompt.isEmpty()) {
                promptInput.setText(prompt);
                try { currentPlan = PromptPlanner.create(prompt); renderPlan(currentPlan); }
                catch (Exception ignored) { }
            }
            Set<String> saved = prefs.getStringSet("media", new HashSet<>());
            if (saved != null) {
                for (String value : saved) {
                    try {
                        Uri uri = Uri.parse(value);
                        android.os.ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(uri, "r");
                        if (descriptor != null) {
                            descriptor.close();
                            if (!selectedMedia.contains(uri)) selectedMedia.add(uri);
                        }
                    } catch (Exception ignored) { }
                }
            }
        } finally {
            restoringDraft = false;
        }
        refreshMediaLabel();
    }

    private void saveDraft() {
        Set<String> uris = new HashSet<>();
        for (Uri uri : selectedMedia) uris.add(uri.toString());
        getSharedPreferences("makerr_project", MODE_PRIVATE).edit()
                .putString("prompt", promptInput.getText().toString())
                .putStringSet("media", uris).apply();
    }

    private void exportSubtitles() {
        if (currentPlan == null) { Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show(); return; }
        createTextDocument("makerr-subtitles.srt", PromptPlanner.toSrt(currentPlan));
    }

    private void exportImagePrompts() {
        if (currentPlan == null) { Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show(); return; }
        createTextDocument("makerr-image-prompts.txt", PromptPlanner.toImagePromptPack(currentPlan));
    }

    private void exportFullPlan() {
        if (currentPlan == null) { Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show(); return; }
        createTextDocument("makerr-project-plan.txt", currentPlan.toReadableText());
    }

    private void createTextDocument(String filename, String contents) {
        pendingExportText = contents;
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        create.addCategory(Intent.CATEGORY_OPENABLE);
        create.setType("text/plain");
        create.putExtra(Intent.EXTRA_TITLE, filename);
        startActivityForResult(create, EXPORT_TEXT);
    }

    private void writeExport(Uri destination) {
        if (destination == null || pendingExportText == null) return;
        try (OutputStream output = getContentResolver().openOutputStream(destination, "w")) {
            if (output == null) throw new IllegalStateException("تعذر فتح ملف الحفظ");
            output.write(pendingExportText.getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, "تم حفظ الملف بنجاح", Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            Toast.makeText(this, "فشل حفظ الملف: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        } finally {
            pendingExportText = null;
        }
    }

    private void shareProjectToCapCut() {
        if (selectedMedia.isEmpty()) {
            Toast.makeText(this, "أضف صوراً أو فيديوهات أو ملفات صوتية أولاً.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.lemon.lvoverseas");
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage("com.lemon.lvoverseas.huawei");
        String packageName = launch == null || launch.getComponent() == null ? null : launch.getComponent().getPackageName();
        if (packageName == null) {
            Toast.makeText(this, "لم أجد CapCut. ثبّته وسجّل الدخول ثم حاول مجدداً.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent send;
            if (selectedMedia.size() == 1) {
                Uri uri = selectedMedia.get(0);
                send = new Intent(Intent.ACTION_SEND);
                String type = getContentResolver().getType(uri);
                send.setType(type == null ? "*/*" : type);
                send.putExtra(Intent.EXTRA_STREAM, uri);
            } else {
                send = new Intent(Intent.ACTION_SEND_MULTIPLE);
                send.setType("*/*");
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(selectedMedia));
            }
            send.setPackage(packageName);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipData clip = ClipData.newUri(getContentResolver(), "MAKERR media", selectedMedia.get(0));
            for (int i = 1; i < selectedMedia.size(); i++) clip.addItem(new ClipData.Item(selectedMedia.get(i)));
            send.setClipData(clip);
            if (currentPlan != null) send.putExtra(Intent.EXTRA_TEXT, currentPlan.toReadableText());
            getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                    .putBoolean("running", true).putString("phase", "CAPCUT_IMPORT_HANDOFF")
                    .putString("status", "تم إرسال الوسائط إلى CapCut؛ بانتظار تأكيد استقبالها")
                    .putInt("media_count", selectedMedia.size()).apply();
            startActivity(send);
            Toast.makeText(this, "أرسل MAKERR " + selectedMedia.size() + " ملفاً إلى CapCut. أكمل الاستيراد إذا طلب التطبيق ذلك.", Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                    .putString("status", "تعذر إرسال الملفات إلى CapCut: " + ex.getMessage()).apply();
            Toast.makeText(this, "تعذر إرسال الملفات: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void shareProject() {
        if (currentPlan == null) {
            Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (selectedMedia.isEmpty()) {
            Intent textIntent = new Intent(Intent.ACTION_SEND);
            textIntent.setType("text/plain");
            textIntent.putExtra(Intent.EXTRA_TEXT, currentPlan.toReadableText());
            startActivity(Intent.createChooser(textIntent, "مشاركة خطة MAKERR"));
            return;
        }
        try {
            String commonType = null;
            boolean sameFamily = true;
            for (Uri uri : selectedMedia) {
                String type = getContentResolver().getType(uri);
                if (type == null) type = "*/*";
                String family = type.contains("/") ? type.substring(0, type.indexOf('/')) : type;
                if (commonType == null) commonType = family;
                else if (!commonType.equals(family)) sameFamily = false;
            }
            if (!sameFamily) {
                Toast.makeText(this, "حدد الصور وحدها أو الفيديوهات وحدها عند المشاركة؛ بعض تطبيقات المونتاج لا تقبل أنواعاً مختلطة.", Toast.LENGTH_LONG).show();
                return;
            }
            String mime = commonType == null ? "*/*" : commonType + "/*";
            Intent share;
            if (selectedMedia.size() == 1) {
                Uri uri = selectedMedia.get(0);
                share = new Intent(Intent.ACTION_SEND);
                String exact = getContentResolver().getType(uri);
                share.setType(exact == null ? mime : exact);
                share.putExtra(Intent.EXTRA_STREAM, uri);
            } else {
                share = new Intent(Intent.ACTION_SEND_MULTIPLE);
                share.setType(mime);
                share.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(selectedMedia));
            }
            share.putExtra(Intent.EXTRA_TEXT, currentPlan.toReadableText());
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "اختر تطبيق المونتاج"));
        } catch (Exception ex) {
            Toast.makeText(this, "تعذرت مشاركة الملفات: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void launchGeminiTest() {
        if (!isAccessibilityServiceEnabled(GeminiAutomationService.class)) {
            showServiceRequired("Gemini");
            return;
        }
        String request = promptInput.getText().toString().trim();
        if (request.isEmpty()) request = "أجب بالعربية: اقترح فكرة فيديو قصيرة من ثلاثة مشاهد.";
        getSharedPreferences("gemini_bridge", MODE_PRIVATE).edit()
                .putString("pending_request", request).putString("state", "starting").putString("response", "")
                .putLong("request_token", System.currentTimeMillis()).apply();
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
        if (launch == null) {
            Toast.makeText(this, "لم يتم العثور على تطبيق Gemini. ثبّته أولاً.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivity(launch);
            status.setText("تم فتح Gemini. قد يحتاج إدخال الطلب أو الإرسال يدوياً حسب إصدار التطبيق.");
        } catch (Exception ex) {
            Toast.makeText(this, "تعذر فتح Gemini: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshGeminiResult() {
        if (status == null) return;
        String state = getSharedPreferences("gemini_bridge", MODE_PRIVATE).getString("state", "idle");
        String response = getSharedPreferences("gemini_bridge", MODE_PRIVATE).getString("response", "");
        if ("response_candidate".equals(state) && response.length() > 0) {
            if (geminiOutput != null) geminiOutput.setText("رد Gemini للمراجعة — جاهز\n\n" + response);
            status.setText("اكتمل رد Gemini واستقر. راجع الخطة ثم تابع إلى Canva.");
        } else {
            String message;
            if ("starting".equals(state)) message = "جاري تجهيز طلب Gemini.";
            else if ("request_inserted".equals(state)) message = "تم إدخال الطلب في Gemini؛ بانتظار الإرسال.";
            else if ("request_sent_waiting_response".equals(state)) message = "تم إرسال الطلب إلى Gemini؛ أنتظر اكتمال الرد.";
            else if ("opened_waiting_input".equals(state)) message = "Gemini مفتوح؛ أبحث عن خانة كتابة الطلب.";
            else if ("input_not_accessible".equals(state)) message = "لم أستطع الوصول إلى خانة الكتابة. أرسل الطلب يدوياً في Gemini.";
            else if ("response_timeout".equals(state)) message = "انتهت مهلة انتظار رد Gemini. تحقق من الاتصال ثم أعد المحاولة.";
            else message = "حالة Gemini: " + state;
            if (geminiOutput != null && !"response_candidate".equals(state)) geminiOutput.setText(message);
            status.setText(message);
        }
    }

 
    private void showAccessibilitySetup() {
        String message = "لتشغيل مساعدات التطبيقات على Android 10:\n\n"
                + "1) افتح خدمات إمكانية الوصول المثبتة.\n"
                + "2) فعّل خدمات MAKERR التي تريد استخدامها واحدةً واحدةً:\n"
                + "• مساعد Canva من MAKERR\n"
                + "• مساعد CapCut من MAKERR\n"
                + "• مساعد Gemini من MAKERR\n"
                + "• مراقب Alight Motion من MAKERR\n\n"
                + "3) وافق على رسالة النظام لكل خدمة، ثم ارجع إلى MAKERR.\n\n"
                + "هذه الصلاحية تسمح للخدمة بقراءة عناصر الواجهة الظاهرة للتطبيق المحدد والتفاعل معها. لا تمنحها إلا إذا كنت تريد هذه الوظيفة. لا يستطيع MAKERR تفعيلها نيابةً عنك.";
        new AlertDialog.Builder(this)
                .setTitle("تفعيل خدمات المساعد")
                .setMessage(message)
                .setPositiveButton("فتح إعدادات إمكانية الوصول", (dialog, which) -> {
                    try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (Exception ex) { Toast.makeText(this, "افتح الإعدادات ثم إمكانية الوصول يدوياً.", Toast.LENGTH_LONG).show(); }
                })
                .setNegativeButton("لاحقاً", null)
                .show();
    }

    private void showServiceRequired(String serviceName) {
        new AlertDialog.Builder(this)
                .setTitle("يلزم تفعيل خدمة " + serviceName)
                .setMessage("لم يتم تفعيل خدمة MAKERR الخاصة بـ" + serviceName + " بعد. افتح إعدادات إمكانية الوصول وفعّل الخدمة، ثم ارجع واضغط الزر مرة أخرى.")
                .setPositiveButton("فتح الإعدادات", (dialog, which) ->
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private boolean isAccessibilityServiceEnabled(Class<?> serviceClass) {
        AccessibilityManager manager = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (manager == null) return false;
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (info.getResolveInfo() == null || info.getResolveInfo().serviceInfo == null) continue;
            ComponentName enabled = new ComponentName(
                    info.getResolveInfo().serviceInfo.packageName,
                    info.getResolveInfo().serviceInfo.name);
            ComponentName expected = new ComponentName(this, serviceClass);
            if (expected.equals(enabled)) return true;
        }
        return false;
    }

    private void refreshAccessibilityStatus() {
        if (accessibilityStatus == null) return;
        StringBuilder value = new StringBuilder("حالة خدمات MAKERR:\n");
        value.append(isAccessibilityServiceEnabled(CanvaAutomationService.class) ? "✓" : "○")
                .append(" Canva  •  ");
        value.append(isAccessibilityServiceEnabled(CapCutAutomationService.class) ? "✓" : "○")
                .append(" CapCut  •  ");
        value.append(isAccessibilityServiceEnabled(GeminiAutomationService.class) ? "✓" : "○")
                .append(" Gemini  •  ");
        value.append(isAccessibilityServiceEnabled(AlightMotionAutomationService.class) ? "✓" : "○")
                .append(" Alight Motion");
        accessibilityStatus.setText(value.toString());
    }

    private void startProductionAssistant() {
        if (!isAccessibilityServiceEnabled(GeminiAutomationService.class)) {
            showServiceRequired("Gemini");
            return;
        }
        if (!isAccessibilityServiceEnabled(CanvaAutomationService.class)) {
            showServiceRequired("Canva");
            return;
        }
        String idea = promptInput == null ? "" : promptInput.getText().toString().trim();
        if (idea.isEmpty()) {
            Toast.makeText(this, "اكتب فكرة الفيديو أولاً.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
        if (launch == null) {
            Toast.makeText(this, "لم يتم العثور على تطبيق Gemini. ثبّته وسجّل الدخول أولاً.", Toast.LENGTH_LONG).show();
            return;
        }
        long requestToken = System.currentTimeMillis();
        String aiRequest = "أنت مخطط إنتاج فيديو محترف. حلّل فكرة الفيديو التالية واكتب بالعربية خطة عملية مختصرة. "
                + "ابدأ أول سطر حرفياً بهذا المعرّف: MAKERR_RESULT_ID:" + requestToken + " ثم في السطر التالي اكتب CANVA_SEARCH: متبوعاً بعبارة بحث قصيرة مناسبة لقوالب Canva. "
                + "بعده اكتب 4 إلى 6 مشاهد، ولكل مشهد: وصف بصري واقعي، نص الشاشة، التعليق الصوتي، والمؤثر الصوتي. "
                + "اقترح أسلوباً بصرياً ومقاس الفيديو. لا تدّع أنك أنشأت أو حمّلت ملفات. الفكرة: " + idea;
        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                .putString("original_prompt", idea).putString("phase", "GEMINI_ANALYSIS")
                .putBoolean("running", true).putString("status", "إرسال الفكرة إلى Gemini لتحليلها").apply();
        getSharedPreferences("gemini_bridge", MODE_PRIVATE).edit()
                .putString("pending_request", aiRequest).putString("state", "starting")
                .putString("response", "").putLong("request_token", requestToken).apply();
        try {
            startActivity(launch);
            if (status != null) status.setText("تم فتح Gemini؛ انتظر تحضير الخطة ثم ارجع إلى MAKERR.");
            Toast.makeText(this, "يرسل MAKERR فكرتك إلى Gemini. بعد ظهور الرد ارجع واضغط متابعة Canva.", Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            getSharedPreferences("makerr_automation", MODE_PRIVATE).edit().putBoolean("running", false).apply();
            Toast.makeText(this, "تعذر فتح Gemini: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void startCanvaAfterAiReview() {
        String aiState = getSharedPreferences("gemini_bridge", MODE_PRIVATE).getString("state", "idle");
        String aiResponse = getSharedPreferences("gemini_bridge", MODE_PRIVATE).getString("response", "");
        if (!"response_candidate".equals(aiState) || aiResponse.trim().length() < 40) {
            Toast.makeText(this, "لم يكتمل رد Gemini بعد. ارجع إلى Gemini وانتظر انتهاء الإجابة، ثم عد إلى MAKERR.", Toast.LENGTH_LONG).show();
            return;
        }
        long expectedToken = getSharedPreferences("gemini_bridge", MODE_PRIVATE).getLong("request_token", 0L);
        if (!aiResponse.contains("MAKERR_RESULT_ID:" + expectedToken)) {
            Toast.makeText(this, "الرد لا يحمل معرّف الطلب الحالي؛ تجاهلت الرد حتى لا أستخدم نتيجة قديمة.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!aiResponse.toUpperCase().contains("CANVA_SEARCH:")) {
            Toast.makeText(this, "وصل رد Gemini لكن عبارة CANVA_SEARCH غير موجودة. أعد طلب التحليل قبل الانتقال إلى Canva.", Toast.LENGTH_LONG).show();
            return;
        }
        String original = getSharedPreferences("makerr_automation", MODE_PRIVATE)
                .getString("original_prompt", promptInput == null ? "" : promptInput.getText().toString().trim());
        String search = original;
        for (String line : aiResponse.split("\\r?\\n")) {
            String trimmed = line.trim();
            int marker = trimmed.toUpperCase().indexOf("CANVA_SEARCH:");
            if (marker >= 0) {
                String candidate = trimmed.substring(marker + "CANVA_SEARCH:".length()).trim();
                if (!candidate.isEmpty()) search = candidate;
                break;
            }
        }
        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                .putString("prompt", search).putString("phase", "CANVA_TEMPLATES")
                .putBoolean("running", true).putString("status", "تمت مراجعة رد Gemini؛ جاري فتح Canva بعبارة البحث المقترحة").apply();
        if (promptInput != null) promptInput.setText(original);
        openCanvaTemplates();
        if (status != null) status.setText("خطة Gemini جاهزة للمراجعة؛ بدأ البحث في Canva.");
        Toast.makeText(this, "تم استخدام عبارة البحث المقترحة من Gemini. اختر القالب المناسب بنفسك.", Toast.LENGTH_LONG).show();
    }

    private void startCapCutAutomation() {
        if (!isAccessibilityServiceEnabled(CapCutAutomationService.class)) {
            showServiceRequired("CapCut");
            return;
        }
        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                .putBoolean("running", true).putString("phase", "CAPCUT_NEW_PROJECT")
                .putString("status", "جاري فتح مشروع جديد في CapCut").apply();
        openCapCut();
        if (status != null) status.setText("بدأت مرحلة CapCut");
        Toast.makeText(this, "اترك CapCut مفتوحاً. سيفتح MAKERR مشروعاً جديداً إذا تعرّف على زر إنشاء المشروع.", Toast.LENGTH_LONG).show();
    }

    private void stopProductionAssistant() {
        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                .putBoolean("running", false).putString("phase", "STOPPED")
                .putString("status", "أوقف المستخدم الأتمتة").apply();
        Toast.makeText(this, "تم إيقاف الأتمتة.", Toast.LENGTH_SHORT).show();
        if (status != null) status.setText("الأتمتة متوقفة");
    }

    private void openCanvaTemplates() {
        Intent app = getPackageManager().getLaunchIntentForPackage("com.canva.editor");
        try {
            if (app != null) startActivity(app);
            else startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.canva.com/templates/")));
        } catch (Exception ex) {
            Toast.makeText(this, "تعذر فتح Canva: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openCapCut() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.lemon.lvoverseas");
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage("com.lemon.lvoverseas.huawei");
        if (launch == null) Toast.makeText(this, "ثبّت CapCut أولاً.", Toast.LENGTH_LONG).show();
        else try { startActivity(launch); } catch (Exception ex) { Toast.makeText(this, "تعذر فتح CapCut.", Toast.LENGTH_SHORT).show(); }
    }

    private void openAlightMotion() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.alightcreative.motion");
        if (launch == null) Toast.makeText(this, "ثبّت Alight Motion أولاً.", Toast.LENGTH_LONG).show();
        else try { startActivity(launch); } catch (Exception ex) { Toast.makeText(this, "تعذر فتح Alight Motion.", Toast.LENGTH_SHORT).show(); }
    }

    private void copyPlan() {
        if (currentPlan == null) {
            Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("MAKERR plan", currentPlan.toReadableText()));
        Toast.makeText(this, "تم نسخ الخطة", Toast.LENGTH_SHORT).show();
    }

    private void updateStatus() {
        if (status != null) status.setText("جاهز • إعداد المشاهد والملفات يتم محلياً على الهاتف");
    }

    private void addSection(LinearLayout parent, String label) {
        TextView heading = text(label, 18, 0xFF202842, true);
        heading.setPadding(dp(2), dp(20), dp(2), dp(9));
        parent.addView(heading, matchWrap());
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(14), dp(14), dp(14));
        box.setBackground(rounded(0xFFFFFFFF, 0xFFE4E7EF, dp(18)));
        return box;
    }

    private void addDivider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(0xFFE9EBF2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(9); lp.bottomMargin = dp(9);
        parent.addView(line, lp);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setGravity(Gravity.RIGHT);
        return t;
    }

    private Button actionButton(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(rounded(color, color, dp(14)));
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.topMargin = dp(8);
        return lp;
    }

    private GradientDrawable rounded(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        d.setStroke(dp(1), stroke);
        return d;
    }

    private GradientDrawable gradient(int start, int end, int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
        d.setCornerRadius(radius);
        return d;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
