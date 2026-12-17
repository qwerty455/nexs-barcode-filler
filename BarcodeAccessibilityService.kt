package com.example.nexsbarcodefiller

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class BarcodeAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: BarcodeAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Observed passively when needed
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    fun fillAndSubmitBarcode(code: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val editNode = findBarcodeInputNode(root) ?: return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, code)
        }
        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val setOk = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        editNode.performAction(AccessibilityNodeInfo.IME_ACTION_DONE)
        editNode.performAction(AccessibilityNodeInfo.ACTION_IME_ENTER)
        return setOk
    }

    private fun findBarcodeInputNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) {
            val hint = node.hintText?.toString()?.lowercase() ?: ""
            val text = node.text?.toString()?.lowercase() ?: ""
            val desc = node.contentDescription?.toString()?.lowercase() ?: ""
            if (hint.contains("barcode") || hint.contains("scan") ||
                text.contains("barcode") || desc.contains("barcode")
            ) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val found = findBarcodeInputNode(node.getChild(i))
            if (found != null) return found
        }
        return if (node.isEditable) node else null
    }

    fun collectScreenTexts(): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<String>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            val t = n.text?.toString()?.trim()
            if (!t.isNullOrEmpty()) out.add(t)
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return out
    }
}
