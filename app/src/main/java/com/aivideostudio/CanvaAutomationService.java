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
        if (!"CANVA_TEMPLATES".equals(phase) && !"CANVA_SEARCH".equals(phase) && !"CANVA_SEARCH_RESULTS".equals(phase) && !"CANVA_REVIEW_TEMPLATE_RESULTS".equals(phase)) return;
        if (System.currentTimeMillis() - lastActionAt < 900) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            if (containsAnyVisibleText(root, new String[]{"Log in", "Sign in", "تسجيل الدخول", "إنشاء حساب"})) {
                updatePhase("CANVA_LOGIN_REQUIRED", "Canva يحتاج تسجيل الدخول؛ أكمل تسجيل الدخول بنفسك ثم أعد تشغيل المرحلة");
                Toast.makeText(this, "أكمل تسجيل الدخول في Canva بنفسك، ثم أعد تشغيل مساعد الإنتاج.", Toast.LENGTH_LONG).show();
                return;
            }

            // If we already submitted search, detect that results/list is visible and ask user to choose.
            if ("CANVA_SEARCH_RESULTS".equals(phase) || "CANVA_REVIEW_TEMPLATE_RESULTS".equals(phase)) {
                if (containsAnyVisibleText(root, new String[]{"Templates", "قوالب", "All", "الكل", "Video", "فيديو", "Reels", "Instagram"})) {
                    updatePhase("CANVA_TEMPLATE_SELECTION_REQUIRED", "ظهرت نتائج القوالب في Canva. اختر القالب المناسب يدويًا ثم ارجع إلى MAKERR لتأكيد الاختيار.");
                }
                return;
            }

            if ("CANVA_TEMPLATES".equals(phase)) {
                AccessibilityNodeInfo target = findLabel(root, new String[]{"Templates", "قوالب", "قوالب التصميم", "Template"});
                if (target != null && clickNode(target)) {
                    lastActionAt = System.currentTimeMillis();
                    updatePhase("CANVA_SEARCH", "تم فتح القوالب؛ جاري إدخال عبارة البحث");
                    Toast.makeText(this, "فتح MAKERR قسم القوالب في Canva.", Toast.LENGTH_SHORT).show();
                } else {
                    // maybe already in templates screen
                    AccessibilityNodeInfo field = findSearchField(root);
                    if (field != null) updatePhase("CANVA_SEARCH", "تم اكتشاف شاشة القوالب؛ جاهز لإدخال البحث.");
                }
            } else if ("CANVA_SEARCH".equals(phase)) {
                AccessibilityNodeInfo field = findSearchField(root);
                if (field != null) {
                    String prompt = getSharedPreferences("makerr_automation", MODE_PRIVATE).getString("prompt", "");
                    boolean focused = field.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                    Bundle args = new Bundle();
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prompt);
                    boolean set = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                    if (!set && focused) {
                        // some fields need click+set text
                        field.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        set = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                    }
                    if (set) {
                        // AccessibilityNodeInfo does not expose a portable IME-enter action.
                        // Prefer a clearly labeled Search control; otherwise leave submission to the user.
                        boolean submitted = false;
                        {
                            AccessibilityNodeInfo searchButton = findLabel(root,
                                    new String[]{"Search", "بحث", "Search templates", "البحث", "Go"});
                            if (searchButton != null) submitted = clickNode(searchButton);
                        }
                        lastActionAt = System.currentTimeMillis();
                        if (submitted) {
                            updatePhase("CANVA_SEARCH_RESULTS", "أرسل MAKERR عبارة البحث إلى Canva؛ راجع النتائج واختر القالب المناسب يدويًا.");
                            Toast.makeText(this, "تم إرسال البحث إلى Canva. راجع النتائج واختر القالب المناسب.", Toast.LENGTH_LONG).show();
                        } else {
                            updatePhase("CANVA_REVIEW_TEMPLATE_RESULTS", "تم إدخال عبارة البحث في Canva. إذا لم تظهر النتائج اضغط بحث يدويًا ثم اختر القالب.");
                            Toast.makeText(this, "تم إدخال عبارة البحث. اضغط بحث في Canva إذا لزم.", Toast.LENGTH_LONG).show();
                        }
                    }
                }
            }
        } catch (Exception ex) { Log.w(TAG, "Canva automation step failed", ex); }
        finally { try { root.recycle(); } catch (Exception ignored) {} }
    }

    private AccessibilityNodeInfo findLabel(AccessibilityNodeInfo root, String[] labels) {
        for (String label : labels) {
            for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                if (node == null || !node.isVisibleToUser() || !node.isEnabled()) continue;
                if (node.isClickable()) return node;
                AccessibilityNodeInfo parent = node.getParent();
                if (parent != null && parent.isVisibleToUser() && parent.isEnabled() && parent.isClickable()) return parent;
            }
        }
        return null;
    }

    private boolean clickNode(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isClickable()) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        AccessibilityNodeInfo parent = node.getParent();
        if (parent != null && parent.isClickable()) return parent.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private void updatePhase(String phase, String message) {
        android.content.SharedPreferences prefs = getSharedPreferences("makerr_automation", MODE_PRIVATE);
        if (phase.equals(prefs.getString("phase", ""))) return;
        lastActionAt = System.currentTimeMillis();
        prefs.edit().putString("phase", phase).putString("status", message).putBoolean("running", true).apply();
        Log.i(TAG, phase + ": " + message);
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