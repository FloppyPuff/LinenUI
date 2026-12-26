package linen.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinenTextFieldMathTest {

    @Test
    fun `clampToMaxLength enforces boundary safely`() {
        assertEquals("hello", LinenTextFieldMath.clampToMaxLength("hello world", 5))
        assertEquals("hello", LinenTextFieldMath.clampToMaxLength("hello", 5))
        assertEquals("hello", LinenTextFieldMath.clampToMaxLength("hello", null))
        assertEquals("", LinenTextFieldMath.clampToMaxLength("hello", 0))
    }

    @Test
    fun `formatCounter and isOverLimit behave consistently`() {
        assertEquals("3 / 20", LinenTextFieldMath.formatCounter(3, 20))
        assertEquals("0 / 20", LinenTextFieldMath.formatCounter(-5, 20))
        assertNull(LinenTextFieldMath.formatCounter(3, null))
        assertNull(LinenTextFieldMath.formatCounter(3, 0))
        assertTrue(LinenTextFieldMath.isOverLimit(21, 20))
        assertFalse(LinenTextFieldMath.isOverLimit(20, 20))
    }

    @Test
    fun `clampToMaxLength does not split emoji surrogate pairs`() {
        val sample = "a😀b"
        assertEquals("a", LinenTextFieldMath.clampToMaxLength(sample, 2))
        assertEquals("a😀", LinenTextFieldMath.clampToMaxLength(sample, 3))
    }
}
