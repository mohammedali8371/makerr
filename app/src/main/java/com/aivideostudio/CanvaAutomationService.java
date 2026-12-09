package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

/** Guided Canva UI automation started explicitly by the user in MAKERR. */
public class CanvaAutomationService extends AccessibilityService {
    private static final String TAG = "MAKERR_CANVA";
    private long lastActionAt;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null
                || !"com.canva.editor".contentEquals(event.getPackageName())) return;
        if (!getSharedPreferences("makerr_automation", MODE_PRIVATE).getBoolean("running", false)) return;
        String phase = getSharedPreferences("makerr_automation", MODE_PRIVATE).getString("phase", "");
        if (!"CANVA_TEMPLATES".equals(phase) && !"CANVA_SEARCH".equals(phase)) return;
        if (System.currentTimeMillis() - lastActionAt < 900) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            if (containsAnyVisibleText(root, new String[]{"Log in", "Sign in", "تسجيل الدخول", "إنشاء حساب"})) {
                getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                        .putString("phase", "CANVA_LOGIN_REQUIRED")
                        .putString("status", "Canva يحتاج تسجيل الدخول؛ أكمل تسجيل الدخول بنفسك ثم أعد تشغيل المرحلة").apply();
                Toast.makeText(this, "أكمل تسجيل الدخول في Canva بنفسك، ثم أعد تشغيل مساعد الإنتاج.", Toast.LENGTH_LONG).show();
                return;
            }
            if ("CANVA_TEMPLATES".equals(phase)) {
                AccessibilityNodeInfo target = findLabel(root, new String[]{"Templates", "قوالب", "قوالب التصميم"});
                if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    lastActionAt = System.currentTimeMillis();
                    getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                            .putString("phase", "CANVA_SEARCH")
                            .putString("status", "تم فتح القوالب؛ جاري إدخال فكرة البحث").apply();
                    Toast.makeText(this, "فتح MAKERR قسم القوالب في Canva.", Toast.LENGTH_SHORT).show();
                }
            } else {
                AccessibilityNodeInfo field = findSearchField(root);
                if (field != null) {
                    String prompt = getSharedPreferences("makerr_automation", MODE_PRIVATE).getString("prompt", "");
                    Bundle args = new Bundle();
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prompt);
                    if (field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                        boolean submitted = field.performAction(AccessibilityNodeInfo.ACTION_IME_ENTER);
                        if (!submitted) {
                            AccessibilityNodeInfo searchButton = findLabel(root,
                                    new String[]{"Search", "بحث", "Search templates", "البحث"});
                            if (searchButton != null) submitted = searchButton.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        }
                        lastActionAt = System.currentTimeMillis();
                        getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                                .putString("phase", submitted ? "CANVA_SEARCH_RESULTS" : "CANVA_REVIEW_TEMPLATE_RESULTS")
                                .putString("status", submitted
                                        ? "أرسل MAKERR عبارة البحث إلى Canva؛ راجع النتائج واختر القالب المناسب"
                                        : "أدخل MAKERR عبارة البحث؛ اضغط زر البحث في Canva إذا لم تبدأ النتائج تلقائياً").apply();
                        Toast.makeText(this, submitted
                                ? "تم إرسال البحث إلى Canva. راجع النتائج واختر القالب المناسب."
                                : "تم إدخال عبارة البحث. اضغط بحث في Canva لمشاهدة القوالب.",
                                Toast.LENGTH_LONG).show();
                    }
                }
            }
        } catch (Exception ex) { Log.w(TAG, "Canva automation step failed", ex); }
        finally { root.recycle(); }
    }

    private AccessibilityNodeInfo findLabel(AccessibilityNodeInfo root, String[] labels) {
        for (String label : labels) for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
            if (node == null || !node.isVisibleToUser() || !node.isEnabled()) continue;
            if (node.isClickable()) return node;
            AccessibilityNodeInfo parent = node.getParent();
            if (parent != null && parent.isVisibleToUser() && parent.isEnabled() && parent.isClickable()) return parent;
        }
        return null;
    }

    private AccessibilityNodeInfo findSearchField(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isVisibleToUser() && node.isEnabled()
                && (node.isEditable() || "android.widget.EditText".contentEquals(node.getClassName()))) {
            CharSequence hint = node.getHintText();
            CharSequence description = node.getContentDescription();
            String id = node.getViewIdResourceName();
            String searchable = String.valueOf(hint) + " " + String.valueOf(description) + " " + String.valueOf(id);
            if (searchable.toLowerCase().contains("search") || searchable.contains("بحث")) return node;
        }
        for (int i=0; i<node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findSearchField(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private boolean containsAnyVisibleText(AccessibilityNodeInfo root, String[] labels) {
        for (String label : labels) {
            for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                if (node != null && node.isVisibleToUser()) return true;
            }
        }
        return false;
    }

    @Override public void onInterrupt() { Log.i(TAG, "Canva assistant interrupted by Android."); }
}