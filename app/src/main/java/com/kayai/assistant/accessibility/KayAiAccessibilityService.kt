package com.kayai.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * User-enabled bridge for future, explicitly confirmed cross-app actions.
 * This first stage deliberately does not inspect window text or perform gestures.
 */
class KayAiAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No screen content is collected in the permission-center milestone.
    }

    override fun onInterrupt() = Unit
}
