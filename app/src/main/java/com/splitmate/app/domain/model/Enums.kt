package com.splitmate.app.domain.model

enum class ExpenseType(val label: String) {
    PERSONAL("Personal"),
    SPLIT("Split Expense"),
    PAID_FOR_SOMEONE("I Paid for Someone")
}

enum class SplitMethod(val label: String) {
    EQUAL("Equal Split"),
    CUSTOM("Custom Split")
}

enum class PaymentStatus(val label: String) {
    PENDING("Pending"),
    PARTIALLY_PAID("Partially Paid"),
    PAID("Paid")
}

enum class PaymentMethod(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    BANK_TRANSFER("Bank Transfer"),
    OTHER("Other")
}

enum class ReminderType(val label: String) {
    WHATSAPP("WhatsApp"),
    OTHER("Other")
}

enum class ThemePreference(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class DefaultDateOption(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday")
}
