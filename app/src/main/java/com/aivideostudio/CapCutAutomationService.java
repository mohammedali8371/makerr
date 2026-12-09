package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

/** Opens a new CapCut editing project during a user-started MAKERR session. */
public class CapCutAutomationService extends AccessibilityService {
    private static final String TAG = "MAKERR_CAPCUT";
    private long lastActionAt;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null
                || !event.getPackageName().toString().contains("lemon")) return;
        if (!getSharedPreferences("makerr_automation", MODE_PRIVATE).getBoolean("running", false)) return;
        String phase = getSharedPreferences("makerr_automation", MODE_PRIVATE).getString("phase", "");
        if ("CAPCUT_IMPORT_HANDOFF".equals(phase)) {
            getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                    .putString("phase", "CAPCUT_IMPORT_OPENED")
                    .putString("status", "تم فتح CapCut بعد إرسال الملفات؛ راجع شاشة الاستيراد وتأكد من ظهور الوسائط").apply();
            Log.i(TAG, "CapCut opened after MAKERR media handoff");
            return;
        }
        if (!"CAPCUT_NEW_PROJECT".equals(phase)) return;
        if (System.currentTimeMillis() - lastActionAt < 900) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            String[] labels = {"New project", "New video", "مشروع جديد", "فيديو جديد"};
            for (String label : labels) for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
                if (node == null || !node.isVisibleToUser() || !node.isEnabled()) continue;
                AccessibilityNodeInfo target = node;
                if (!target.isClickable() && target.getParent() != null) target = target.getParent();
                if (target.isClickable() && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    lastActionAt = System.currentTimeMillis();
                    getSharedPreferences("makerr_automation", MODE_PRIVATE).edit()
                            .putString("phase", "CAPCUT_PICK_MEDIA")
                            .putString("status", "فتح مشروع CapCut؛ اختر الوسائط التي تريد إدراجها").apply();
                    Toast.makeText(this, "فتح MAKERR مشروعاً جديداً في CapCut. اختر الصور والفيديوهات.", Toast.LENGTH_LONG).show();
                    return;
                }
            }
        } catch (Exception ex) { Log.w(TAG, "CapCut automation step failed", ex); }
        finally { root.recycle(); }
    }

    @Override public void onInterrupt() { Log.i(TAG, "CapCut assistant interrupted by Android."); }
}