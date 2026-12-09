package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

/** Observes Canva while it is in the foreground; it does not bypass login, paywalls, or export controls. */
public class CanvaAutomationService extends AccessibilityService {
    private static final String TAG = "MAKERR_CANVA";
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (pkg.equals("com.canva.editor")) {
            Log.d(TAG, "Canva UI event: " + event.getEventType());
        }
    }
    @Override public void onInterrupt() {
        Log.i(TAG, "Canva assistant interrupted by Android.");
    }
}
