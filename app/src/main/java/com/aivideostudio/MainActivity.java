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
    private static final int PICK_SCENE_MEDIA = 412;
    private String pendingExportText = null;
    private int pendingSceneNumber = -1;
    private EditText promptInput;
    private TextView status, planView, mediaView, geminiOutput, accessibilityStatus, pipelineStatus, canvaStatus, capcutStatus;
    private LinearLayout planContainer;
    private PromptPlanner.Plan currentPlan;
    private ProjectStore.Project project;
    private TtsHelper ttsHelper;
    private boolean restoringDraft = false;
    private final List<Uri> selectedMedia = new ArrayList<>();

    private final BroadcastReceiver geminiReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshGeminiResult(); }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        project = ProjectStore.load(this);
        buildScreen();
        restoreDraft();
        initTts();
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
        if (ttsHelper != null) { try { ttsHelper.shutdown(); } catch (Exception ignored) { } }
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
        refreshPipelineStatus();
        refreshCanvaStatus();
        refreshCapcutStatus();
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

        addSection(content, "حالة خط الإنتاج");
        LinearLayout pipelineCard = card();
        pipelineStatus = text("المرحلة: " + (project == null ? "جاهز" : project.stage.label) + "\n" + (project == null ? "لم يبدأ مشروع بعد." : project.statusMessage), 13, 0xFF334155, false);
        pipelineCard.addView(pipelineStatus, matchWrap());
        Button aiNext = actionButton("🤖 الخطوة التالية (Orchestrator)", 0xFF5B45D6);
        aiNext.setOnClickListener(v -> runNextAiStep(false));
        pipelineCard.addView(aiNext, buttonParams());
        Button aiAuto = actionButton("⚡ تشغيل تلقائي حتى نقطة مراجعة", 0xFF18845B);
        aiAuto.setOnClickListener(v -> runNextAiStep(true));
        pipelineCard.addView(aiAuto, buttonParams());
        content.addView(pipelineCard, matchWrap());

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

        addSection(content, "Canva (بحث القوالب + مراجعة المستخدم)");
        LinearLayout canvaCard = card();
        canvaStatus = text("لم تبدأ مرحلة Canva بعد.", 13, 0xFF334155, false);
        canvaCard.addView(canvaStatus, matchWrap());
        Button refreshCanva = actionButton("تحديث حالة Canva", 0xFF5B45D6);
        refreshCanva.setOnClickListener(v -> refreshCanvaStatus());
        canvaCard.addView(refreshCanva, buttonParams());
        Button confirmTemplate = actionButton("✅ أكدت اختيار القالب في Canva", 0xFF18845B);
        confirmTemplate.setOnClickListener(v -> confirmTemplateSelection());
        canvaCard.addView(confirmTemplate, buttonParams());
        content.addView(canvaCard, matchWrap());

        addSection(content, "CapCut (استيراد + دليل خطوات المونتاج)");
        LinearLayout capcutCard = card();
        capcutStatus = text("لم تبدأ مرحلة CapCut بعد.", 13, 0xFF334155, false);
        capcutCard.addView(capcutStatus, matchWrap());
        Button refreshCapcut = actionButton("تحديث حالة CapCut", 0xFF2866A8);
        refreshCapcut.setOnClickListener(v -> refreshCapcutStatus());
        capcutCard.addView(refreshCapcut, buttonParams());
        Button copyCapcutGuide = actionButton("نسخ دليل مونتاج CapCut", 0xFF27345B);
        copyCapcutGuide.setOnClickListener(v -> copyCapcutGuide());
        capcutCard.addView(copyCapcutGuide, buttonParams());
        content.addView(capcutCard, matchWrap());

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

        addSection(content, "الصوت والمعاينة المحلية");
        Button ttsPreview = actionButton("معاينة التعليق الصوتي (TTS محلي)", 0xFF0F766E);
        ttsPreview.setOnClickListener(v -> previewVoiceover());
        content.addView(ttsPreview, buttonParams());
        Button stopTts = actionButton("إيقاف الصوت", 0xFF9B3345);
        stopTts.setOnClickListener(v -> { if (ttsHelper != null) ttsHelper.stop(); });
        content.addView(stopTts, buttonParams());

        addSection(content, "إدارة المشروع");
        Button saveBtn = actionButton("حفظ المشروع محلياً", 0xFF27345B);
        saveBtn.setOnClickListener(v -> { syncProjectFromUi(); ProjectStore.save(MainActivity.this, project); Toast.makeText(MainActivity.this, "تم حفظ المشروع محلياً", Toast.LENGTH_SHORT).show(); refreshPipelineStatus(); });
        content.addView(saveBtn, buttonParams());
        Button newBtn = actionButton("مشروع جديد (مسح الحالة المحلية)", 0xFF6B7280);
        newBtn.setOnClickListener(v -> confirmNewProject());
        content.addView(newBtn, buttonParams());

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

    private void initTts() {
        try {
            ttsHelper = new TtsHelper(this, new TtsHelper.Callback() {
                @Override public void onReady(boolean ok) {
                    if (status != null && !ok) status.setText("محرك TTS غير جاهز على الجهاز (يمكن تثبيت بيانات اللغة).");
                }
                @Override public void onDone() { runOnUiThread(() -> { if (status != null) status.setText("انتهت معاينة الصوت."); }); }
                @Override public void onError(String message) { runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show()); }
            });
        } catch (Exception ignored) { }
    }

    private void refreshPipelineStatus() {
        if (pipelineStatus == null) return;
        if (project == null) project = ProjectStore.load(this);
        StringBuilder sb = new StringBuilder();
        sb.append("المرحلة: ").append(project.stage.label).append("\n");
        sb.append(project.statusMessage == null ? "" : project.statusMessage);
        if (project.lastError != null && !project.lastError.trim().isEmpty()) {
            sb.append("\nخطأ أخير: ").append(project.lastError);
        }
        sb.append("\nمشاهد: ").append(project.scenes.size()).append(" | وسائط: ").append(selectedMedia.size());
        pipelineStatus.setText(sb.toString());
        refreshCanvaStatus();
        refreshCapcutStatus();
    }

    private void refreshCapcutStatus() {
        if (capcutStatus == null) return;
        if (project == null) project = ProjectStore.load(this);
        android.content.SharedPreferences ap = getSharedPreferences("makerr_automation", MODE_PRIVATE);
        String phase = ap.getString("phase", "");
        String st = ap.getString("status", "");
        StringBuilder sb = new StringBuilder();
        sb.append("مرحلة CapCut: ").append(phase == null || phase.isEmpty() ? "(لا يوجد)" : phase).append("\n");
        sb.append("الحالة: ").append(st == null || st.isEmpty() ? "(لا يوجد)" : st).append("\n\n");
        sb.append("دليل سريع (يدوي/مساعد):\n");
        sb.append("1) استورد الوسائط بالترتيب.\n");
        sb.append("2) رتّب المقاطع حسب المشاهد.\n");
        sb.append("3) أضف النص لكل مشهد.\n");
        sb.append("4) أضف التعليق الصوتي/الموسيقى.\n");
        sb.append("5) راجع ثم صدّر بموافقتك.");
        capcutStatus.setText(sb.toString());
    }

    private String buildCapcutGuide() {
        if (project == null) project = ProjectStore.load(this);
        StringBuilder sb = new StringBuilder();
        sb.append("MAKERR - CapCut Checklist\n");
        sb.append("Project: ").append(project.prompt).append("\n");
        sb.append("Format: ").append(project.format).append(" | Duration: ").append(project.durationSeconds).append("s\n\n");
        sb.append("خطوات:\n");
        sb.append("1) افتح مشروع جديد في CapCut.\n");
        sb.append("2) استورد الملفات بالترتيب التالي.\n");
        sb.append("3) رتّب المشاهد على الـTimeline حسب التوقيت.\n");
        sb.append("4) أضف النص/الترجمة والصوت لكل مشهد.\n");
        sb.append("5) راجع المعاينة ثم صدّر يدويًا بعد الموافقة.\n\n");
        for (ProjectStore.SceneItem sc : project.scenes) {
            sb.append("Scene ").append(sc.number).append(" (").append(sc.startSeconds).append("-").append(sc.endSeconds).append("s)\n");
            sb.append("- Visual: ").append(sc.visual).append("\n");
            sb.append("- On-screen text: ").append(sc.text).append("\n");
            sb.append("- Voiceover: ").append(sc.audio).append("\n");
            sb.append("- Asset: ").append(sc.assetUri == null || sc.assetUri.isEmpty() ? "(missing)" : sc.assetUri).append("\n\n");
        }
        sb.append("ملاحظة: MAKERR لا يضغط تصدير/اشتراك/شراء تلقائيًا.\n");
        return sb.toString();
    }

    private void copyCapcutGuide() {
        String guide = buildCapcutGuide();
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("MAKERR CapCut guide", guide));
        Toast.makeText(this, "تم نسخ دليل CapCut", Toast.LENGTH_SHORT).show();
    }

    private void refreshCanvaStatus() {
        if (canvaStatus == null) return;
        if (project == null) project = ProjectStore.load(this);
        android.content.SharedPreferences ap = getSharedPreferences("makerr_automation", MODE_PRIVATE);
        String phase = ap.getString("phase", "");
        String st = ap.getString("status", "");
        String search = project.canvaSearch;
        if (search == null || search.trim().isEmpty()) search = ap.getString("prompt", "");
        StringBuilder sb = new StringBuilder();
        sb.append("عبارة البحث: ").append((search == null || search.isEmpty()) ? "(غير محددة)" : search).append("\n");
        sb.append("مرحلة Canva: ").append(phase == null || phase.isEmpty() ? "(لا يوجد)" : phase).append("\n");
        sb.append("الحالة: ").append(st == null || st.isEmpty() ? "(لا يوجد)" : st);
        if (project.canvaTemplateNote != null && !project.canvaTemplateNote.trim().isEmpty()) {
            sb.append("\nملاحظة القالب: ").append(project.canvaTemplateNote);
        }
        sb.append("\n\nملاحظة: اختيار القالب يتم يدويًا داخل Canva. بعد اختيارك، اضغط زر التأكيد.");
        canvaStatus.setText(sb.toString());

        // reflect in project
        if (phase != null && phase.contains("CANVA") && "CANVA_TEMPLATE_SELECTION_REQUIRED".equals(phase)) {
            project.stage = ProjectStore.Stage.TEMPLATE_REVIEW;
            project.statusMessage = "نتائج Canva جاهزة للمراجعة؛ اختر القالب يدويًا ثم أكّد.";
            ProjectStore.save(this, project);
        }
    }

    private void confirmTemplateSelection() {
        if (project == null) project = new ProjectStore.Project();
        String phase = getSharedPreferences("makerr_automation", MODE_PRIVATE).getString("phase", "");
        project.canvaTemplateStatus = "selected";
        project.canvaTemplateNote = "تم تأكيد اختيار القالب يدويًا بواسطة المستخدم" + (phase.isEmpty() ? "" : " (آخر مرحلة: " + phase + ")");
        project.stage = ProjectStore.Stage.TEMPLATE_REVIEW;
        project.statusMessage = "تم تأكيد اختيار القالب يدويًا. يمكنك تجهيز الوسائط/الصوت ثم الانتقال إلى CapCut.";
        ProjectStore.save(this, project);
        refreshPipelineStatus();
        Toast.makeText(this, "تم حفظ تأكيد اختيار القالب.", Toast.LENGTH_SHORT).show();
    }

    private void syncProjectFromUi() {
        if (project == null) project = new ProjectStore.Project();
        if (promptInput != null) project.prompt = promptInput.getText().toString().trim();
        project.mediaUris.clear();
        for (Uri u : selectedMedia) project.mediaUris.add(u.toString());
        // Syncing the screen must not rebuild scenes: doing so erased media assignments
        // and reset the workflow stage every time the draft was saved.
        if ((project.scenes == null || project.scenes.isEmpty()) && currentPlan != null) {
            ProjectStore.applyPlan(project, currentPlan);
        }
    }

    private void confirmNewProject() {
        new AlertDialog.Builder(this)
                .setTitle("مشروع جديد")
                .setMessage("سيتم مسح حالة المشروع المحلية الحالية (الخطة/الحالة). ملفاتك على الجهاز لن تُحذف.")
                .setPositiveButton("مسح", (d, w) -> {
                    ProjectStore.clear(this);
                    project = new ProjectStore.Project();
                    currentPlan = null;
                    selectedMedia.clear();
                    if (promptInput != null) promptInput.setText("");
                    if (planContainer != null) {
                        planContainer.removeAllViews();
                        planView = text("تم إنشاء مشروع جديد. اكتب فكرة ثم اضغط إنشاء خطة المشاهد.", 14, 0xFF566176, false);
                        planContainer.addView(planView, matchWrap());
                    }
                    if (geminiOutput != null) geminiOutput.setText("لم يصل رد من Gemini بعد.");
                    refreshMediaLabel();
                    refreshPipelineStatus();
                    Toast.makeText(this, "تم إنشاء مشروع جديد", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private String getSceneAssetUri(int sceneNumber) {
        if (project == null) project = ProjectStore.load(this);
        for (ProjectStore.SceneItem it : project.scenes) {
            if (it.number == sceneNumber && it.assetUri != null) return it.assetUri;
        }
        return "";
    }

    private void pickMediaForScene(int sceneNumber) {
        pendingSceneNumber = sceneNumber;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_SCENE_MEDIA);
    }

    private void assignMediaToScene(int sceneNumber, Uri uri) {
        if (project == null) project = ProjectStore.load(this);
        if (currentPlan != null && (project.scenes.isEmpty())) {
            ProjectStore.applyPlan(project, currentPlan);
        }
        boolean found = false;
        for (ProjectStore.SceneItem it : project.scenes) {
            if (it.number == sceneNumber) {
                it.assetUri = uri.toString();
                it.assetStatus = "ready";
                found = true;
                break;
            }
        }
        if (!found && currentPlan != null) {
            // rebuild scenes from plan then assign
            ProjectStore.applyPlan(project, currentPlan);
            for (ProjectStore.SceneItem it : project.scenes) {
                if (it.number == sceneNumber) {
                    it.assetUri = uri.toString();
                    it.assetStatus = "ready";
                    break;
                }
            }
        }
        if (!selectedMedia.contains(uri)) selectedMedia.add(uri);
        project.stage = ProjectStore.Stage.ASSET_REVIEW;
        project.statusMessage = "تم ربط وسائط بالمشهد " + sceneNumber + " (مراجعة مطلوبة).";
        ProjectStore.save(this, project);
        saveDraft();
        refreshMediaLabel();
        if (currentPlan != null) renderPlan(currentPlan);
        refreshPipelineStatus();
        Toast.makeText(this, "تم ربط الوسائط بالمشهد " + sceneNumber, Toast.LENGTH_SHORT).show();
    }

    private void previewSceneVoice(int sceneNumber) {
        if (currentPlan == null) { Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show(); return; }
        if (ttsHelper == null) { Toast.makeText(this, "محرك النطق غير متاح.", Toast.LENGTH_SHORT).show(); return; }
        for (PromptPlanner.Scene sc : currentPlan.scenes) {
            if (sc.number == sceneNumber) {
                String textToSpeak = (sc.text == null || sc.text.trim().isEmpty()) ? sc.title : sc.text;
                ttsHelper.speak(textToSpeak, currentPlan.language);
                Toast.makeText(this, "نطق المشهد " + sceneNumber, Toast.LENGTH_SHORT).show();
                return;
            }
        }
    }

    private void previewVoiceover() {
        if (currentPlan == null) {
            Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (ttsHelper == null) {
            Toast.makeText(this, "محرك النطق غير متاح.", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (PromptPlanner.Scene sc : currentPlan.scenes) {
            if (sc.text != null && !sc.text.trim().isEmpty()) {
                sb.append(sc.text.trim()).append(". ");
            }
        }
        String textToSpeak = sb.toString().trim();
        if (textToSpeak.isEmpty()) textToSpeak = currentPlan.originalPrompt;
        project.stage = ProjectStore.Stage.VOICE_GENERATION;
        project.statusMessage = "معاينة التعليق الصوتي محلياً (TTS)";
        ProjectStore.save(this, project);
        refreshPipelineStatus();
        ttsHelper.speak(textToSpeak, currentPlan.language);
        Toast.makeText(this, "بدأت معاينة الصوت المحلية", Toast.LENGTH_SHORT).show();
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
            if (project == null) project = new ProjectStore.Project();
            ProjectStore.applyPlan(project, currentPlan);
            project.statusMessage = "تم إنشاء السيناريو وخطة المشاهد محلياً";
            project.lastError = "";
            saveDraft();
            ProjectStore.save(this, project);
            renderPlan(currentPlan);
            refreshPipelineStatus();
            Toast.makeText(this, "تم إنشاء خطة المشاهد على هاتفك", Toast.LENGTH_SHORT).show();
        } catch (IllegalArgumentException ex) {
            if (project != null) { project.stage = ProjectStore.Stage.FAILED; project.lastError = ex.getMessage(); ProjectStore.save(this, project); refreshPipelineStatus(); }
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
            final int sceneNumber = scene.number;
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

            String asset = getSceneAssetUri(sceneNumber);
            sceneCard.addView(text("الوسائط المرتبطة: " + (asset.isEmpty() ? "لا يوجد (بحاجة لاستيراد/توليد خارجي)" : asset), 11, asset.isEmpty() ? 0xFF9B3345 : 0xFF166534, false), matchWrap());

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button pickBtn = actionButton("ربط وسائط", 0xFF27345B);
            pickBtn.setTextSize(11);
            pickBtn.setOnClickListener(v -> pickMediaForScene(sceneNumber));
            LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, dp(42), 1);
            bp1.rightMargin = dp(6);
            row.addView(pickBtn, bp1);
            Button ttsBtn = actionButton("نطق المشهد", 0xFF0F766E);
            ttsBtn.setTextSize(11);
            ttsBtn.setOnClickListener(v -> previewSceneVoice(sceneNumber));
            LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, dp(42), 1);
            row.addView(ttsBtn, bp2);
            sceneCard.addView(row, matchWrap());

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
            refreshPipelineStatus();
        } else if (requestCode == PICK_SCENE_MEDIA && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null && data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                uri = data.getClipData().getItemAt(0).getUri();
            }
            if (uri != null) {
                try {
                    int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    if ((data.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0 && flags != 0)
                        getContentResolver().takePersistableUriPermission(uri, flags);
                } catch (Exception ignored) { }
                assignMediaToScene(pendingSceneNumber, uri);
            }
            pendingSceneNumber = -1;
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
            if (project == null) project = ProjectStore.load(this);
            // migrate old prefs if needed
            android.content.SharedPreferences old = getSharedPreferences("makerr_project", MODE_PRIVATE);
            String oldPrompt = old.getString("prompt", "");
            if ((project.prompt == null || project.prompt.isEmpty()) && oldPrompt != null && !oldPrompt.isEmpty()) {
                project.prompt = oldPrompt;
            }
            if (project.prompt != null && !project.prompt.isEmpty()) {
                promptInput.setText(project.prompt);
                try {
                    // Restore the saved AI plan when available; never replace persisted scene assets.
                    if (project.geminiResponse != null && !project.geminiResponse.trim().isEmpty()) {
                        currentPlan = PromptPlanner.parseGeminiPlan(project.geminiResponse, project.prompt);
                    } else {
                        currentPlan = PromptPlanner.create(project.prompt);
                    }
                    if (project.scenes == null || project.scenes.isEmpty()) {
                        ProjectStore.applyPlan(project, currentPlan);
                    }
                    renderPlan(currentPlan);
                } catch (Exception ignored) { }
            }
            // media from project
            List<String> mediaSource = project.mediaUris.isEmpty() ? new ArrayList<>(old.getStringSet("media", new HashSet<>())) : project.mediaUris;
            for (String value : mediaSource) {
                try {
                    Uri uri = Uri.parse(value);
                    android.os.ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(uri, "r");
                    if (descriptor != null) {
                        descriptor.close();
                        if (!selectedMedia.contains(uri)) selectedMedia.add(uri);
                    }
                } catch (Exception ignored) { }
            }
            if (project.canvaSearch != null && !project.canvaSearch.isEmpty()) {
                // keep
            }
        } finally {
            restoringDraft = false;
        }
        refreshMediaLabel();
        refreshPipelineStatus();
    }

    private void saveDraft() {
        Set<String> uris = new HashSet<>();
        for (Uri uri : selectedMedia) uris.add(uri.toString());
        getSharedPreferences("makerr_project", MODE_PRIVATE).edit()
                .putString("prompt", promptInput == null ? "" : promptInput.getText().toString())
                .putStringSet("media", uris).apply();
        if (project == null) project = new ProjectStore.Project();
        syncProjectFromUi();
        ProjectStore.save(this, project);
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
        if (project == null) project = ProjectStore.load(this);
        syncProjectFromUi();
        if ((project.scenes == null || project.scenes.isEmpty()) && currentPlan == null) {
            Toast.makeText(this, "أنشئ خطة المشاهد أولاً.", Toast.LENGTH_SHORT).show();
            return;
        }
        createTextDocument("makerr-project-plan.txt", ProjectStore.exportText(project));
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
            if (project == null) project = new ProjectStore.Project();
            project.stage = ProjectStore.Stage.CAPCUT_IMPORT;
            project.statusMessage = "تم إرسال الوسائط إلى CapCut؛ بانتظار تأكيد المستخدم";
            ProjectStore.save(this, project);
            refreshPipelineStatus();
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
        if (project == null) project = ProjectStore.load(this);
        android.content.SharedPreferences gp = getSharedPreferences("gemini_bridge", MODE_PRIVATE);
        String state = gp.getString("state", "idle");
        String response = gp.getString("response", "");
        if ("response_candidate".equals(state) && response.length() > 0) {
            if (geminiOutput != null) geminiOutput.setText("رد Gemini للمراجعة — جاهز\n\n" + response);
            status.setText("اكتمل رد Gemini واستقر. تم تحليل الرد إلى مشاهد داخل MAKERR.");
            boolean isNewGeminiResponse = !response.equals(project.geminiResponse)
                    || project.scenes == null || project.scenes.isEmpty();
            project.geminiResponse = response;
            String search = extractCanvaSearch(response);
            if (search.isEmpty()) search = PromptPlanner.extractCanvaSearch(response);
            if (!search.isEmpty()) project.canvaSearch = search;
            // Accessibility broadcasts and onResume can fire repeatedly for the same answer.
            // Parse it only once so already-linked scene media and later workflow stages survive.
            if (isNewGeminiResponse) {
                try {
                    PromptPlanner.Plan aiPlan = PromptPlanner.parseGeminiPlan(response, project.prompt);
                    if (aiPlan != null && aiPlan.scenes != null && !aiPlan.scenes.isEmpty()) {
                        currentPlan = aiPlan;
                        ProjectStore.applyPlan(project, aiPlan);
                        if (!search.isEmpty()) project.canvaSearch = search;
                        project.stage = ProjectStore.Stage.SCENES_READY;
                        project.statusMessage = "تم تحليل رد Gemini إلى مشاهد قابلة للمراجعة";
                        renderPlan(currentPlan);
                    } else {
                        project.stage = ProjectStore.Stage.SCRIPT_READY;
                        project.statusMessage = "وصل رد Gemini لكن لم يتم استخراج مشاهد تلقائياً (يمكن إنشاء خطة محلية).";
                    }
                } catch (Exception ex) {
                    project.stage = ProjectStore.Stage.SCRIPT_READY;
                    project.statusMessage = "وصل رد Gemini؛ تعذر تحليل المشاهد تلقائياً: " + ex.getMessage();
                    project.lastError = String.valueOf(ex.getMessage());
                }
            }
            ProjectStore.save(this, project);
            refreshPipelineStatus();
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
            if ("request_sent_waiting_response".equals(state) || "request_inserted".equals(state) || "starting".equals(state) || "opened_waiting_input".equals(state)) {
                project.stage = ProjectStore.Stage.ANALYZING;
                project.statusMessage = message;
                ProjectStore.save(this, project);
                refreshPipelineStatus();
            }
        }
    }

    private String extractCanvaSearch(String response) {
        if (response == null) return "";
        for (String line : response.split("\\r?\\n")) {
            String trimmed = line.trim();
            int marker = trimmed.toUpperCase().indexOf("CANVA_SEARCH:");
            if (marker >= 0) {
                return trimmed.substring(marker + "CANVA_SEARCH:".length()).trim();
            }
        }
        return "";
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

    private void runNextAiStep(boolean auto) {
        if (project == null) project = ProjectStore.load(this);
        syncProjectFromUi();
        ProjectStore.save(this, project);

        int guard = 0;
        while (true) {
            guard++;
            if (guard > 4) break;
            boolean geminiOk = isAccessibilityServiceEnabled(GeminiAutomationService.class);
            boolean canvaOk = isAccessibilityServiceEnabled(CanvaAutomationService.class);
            boolean capcutOk = isAccessibilityServiceEnabled(CapCutAutomationService.class);
            AIOrchestrator.Decision d = AIOrchestrator.next(this, project, geminiOk, canvaOk, capcutOk);
            status.setText("Orchestrator: " + d.reason);
            project.statusMessage = d.reason;
            ProjectStore.save(this, project);
            refreshPipelineStatus();

            switch (d.action) {
                case CREATE_LOCAL_PLAN:
                    try {
                        createPlan();
                    } catch (Exception ignored) { }
                    if (!auto) return;
                    // continue loop to next step
                    break;
                case LAUNCH_GEMINI:
                    startProductionAssistant();
                    return; // leaves app / waits for Gemini
                case WAIT_GEMINI:
                    Toast.makeText(this, "بانتظار رد Gemini. ارجع بعد اكتمال الرد.", Toast.LENGTH_LONG).show();
                    return;
                case APPLY_GEMINI_PLAN:
                    applyGeminiPlanToProject();
                    if (!auto) return;
                    break;
                case OPEN_CANVA:
                    startCanvaAfterAiReview();
                    return; // leaves app
                case WAIT_CANVA_SELECTION:
                    Toast.makeText(this, "بانتظار اختيار القالب في Canva ثم تأكيده داخل MAKERR.", Toast.LENGTH_LONG).show();
                    return;
                case PREPARE_MEDIA:
                    project.stage = ProjectStore.Stage.ASSET_PLANNING;
                    project.statusMessage = "جهّز الوسائط: اربط صورة/فيديو لكل مشهد أو استخدم أوصاف الصور.";
                    ProjectStore.save(this, project);
                    refreshPipelineStatus();
                    Toast.makeText(this, "جهّز الوسائط لكل مشهد (زر ربط وسائط).", Toast.LENGTH_LONG).show();
                    return;
                case OPEN_CAPCUT:
                    startCapCutAutomation();
                    return;
                case WAIT_CAPCUT_REVIEW:
                    Toast.makeText(this, "أكمل خطوات CapCut يدويًا ثم راجع المعاينة.", Toast.LENGTH_LONG).show();
                    return;
                case READY_FOR_EXPORT_APPROVAL:
                    project.stage = ProjectStore.Stage.EXPORT_APPROVAL;
                    project.statusMessage = "جاهز للتصدير بعد موافقتك اليدوية.";
                    ProjectStore.save(this, project);
                    refreshPipelineStatus();
                    Toast.makeText(this, "التصدير يتطلب موافقة يدوية داخل CapCut.", Toast.LENGTH_LONG).show();
                    return;
                case DONE:
                    Toast.makeText(this, "المشروع مكتمل.", Toast.LENGTH_SHORT).show();
                    return;
                case BLOCKED:
                default:
                    Toast.makeText(this, d.reason, Toast.LENGTH_LONG).show();
                    return;
            }
            // reload project after action
            project = ProjectStore.load(this);
            syncProjectFromUi();
            if (!auto) return;
        }
    }

    private void applyGeminiPlanToProject() {
        if (project == null) project = ProjectStore.load(this);
        String response = project.geminiResponse;
        if (response == null || response.trim().isEmpty()) {
            response = getSharedPreferences("gemini_bridge", MODE_PRIVATE).getString("response", "");
        }
        if (response == null || response.trim().isEmpty()) {
            Toast.makeText(this, "لا يوجد رد Gemini لتطبيقه.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            PromptPlanner.Plan aiPlan = PromptPlanner.parseGeminiPlan(response, project.prompt);
            currentPlan = aiPlan;
            ProjectStore.applyPlan(project, aiPlan);
            String search = PromptPlanner.extractCanvaSearch(response);
            if (!search.isEmpty()) project.canvaSearch = search;
            project.stage = ProjectStore.Stage.SCENES_READY;
            project.statusMessage = "تم تطبيق رد Gemini وتحويله إلى مشاهد.";
            ProjectStore.save(this, project);
            renderPlan(currentPlan);
            refreshPipelineStatus();
            Toast.makeText(this, "تم تطبيق خطة Gemini داخل MAKERR.", Toast.LENGTH_SHORT).show();
        } catch (Exception ex) {
            project.lastError = String.valueOf(ex.getMessage());
            project.statusMessage = "تعذر تطبيق رد Gemini: " + ex.getMessage();
            ProjectStore.save(this, project);
            refreshPipelineStatus();
            Toast.makeText(this, "تعذر تطبيق رد Gemini: " + ex.getMessage(), Toast.LENGTH_LONG).show();
        }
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
        if (project == null) project = new ProjectStore.Project();
        project.prompt = idea;
        project.stage = ProjectStore.Stage.ANALYZING;
        project.statusMessage = "إرسال الفكرة إلى Gemini لتحليلها";
        project.lastError = "";
        ProjectStore.save(this, project);
        refreshPipelineStatus();
        try {
            startActivity(launch);
            if (status != null) status.setText("تم فتح Gemini؛ انتظر تحضير الخطة ثم ارجع إلى MAKERR.");
            Toast.makeText(this, "يرسل MAKERR فكرتك إلى Gemini. بعد ظهور الرد ارجع واضغط متابعة Canva.", Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            getSharedPreferences("makerr_automation", MODE_PRIVATE).edit().putBoolean("running", false).apply();
            project.stage = ProjectStore.Stage.FAILED;
            project.lastError = "تعذر فتح Gemini: " + ex.getMessage();
            ProjectStore.save(this, project);
            refreshPipelineStatus();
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
        String search = extractCanvaSearch(aiResponse);
        if (search.isEmpty()) search = original;
        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                .putString("prompt", search).putString("phase", "CANVA_TEMPLATES")
                .putBoolean("running", true).putString("status", "تمت مراجعة رد Gemini؛ جاري فتح Canva بعبارة البحث المقترحة").apply();
        if (promptInput != null) promptInput.setText(original);
        if (project == null) project = new ProjectStore.Project();
        project.prompt = original;
        project.geminiResponse = aiResponse;
        project.canvaSearch = search;
        project.stage = ProjectStore.Stage.CANVA_SEARCH;
        project.statusMessage = "فتح Canva بعبارة البحث المقترحة (مراجعة المستخدم مطلوبة)";
        ProjectStore.save(this, project);
        refreshPipelineStatus();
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
        if (project == null) project = new ProjectStore.Project();
        project.stage = ProjectStore.Stage.CAPCUT_IMPORT;
        project.statusMessage = "جاري فتح مشروع جديد في CapCut (مراجعة المستخدم مطلوبة)";
        ProjectStore.save(this, project);
        refreshPipelineStatus();
        openCapCut();
        if (status != null) status.setText("بدأت مرحلة CapCut");
        Toast.makeText(this, "اترك CapCut مفتوحاً. سيفتح MAKERR مشروعاً جديداً إذا تعرّف على زر إنشاء المشروع.", Toast.LENGTH_LONG).show();
    }

    private void stopProductionAssistant() {
        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                .putBoolean("running", false).putString("phase", "STOPPED")
                .putString("status", "أوقف المستخدم الأتمتة").apply();
        if (project == null) project = new ProjectStore.Project();
        project.stage = ProjectStore.Stage.CANCELLED;
        project.statusMessage = "أوقف المستخدم الأتمتة";
        ProjectStore.save(this, project);
        refreshPipelineStatus();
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
        if (launch == null) {
            Toast.makeText(this, "ثبّت Alight Motion أولاً.", Toast.LENGTH_LONG).show();
            return;
        }
        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                .putBoolean("running", true)
                .putString("phase", "ALIGHT_OPEN")
                .putString("status", "تم فتح Alight Motion (مسار اختياري للمؤثرات).")
                .apply();
        if (project == null) project = new ProjectStore.Project();
        project.statusMessage = "مسار Alight Motion اختياري: استيراد/مؤثرات يدويًا.";
        ProjectStore.save(this, project);
        refreshPipelineStatus();
        try { startActivity(launch); } catch (Exception ex) { Toast.makeText(this, "تعذر فتح Alight Motion.", Toast.LENGTH_SHORT).show(); }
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
