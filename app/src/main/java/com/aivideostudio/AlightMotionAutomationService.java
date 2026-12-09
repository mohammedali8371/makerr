package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

/** Observes Alight Motion while foregrounded; editing actions remain user-confirmed. */
public class AlightMotionAutomationService extends AccessibilityService {
    private static final String TAG = "MAKERR_ALIGHT";
    private long lastActionAt;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (!"com.alightcreative.motion".equals(pkg)) return;
        SharedPreferences prefs = getSharedPreferences("makerr_automation", MODE_PRIVATE);
        if (!prefs.getBoolean("running", false)) return;
        String phase = prefs.getString("phase", "");
        if (!"ALIGHT_OPEN".equals(phase) && !"ALIGHT_GUIDE".equals(phase)) return;
        if (System.currentTimeMillis() - lastActionAt < 1200) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            boolean hasProjectUi = containsAny(root, new String[]{"Projects", "المشاريع", "Create", "إنشاء", "Elements", "عناصر", "Edit", "تحرير"});
            boolean login = containsAny(root, new String[]{"Sign in", "Log in", "تسجيل الدخول"});
            if (login) {
                updatePhase(prefs, "ALIGHT_LOGIN_REQUIRED", "Alight Motion يطلب تسجيل الدخول؛ أكمل ذلك يدويًا.");
            } else if (hasProjectUi) {
                updatePhase(prefs, "ALIGHT_GUIDE", "تم اكتشاف Alight Motion. استورد الوسائط وطبّق المؤثرات يدويًا (مسار اختياري).");
            }
        } catch (Exception ex) {
            Log.w(TAG, "Alight Motion observe failed", ex);
        } finally {
            try { root.recycle(); } catch (Exception ignored) {}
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
        Log.i(TAG, "Alight Motion assistant interrupted by Android.");
    }
}
