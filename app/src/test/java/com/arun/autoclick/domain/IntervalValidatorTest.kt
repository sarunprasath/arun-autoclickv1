package com.arun.autoclick.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class IntervalValidatorTest {

    @Test
    fun `valid boundary and standard values succeed`() {
        assertEquals(IntervalValidator.ValidationResult.Valid(1), IntervalValidator.validate("1"))
        assertEquals(IntervalValidator.ValidationResult.Valid(2), IntervalValidator.validate("2"))
        assertEquals(IntervalValidator.ValidationResult.Valid(5), IntervalValidator.validate("5"))
        assertEquals(IntervalValidator.ValidationResult.Valid(1440), IntervalValidator.validate("1440"))
        assertEquals(IntervalValidator.ValidationResult.Valid(15), IntervalValidator.validate("  15  "))
    }

    @Test
    fun `empty or blank inputs return EMPTY`() {
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.EMPTY),
            IntervalValidator.validate(null)
        )
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.EMPTY),
            IntervalValidator.validate("")
        )
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.EMPTY),
            IntervalValidator.validate("   ")
        )
    }

    @Test
    fun `zero and negative values return TOO_SMALL`() {
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.TOO_SMALL),
            IntervalValidator.validate("0")
        )
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.TOO_SMALL),
            IntervalValidator.validate("-1")
        )
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.TOO_SMALL),
            IntervalValidator.validate("-120")
        )
    }

    @Test
    fun `values above 1440 return TOO_LARGE`() {
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.TOO_LARGE),
            IntervalValidator.validate("1441")
        )
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.TOO_LARGE),
            IntervalValidator.validate("9999")
        )
    }

    @Test
    fun `non-numeric and decimal inputs return NOT_A_NUMBER`() {
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.NOT_A_NUMBER),
            IntervalValidator.validate("abc")
        )
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.NOT_A_NUMBER),
            IntervalValidator.validate("1.5")
        )
        assertEquals(
            IntervalValidator.ValidationResult.Invalid(IntervalValidator.InvalidReason.NOT_A_NUMBER),
            IntervalValidator.validate("5m")
        )
    }
}
