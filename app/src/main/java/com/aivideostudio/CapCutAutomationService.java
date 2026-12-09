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
            String[] labels = {"New project", "New video", "مشروع جديد", "فيديو جديد"};
            for (String label : labels) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                    if (node == null || !node.isVisibleToUser() || !node.isEnabled()) continue;
                    AccessibilityNodeInfo target = node;
                    if (!target.isClickable() && target.getParent() != null) target = target.getParent();
                    if (target.isClickable() && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        lastActionAt = System.currentTimeMillis();
                        updatePhase(prefs, "CAPCUT_PICK_MEDIA",
                                "فتح مشروع CapCut؛ اختر الوسائط التي تريد إدراجها بنفسك");
                        Toast.makeText(this, "فتح MAKERR مشروعاً جديداً في CapCut. اختر الوسائط.", Toast.LENGTH_LONG).show();
                        return;
                    }
                }
            }
        } catch (Exception ex) {
            Log.w(TAG, "CapCut automation step failed", ex);
        } finally {
            root.recycle();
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
                    "إضافة للمشروع", "إضافة", "Next", "التالي"
            });
            boolean editor = containsAny(root, new String[]{
                    "Export", "تصدير", "Timeline", "التسلسل الزمني", "Add audio", "إضافة صوت"
            });

            if (editor) {
                updatePhase(prefs, "CAPCUT_EDITOR_READY",
                        "وصل CapCut إلى شاشة التحرير؛ تمت ملاحظة واجهة المحرر. لم تتم إضافة أو تعديل أي عنصر تلقائياً");
            } else if (importAction) {
                updatePhase(prefs, "CAPCUT_IMPORT_REVIEW_REQUIRED",
                        "ظهرت شاشة إضافة أو استيراد؛ راجع الملفات المحددة واضغط إضافة بنفسك إذا كانت صحيحة");
            } else {
                updatePhase(prefs, "CAPCUT_SCREEN_UNRECOGNIZED",
                        "لم أتعرف على شاشة CapCut الحالية؛ أوقفنا أي نقر تلقائي لتجنب اختيار خاطئ");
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