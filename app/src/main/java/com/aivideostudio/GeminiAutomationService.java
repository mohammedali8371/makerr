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
    private final Runnable inputRetryRunnable = this::retryInput;
    private int inputAttempts = 0;
    private long activeRequestToken = -1L;
    private boolean requestInserted = false;
    private boolean sendClicked = false;
    private boolean responseCaptured = false;
    private String lastSnapshot = "";
    private int stableSnapshotCount = 0;
    private long responseWaitStartedAt = 0L;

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
            inputAttempts = 0;
            handler.removeCallbacks(inputRetryRunnable);
            sendClicked = false;
            responseCaptured = false;
            lastSnapshot = "";
            stableSnapshotCount = 0;
            responseWaitStartedAt = 0L;
            handler.removeCallbacks(captureRunnable);
        }

        if (!requestInserted) {
            tryInsertRequest(request);
            return;
        }

        if (!sendClicked) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            AccessibilityNodeInfo send = findSendButton(root);
            if (send != null && send.isEnabled()) {
                sendClicked = send.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (sendClicked) {
                    responseWaitStartedAt = System.currentTimeMillis();
                    setState("request_sent_waiting_response");
                    handler.removeCallbacks(captureRunnable);
                    handler.postDelayed(captureRunnable, 1800L);
                }
            }
            try { root.recycle(); } catch (Exception ignored) {}
            return;
        }

        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                || event.getEventType() == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            handler.removeCallbacks(captureRunnable);
            handler.postDelayed(captureRunnable, 2500L);
        }
    }

    private void retryInput() {
        if (requestInserted || activeRequestToken < 0L) return;
        String request = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_REQUEST, "");
        if (!request.isEmpty()) tryInsertRequest(request);
    }

    private void tryInsertRequest(String request) {
        if (requestInserted || request == null || request.isEmpty()) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            scheduleInputRetry();
            return;
        }
        CharSequence rootPackage = root.getPackageName();
        if (rootPackage == null || !GEMINI_PACKAGE.contentEquals(rootPackage)) {
            root.recycle();
            scheduleInputRetry();
            return;
        }
        AccessibilityNodeInfo input = findInput(root);
        if (input == null) {
            root.recycle();
            setState("opened_waiting_input");
            scheduleInputRetry();
            return;
        }

        boolean inserted = false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, request);
        // Prefer the accessibility text API; clipboard paste is a fallback for UI variants.
        inserted = input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!inserted || !nodeContainsRequest(input, request)) {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("MAKERR request", request));
            input.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            input.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            boolean pasteAction = input.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            inserted = pasteAction && nodeContainsRequest(input, request);
        }

        input.recycle();
        root.recycle();
        if (inserted) {
            requestInserted = true;
            handler.removeCallbacks(inputRetryRunnable);
            setState("request_inserted");
        } else {
            setState("input_not_accessible");
            scheduleInputRetry();
        }
    }

    private boolean nodeContainsRequest(AccessibilityNodeInfo node, String request) {
        if (node == null) return false;
        CharSequence value = node.getText();
        return value != null && value.toString().contains(request);
    }

    private void scheduleInputRetry() {
        if (requestInserted) return;
        if (inputAttempts >= 30) {
            setState("input_not_accessible");
            return;
        }
        inputAttempts++;
        handler.removeCallbacks(inputRetryRunnable);
        handler.postDelayed(inputRetryRunnable, 700L);
    }

    private AccessibilityNodeInfo findInput(AccessibilityNodeInfo root) {
        if (root == null) return null;
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        collect(root, found);
        // First pass: actual editable nodes, including Compose/WebView-backed fields.
        for (AccessibilityNodeInfo node : found) {
            CharSequence cls = node.getClassName();
            if (node.isEditable() || (cls != null && cls.toString().toLowerCase().contains("edittext"))) {
                return AccessibilityNodeInfo.obtain(node);
            }
        }
        // Second pass: Gemini may expose its prompt field through hint/description instead.
        String[] hints = {"message", "prompt", "ask gemini", "enter a prompt", "اسأل", "اكتب", "رسالة"};
        for (AccessibilityNodeInfo node : found) {
            if (!node.isVisibleToUser() || !(node.isFocusable() || node.isClickable())) continue;
            String label = ((node.getText() == null ? "" : node.getText().toString()) + " "
                    + (node.getContentDescription() == null ? "" : node.getContentDescription().toString()) + " "
                    + (node.getHintText() == null ? "" : node.getHintText().toString())).toLowerCase();
            for (String hint : hints) {
                if (label.contains(hint)) return AccessibilityNodeInfo.obtain(node);
            }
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
        if (!sendClicked || responseCaptured) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            scheduleCaptureRetry();
            return;
        }
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        collect(root, found);
        String request = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_REQUEST, "");
        StringBuilder text = new StringBuilder();
        for (AccessibilityNodeInfo node : found) {
            if (!node.isVisibleToUser()) continue;
            CharSequence value = node.getText();
            if (value == null || value.length() < 35) continue;
            String line = value.toString().trim();
            if (line.isEmpty() || line.equals(request) || line.contains(request)) continue;
            if (text.indexOf(line) >= 0) continue;
            if (text.length() > 0) text.append("\n\n");
            text.append(line);
        }
        root.recycle();

        String snapshot = text.toString().trim();
        if (snapshot.length() >= 80) {
            if (snapshot.equals(lastSnapshot)) {
                stableSnapshotCount++;
            } else {
                lastSnapshot = snapshot;
                stableSnapshotCount = 1;
            }
            // Wait for the visible answer to stop changing before exposing it as ready.
            if (stableSnapshotCount >= 2) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(KEY_RESPONSE, snapshot)
                        .putString(KEY_STATE, "response_candidate").apply();
                responseCaptured = true;
                sendBroadcast(new android.content.Intent("com.aivideostudio.GEMINI_BRIDGE_UPDATE"));
                return;
            }
        } else {
            lastSnapshot = "";
            stableSnapshotCount = 0;
        }
        scheduleCaptureRetry();
    }

    private void scheduleCaptureRetry() {
        if (responseWaitStartedAt > 0L
                && System.currentTimeMillis() - responseWaitStartedAt < 120000L) {
            handler.removeCallbacks(captureRunnable);
            handler.postDelayed(captureRunnable, 1800L);
        } else if (responseWaitStartedAt > 0L) {
            setState("response_timeout");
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
