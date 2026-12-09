package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

/** Observes Alight Motion while foregrounded; editing actions remain user-confirmed. */
public class AlightMotionAutomationService extends AccessibilityService {
    private static final String TAG = "MAKERR_ALIGHT";
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (pkg.equals("com.alightcreative.motion")) {
            Log.d(TAG, "Alight Motion UI event: " + event.getEventType());
        }
    }
    @Override public void onInterrupt() {
        Log.i(TAG, "Alight Motion assistant interrupted by Android.");
    }
}
