/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.main.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SchemeSettingsListTest {
    private val setting = RuntimeSetting("custom", "Custom", 2, false,
        listOf(SettingValue("z", "Z", false), SettingValue("a", "A", true),
            SettingValue("b", "B", false)), "/data")
    private val items = listOf(
        MultiItem(true, "one", "One", listOf(setting)),
        MultiItem(false, "two", "Two", listOf(setting)),
        MultiItem(true, "plain", "Plain"),
    )

    @Test fun enabledSchemesExpandByDefault() {
        assertEquals(setOf("one"), SchemeExpansionState(items).expanded)
    }

    @Test fun enablingAndDisablingFollowExpansionWithoutChangingOtherSchemes() {
        val state = SchemeExpansionState(items)
        state.onEnabled("two", true)
        assertEquals(setOf("one", "two"), state.expanded)
        state.onEnabled("one", false)
        assertEquals(setOf("two"), state.expanded)
        state.onEnabled("plain", true)
        assertEquals(setOf("two"), state.expanded)
    }

    @Test fun manualCollapseAndRestoreDoNotDependOnEnabledState() {
        val state = SchemeExpansionState(items)
        state.toggle("one")
        state.toggle("two")
        state.toggle("plain")
        assertEquals(setOf("two"), state.expanded)
        assertEquals(setOf("two"), SchemeExpansionState(items, state.expanded).expanded)
        assertEquals(emptySet<String>(), SchemeExpansionState(items, emptySet()).expanded)
    }

    @Test fun multipleSelectionPreservesDeclaredOrderAndAllowsEmptyList() {
        assertEquals(listOf("z", "a"), setting.withChecked("z", true))
        assertEquals(listOf("a", "b"), setting.withChecked("b", true))
        assertEquals(emptyList<String>(), setting.withChecked("a", false))
    }
}
