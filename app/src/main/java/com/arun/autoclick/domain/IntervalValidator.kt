package com.arun.autoclick.domain

/**
 * Validates user-configured click intervals in whole minutes (FR-2.2).
 */
object IntervalValidator {
    const val MIN_INTERVAL_MINUTES = 1
    const val MAX_INTERVAL_MINUTES = 1440 // 24 hours
    const val DEFAULT_INTERVAL_MINUTES = 5

    sealed class ValidationResult {
        data class Valid(val minutes: Int) : ValidationResult()
        data class Invalid(val reason: InvalidReason) : ValidationResult()
    }

    enum class InvalidReason {
        EMPTY,
        NOT_A_NUMBER,
        TOO_SMALL,
        TOO_LARGE
    }

    fun validate(rawInput: String?): ValidationResult {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return ValidationResult.Invalid(InvalidReason.EMPTY)
        }

        // Strict integer parsing: reject non-digits (except leading minus to classify as TOO_SMALL)
        val parsed = trimmed.toIntOrNull()
            ?: return ValidationResult.Invalid(InvalidReason.NOT_A_NUMBER)

        return when {
            parsed < MIN_INTERVAL_MINUTES -> ValidationResult.Invalid(InvalidReason.TOO_SMALL)
            parsed > MAX_INTERVAL_MINUTES -> ValidationResult.Invalid(InvalidReason.TOO_LARGE)
            else -> ValidationResult.Valid(parsed)
        }
    }
}
