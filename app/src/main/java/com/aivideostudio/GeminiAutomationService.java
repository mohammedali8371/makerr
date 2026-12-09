package com.aivideostudio;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * User-visible Gemini UI bridge. It only operates while Gemini is foregrounded.
 * UI labels vary by Gemini version/language, so unsupported layouts fail safely.
 */
public class GeminiAutomationService extends AccessibilityService {
    private static final String TAG = "MAKERR_GEMINI";
    private static final String PREFS = "gemini_bridge";
    private static final String KEY_REQUEST = "pending_request";
    private static final String KEY_STATE = "state";
    private static final String KEY_RESPONSE = "response";
    private static final String GEMINI_PACKAGE = "com.google.android.apps.bard";
    private long lastAttemptAt = 0L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable captureRunnable = this::captureVisibleText;
    private long activeRequestToken = -1L;
    private boolean requestInserted = false;
    private boolean sendClicked = false;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (!pkg.equals(GEMINI_PACKAGE)) return;

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String request = prefs.getString(KEY_REQUEST, "");
        long token = prefs.getLong("request_token", 0L);
        if (request.isEmpty()) return;
        if (token != activeRequestToken) {
            activeRequestToken = token;
            requestInserted = false;
            sendClicked = false;
            handler.removeCallbacks(captureRunnable);
        }

        if (!requestInserted) {
            AccessibilityNodeInfo input = findInput(getRootInActiveWindow());
            if (input == null) {
                setState("opened_waiting_input");
                return;
            }
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("MAKERR request", request));
            boolean pasted = input.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    && input.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            if (!pasted) {
                Bundle args = new Bundle();
                args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, request);
                pasted = input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            }
            if (pasted) {
                requestInserted = true;
                setState("request_inserted");
            } else {
                setState("input_not_accessible");
            }
            return;
        }

        if (!sendClicked) {
            AccessibilityNodeInfo send = findSendButton(getRootInActiveWindow());
            if (send != null && send.isEnabled()) {
                sendClicked = send.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (sendClicked) setState("request_sent_waiting_response");
            }
            return;
        }

        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                || event.getEventType() == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            handler.removeCallbacks(captureRunnable);
            handler.postDelayed(captureRunnable, 2500L);
        }
    }

    private AccessibilityNodeInfo findInput(AccessibilityNodeInfo root) {
        if (root == null) return null;
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        collect(root, found);
        for (AccessibilityNodeInfo node : found) {
            CharSequence cls = node.getClassName();
            if (node.isEditable() || (cls != null && cls.toString().contains("EditText"))) return node;
        }
        return null;
    }

    private AccessibilityNodeInfo findSendButton(AccessibilityNodeInfo root) {
        if (root == null) return null;
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        collect(root, found);
        String[] labels = {"send", "إرسال", "submit", "ارسال"};
        for (AccessibilityNodeInfo node : found) {
            if (!node.isClickable()) continue;
            String label = ((node.getText() == null ? "" : node.getText().toString()) + " "
                    + (node.getContentDescription() == null ? "" : node.getContentDescription().toString()))
                    .toLowerCase();
            for (String candidate : labels) if (label.contains(candidate)) return node;
        }
        return null;
    }

    private void captureVisibleText() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        collect(root, found);
        StringBuilder text = new StringBuilder();
        for (AccessibilityNodeInfo node : found) {
            CharSequence value = node.getText();
            if (value != null && value.length() > 30) {
                String line = value.toString().trim();
                if (!line.isEmpty() && !line.equals(getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_REQUEST, ""))) {
                    if (text.length() > 0) text.append("\n\n");
                    text.append(line);
                }
            }
        }
        if (text.length() >= 80 && !text.toString().equals(getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_RESPONSE, ""))) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_RESPONSE, text.toString())
                    .putString(KEY_STATE, "response_candidate").apply();
            sendBroadcast(new android.content.Intent("com.aivideostudio.GEMINI_BRIDGE_UPDATE"));
        }
    }

    private void collect(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> out) {
        if (node == null) return;
        out.add(node);
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), out);
    }

    private void setState(String state) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_STATE, state).apply();
        sendBroadcast(new android.content.Intent("com.aivideostudio.GEMINI_BRIDGE_UPDATE"));
    }

    @Override public void onInterrupt() {
        Log.i(TAG, "Gemini bridge interrupted by Android.");
        setState("interrupted");
    }
}
