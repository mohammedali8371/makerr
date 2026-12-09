package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

public class CapCutAutomationService extends AccessibilityService {
    private static final String TAG = "AIVideoStudio";

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        CharSequence packageName = event.getPackageName();
        if (packageName != null && packageName.toString().contains("lemon")) {
            Log.d(TAG, "CapCut UI event: " + event.getEventType());
        }
    }

    @Override public void onInterrupt() {
        Log.i(TAG, "Accessibility assistant interrupted by system.");
    }
}
