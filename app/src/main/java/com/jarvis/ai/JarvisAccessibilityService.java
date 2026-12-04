package com.jarvis.ai;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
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
}
