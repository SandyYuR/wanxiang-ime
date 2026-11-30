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
        MultiItem(true, "plain", "Plain", runtimeSettingsLoaded = true),
    )

    @Test fun schemesStartCollapsedUntilExplicitlyExpanded() {
        assertEquals(emptySet<String>(), SchemeExpansionState(items).expanded)
    }

    @Test fun unloadedEnabledSchemeCanExpandButKnownEmptyAndFailedCannot() {
        val unloaded = MultiItem(true, "lazy", "Lazy")
        val disabled = MultiItem(false, "disabled", "Disabled")
        val failed = MultiItem(true, "failed", "Failed", failed = true)
        val empty = unloaded.copy(id = "empty", runtimeSettingsLoaded = true)
        val state = SchemeExpansionState(listOf(unloaded, disabled, failed, empty))
        listOf(unloaded, disabled, failed, empty).forEach { state.toggle(it.id) }
        assertEquals(setOf("lazy"), state.expanded)
        assertEquals(setOf("lazy"), SchemeExpansionState(
            listOf(unloaded, disabled, failed, empty), setOf("lazy", "failed", "empty")
        ).expanded)
    }

    @Test fun enablingAndDisablingFollowExpansionWithoutChangingOtherSchemes() {
        val state = SchemeExpansionState(items, setOf("one"))
        state.onEnabled("two", true)
        assertEquals(setOf("one", "two"), state.expanded)
        state.onEnabled("one", false)
        assertEquals(setOf("two"), state.expanded)
        state.onEnabled("plain", true)
        assertEquals(setOf("two"), state.expanded)
    }

    @Test fun manualCollapseAndRestoreDoNotDependOnEnabledState() {
        val state = SchemeExpansionState(items, setOf("one"))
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
