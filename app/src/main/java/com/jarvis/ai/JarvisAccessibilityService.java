package com.jarvis.ai;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

public class JarvisAccessibilityService extends AccessibilityService {

    public static JarvisAccessibilityService instance;
    public static boolean autoSendWhatsApp = false;
    public static long autoSendTriggerTime = 0;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!autoSendWhatsApp) return;

        if (System.currentTimeMillis() - autoSendTriggerTime > 10000) {
            autoSendWhatsApp = false;
            return;
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        List<AccessibilityNodeInfo> sendNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send");
        if (sendNodes == null || sendNodes.isEmpty()) {
            sendNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp.w4b:id/send");
        }
        if (sendNodes == null || sendNodes.isEmpty()) {
            sendNodes = root.findAccessibilityNodeInfosByText("Send");
        }

        if (sendNodes != null && !sendNodes.isEmpty()) {
            for (AccessibilityNodeInfo node : sendNodes) {
                if (node != null && node.isClickable()) {
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    autoSendWhatsApp = false;
                    break;
                }
            }
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
    }

    public void runAction(int globalAction) {
        performGlobalAction(globalAction);
    }

    public void lockDevice() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        }
    }

    public void takeScreenshotAction() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
        }
    }

    public void performScroll(boolean scrollDown) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels / 2f;
        float startY = scrollDown ? dm.heightPixels * 0.75f : dm.heightPixels * 0.25f;
        float endY = scrollDown ? dm.heightPixels * 0.25f : dm.heightPixels * 0.75f;

        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);

        GestureDescription.Builder builder = new GestureDescription.Builder();
        builder.addStroke(new GestureDescription.StrokeDescription(path, 0, 280));
        dispatchGesture(builder.build(), null, null);
    }

    public boolean clickByText(String targetText) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(targetText);
        if (nodes != null) {
            for (AccessibilityNodeInfo node : nodes) {
                AccessibilityNodeInfo current = node;
                for (int i = 0; i < 4 && current != null; i++) {
                    if (current.isClickable()) {
                        current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        return true;
                    }
                    current = current.getParent();
                }
            }
        }
        return false;
    }
}
