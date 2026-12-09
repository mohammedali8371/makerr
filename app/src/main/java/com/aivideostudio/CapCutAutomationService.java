package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

/**
 * Guided CapCut integration. It detects known screens and pauses at user
 * confirmation points; it never taps import, export, subscription or publish.
 */
public class CapCutAutomationService extends AccessibilityService {
    private static final String TAG = "MAKERR_CAPCUT";
    private long lastActionAt;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null
                || !event.getPackageName().toString().contains("lemon")) return;

        SharedPreferences prefs = getSharedPreferences("makerr_automation", MODE_PRIVATE);
        if (!prefs.getBoolean("running", false)) return;

        String phase = prefs.getString("phase", "");
        if ("CAPCUT_IMPORT_HANDOFF".equals(phase)
                || "CAPCUT_IMPORT_OPENED".equals(phase)
                || "CAPCUT_IMPORT_REVIEW_REQUIRED".equals(phase)
                || "CAPCUT_EDITOR_READY".equals(phase)
                || "CAPCUT_PICK_MEDIA".equals(phase)
                || "CAPCUT_TEXT_STEP".equals(phase)
                || "CAPCUT_AUDIO_STEP".equals(phase)
                || "CAPCUT_EXPORT_REVIEW".equals(phase)
                || "CAPCUT_PAUSED_LOGIN".equals(phase)
                || "CAPCUT_PAUSED_PAYWALL".equals(phase)
                || "CAPCUT_SCREEN_UNRECOGNIZED".equals(phase)) {
            inspectImportOrEditorScreen(prefs);
            return;
        }

        if (!"CAPCUT_NEW_PROJECT".equals(phase)) return;
        if (System.currentTimeMillis() - lastActionAt < 900) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            if (containsAny(root, new String[]{"Log in", "Sign in", "تسجيل الدخول", "إنشاء حساب"})) {
                updatePhase(prefs, "CAPCUT_PAUSED_LOGIN",
                        "CapCut يطلب تسجيل الدخول؛ أكمل ذلك بنفسك ثم أعد المحاولة");
                return;
            }
            String[] labels = {"New project", "New video", "مشروع جديد", "فيديو جديد", "Create new"};
            for (String label : labels) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                    if (node == null || !node.isVisibleToUser() || !node.isEnabled()) continue;
                    AccessibilityNodeInfo target = node;
                    if (!target.isClickable() && target.getParent() != null) target = target.getParent();
                    if (target.isClickable() && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        lastActionAt = System.currentTimeMillis();
                        updatePhase(prefs, "CAPCUT_PICK_MEDIA",
                                "فتح مشروع CapCut؛ اختر الوسائط التي تريد إدراجها بنفسك (لا يضغط MAKERR زر إضافة).");
                        Toast.makeText(this, "فتح MAKERR مشروعاً جديداً في CapCut. اختر الوسائط.", Toast.LENGTH_LONG).show();
                        return;
                    }
                }
            }
        } catch (Exception ex) {
            Log.w(TAG, "CapCut automation step failed", ex);
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
        }
    }

    private void inspectImportOrEditorScreen(SharedPreferences prefs) {
        if (System.currentTimeMillis() - lastActionAt < 700) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            if (containsAny(root, new String[]{"Log in", "Sign in", "تسجيل الدخول", "إنشاء حساب"})) {
                updatePhase(prefs, "CAPCUT_PAUSED_LOGIN",
                        "CapCut يطلب تسجيل الدخول؛ أكمل تسجيل الدخول بنفسك");
                return;
            }
            if (containsAny(root, new String[]{"Subscribe", "Try Pro", "Go Pro", "اشترك", "جرّب Pro", "تجربة مجانية"})) {
                updatePhase(prefs, "CAPCUT_PAUSED_PAYWALL",
                        "ظهرت شاشة اشتراك أو Pro؛ لم يتم تجاوزها، أكمل أو أغلقها بنفسك");
                return;
            }

            boolean importAction = containsAny(root, new String[]{
                    "Add to project", "Add to timeline", "Add", "إضافة إلى المشروع",
                    "إضافة للمشروع", "إضافة", "Next", "التالي", "Import", "استيراد"
            });
            boolean editor = containsAny(root, new String[]{
                    "Export", "تصدير", "Timeline", "التسلسل الزمني", "Edit", "تحرير", "Split", "قص"
            });
            boolean textUi = containsAny(root, new String[]{"Text", "نص", "Add text", "إضافة نص", "Text template"});
            boolean audioUi = containsAny(root, new String[]{"Audio", "صوت", "Add audio", "إضافة صوت", "Sound", "موسيقى", "Extracted"});

            if (containsAny(root, new String[]{"Export", "تصدير", "1080p", "720p"})) {
                updatePhase(prefs, "CAPCUT_EXPORT_REVIEW",
                        "تم اكتشاف شاشة/خيار التصدير. لا تقم بالتصدير إلا بعد المراجعة اليدوية.");
            } else if (editor && textUi) {
                updatePhase(prefs, "CAPCUT_TEXT_STEP",
                        "تم اكتشاف شاشة التحرير/النص. أضف النصوص يدويًا حسب خطة المشاهد (MAKERR لا يضغط أزرار التعديل تلقائيًا).");
            } else if (editor && audioUi) {
                updatePhase(prefs, "CAPCUT_AUDIO_STEP",
                        "تم اكتشاف شاشة التحرير/الصوت. أضف الصوت/الموسيقى يدويًا ثم راجع التزامن.");
            } else if (editor) {
                updatePhase(prefs, "CAPCUT_EDITOR_READY",
                        "وصل CapCut إلى شاشة التحرير. رتّب المقاطع يدويًا حسب ترتيب المشاهد، ثم أضف النص والصوت.");
            } else if (importAction) {
                updatePhase(prefs, "CAPCUT_IMPORT_REVIEW_REQUIRED",
                        "ظهرت شاشة إضافة/استيراد؛ راجع الملفات المحددة واضغط إضافة بنفسك إذا كانت صحيحة.");
            } else {
                updatePhase(prefs, "CAPCUT_SCREEN_UNRECOGNIZED",
                        "لم أتعرف على شاشة CapCut الحالية؛ أوقفنا أي نقر تلقائي لتجنب اختيار خاطئ.");
            }
        } catch (Exception ex) {
            Log.w(TAG, "Unable to classify CapCut screen", ex);
        } finally {
            root.recycle();
        }
    }

    private boolean containsAny(AccessibilityNodeInfo root, String[] labels) {
        for (String label : labels) {
            for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                if (node != null && node.isVisibleToUser()) return true;
            }
        }
        return false;
    }

    private void updatePhase(SharedPreferences prefs, String phase, String message) {
        if (phase.equals(prefs.getString("phase", ""))) return;
        lastActionAt = System.currentTimeMillis();
        prefs.edit().putString("phase", phase).putString("status", message).apply();
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        Log.i(TAG, phase + ": " + message);
    }

    @Override public void onInterrupt() {
        Log.i(TAG, "CapCut assistant interrupted by Android.");
    }
}