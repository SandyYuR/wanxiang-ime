/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.bar.ui.idle

import android.view.View
import androidx.core.view.allViews
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.data.theme.IconTheme
import org.fcitx.fcitx5.android.data.theme.IconThemeManager
import org.fcitx.fcitx5.android.data.theme.ThemePreset
import org.fcitx.fcitx5.android.input.bar.ui.ToolButton
import org.fcitx.fcitx5.android.input.config.ConfigurableButton
import org.fcitx.fcitx5.android.ui.main.settings.behavior.editor.EditorApplicationShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], application = FcitxApplication::class,
    shadows = [EditorApplicationShadow::class])
class LanguageSwitchIconFallbackTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun withIconTheme(icons: Map<String, String>, block: () -> Unit) {
        val previous = IconThemeManager.activeTheme
        try {
            IconThemeManager.activeTheme = IconTheme(name = "schema-cycle globe", icons = icons)
            block()
        } finally {
            IconThemeManager.activeTheme = previous
        }
    }

    private fun languageButton(config: ConfigurableButton = ConfigurableButton("language_switch")): ToolButton {
        val ui = ButtonsBarUi(context, ThemePreset.PixelLight, listOf(config))
        return ui.root.allViews.filterIsInstance<ToolButton>().first { it.tag == "language_switch" }
    }

    private fun assertShowsText(button: ToolButton, text: String) {
        assertEquals(View.VISIBLE, button.textView.visibility)
        assertEquals(View.GONE, button.image.visibility)
        assertEquals(text, button.textView.text.toString())
    }

    private fun assertShowsBuiltInIcon(button: ToolButton) {
        assertEquals(View.VISIBLE, button.image.visibility)
        assertEquals(View.GONE, button.textView.visibility)
        assertNotNull(button.image.drawable)
    }

    @Test
    fun schemaCycleAlwaysUsesThePrimaryGlobeSlot() = withIconTheme(
        mapOf(
            "toolbar.language_switch" to "地球",
            "toolbar.language_switch_ascii" to "En"
        )
    ) {
        assertShowsText(languageButton(), "地球")
    }

    @Test
    fun legacyAsciiThemeSlotIsIgnored() = withIconTheme(
        mapOf("toolbar.language_switch_ascii" to "En")
    ) {
        assertShowsBuiltInIcon(languageButton())
    }

    @Test
    fun legacyAsciiCustomIconIsPreservedButNotDisplayed() = withIconTheme(emptyMap()) {
        val button = languageButton(
            ConfigurableButton("language_switch", iconAscii = "ic_baseline_undo_24")
        )
        assertShowsBuiltInIcon(button)
    }
}
