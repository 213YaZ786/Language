package com.yaz.language.ime

import android.app.Application
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Return and Backspace on a field that records what the panel sends it, the deletes as HeliBoard's InputLogicTest
 * ("emojis deleted one by one") checks them
 * https://github.com/Helium314/HeliBoard/blob/main/app/src/test/java/helium314/keyboard/latin/InputLogicTest.kt
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class FieldKeysTest {

    private class Field : BaseInputConnection(View(RuntimeEnvironment.getApplication()), true) {
        val actions = mutableListOf<Int>()
        val keys = mutableListOf<Int>()
        val text: String get() = editable.toString()
        override fun performEditorAction(actionCode: Int): Boolean {
            actions += actionCode
            return true
        }
        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) keys += event.keyCode
            return true
        }
    }

    private fun options(value: Int) = EditorInfo().apply { imeOptions = value }

    @Test
    fun returnSendsTheFieldsAction() {
        val field = Field()
        FieldKeys.returnKey(field, options(EditorInfo.IME_ACTION_SEND))
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), field.actions)
        assertEquals(emptyList<Int>(), field.keys)
    }

    @Test
    fun returnIsAnEnterKeyWhereTheFieldKeepsEnter() {
        val field = Field()
        FieldKeys.returnKey(field, options(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
        assertEquals(emptyList<Int>(), field.actions)
        assertEquals(listOf(KeyEvent.KEYCODE_ENTER), field.keys)
    }

    @Test
    fun backspaceDeletesAWholeCodePoint() {
        val field = Field()
        field.commitText("a\uD83C\uDF3F", 1) // "a" then one herb, a surrogate pair
        FieldKeys.backspace(field)
        assertEquals("a", field.text)
        FieldKeys.backspace(field)
        assertEquals("", field.text)
    }
}
