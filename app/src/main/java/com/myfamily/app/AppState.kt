package com.myfamily.app

/** حالة بسيطة مشتركة بين الشاشة والخدمة (نفس الـ process). */
object UiState {
    @Volatile var foreground: Boolean = false
    /** المحادثة المفتوحة دلوقتي: "all" أو id الشخص. */
    @Volatile var openThread: String? = null
}
