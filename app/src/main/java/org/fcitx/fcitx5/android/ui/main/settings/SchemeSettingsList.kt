/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.main.settings

import android.content.Context
import android.content.res.ColorStateList
import android.util.TypedValue
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.utils.settingsColor

internal data class SettingValue(val value: String, val label: String, val selected: Boolean)

internal data class RuntimeSetting(
    val group: String, val label: String, val mode: Int, val fixed: Boolean,
    val values: List<SettingValue>, val path: String,
) {
    val selected get() = values.filter { it.selected }.map { it.value }
    fun summary(): String? = values.filter { it.selected }.joinToString("、") { it.label }.ifEmpty { null }

    fun withChecked(value: String, checked: Boolean): List<String> =
        values.filter { if (it.value == value) checked else it.selected }.map { it.value }
}

internal data class MultiItem(
    val selected: Boolean,
    val id: String,
    val label: String,
    val runtimeSettings: List<RuntimeSetting> = emptyList(),
    val current: Boolean = false,
)

/** Expansion is UI state, separate from the persisted enabled scheme list. */
internal class SchemeExpansionState(
    items: List<MultiItem>, restored: Set<String>? = null,
) {
    private val expandable = items.filter { it.runtimeSettings.isNotEmpty() }.map { it.id }.toSet()
    val expanded = (restored ?: items.filter { it.selected }.map { it.id }.toSet())
        .intersect(expandable).toMutableSet()

    fun toggle(id: String) {
        if (id in expandable && !expanded.remove(id)) expanded.add(id)
    }

    fun onEnabled(id: String, enabled: Boolean) {
        if (enabled && id in expandable) expanded.add(id) else expanded.remove(id)
    }
}

/** The scheme-specific presentation; generic multiselect pages keep their original adapter. */
internal class SchemeSettingsList(
    private val context: Context,
    items: List<MultiItem>,
    private val minimum: Int,
    restoredSchemes: Set<String>?,
    restoredGroups: Set<String>?,
    private val onSelectionChanged: () -> Unit,
    private val onMinimumReached: () -> Unit,
    private val onSettingChanged: (MultiItem, RuntimeSetting, List<String>) -> Unit,
) {
    private val models = items.associateBy { it.id }.toMutableMap()
    val entries get() = models.values.toList()
    private val expansion = SchemeExpansionState(items, restoredSchemes)
    val expandedSchemes get() = expansion.expanded.toSet()
    private val openGroups = (restoredGroups ?: emptySet()).toMutableSet()
    val expandedGroups get() = openGroups.toSet()
    private val pending = mutableSetOf<Pair<String, String>>()
    private val rows = mutableMapOf<Pair<String, String>, SettingRow>()
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density + 0.5f).toInt()
    private fun color(attr: Int) = context.settingsColor(attr)
    private val foreground = color(com.google.android.material.R.attr.colorOnSurface)
    private val secondary = color(com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val primary = color(androidx.appcompat.R.attr.colorPrimary)
    private val outline = color(com.google.android.material.R.attr.colorOutlineVariant)
    private val surface = color(com.google.android.material.R.attr.colorSurface)
    private val content = column().apply { setPaddingRelative(dp(12), dp(8), dp(12), dp(12)) }
    val root = NestedScrollView(context).apply {
        isFillViewport = true
        clipToPadding = false
        setBackgroundColor(color(com.google.android.material.R.attr.colorSurfaceContainer))
        addView(content, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            setPadding(0, 0, 0, bottom)
            insets
        }
    }

    init {
        for (item in items) {
            content.addView(SchemeRow(item).card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }
    }

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun line() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun label(value: String, size: Float, tint: Int = foreground) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(tint)
    }
    private fun divider() = View(context).apply {
        setBackgroundColor(outline)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(1))
    }
    private fun View.clickSurface(action: () -> Unit) {
        val style = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, style, true))
            setBackgroundResource(style.resourceId)
        isFocusable = true
        setOnClickListener { action() }
    }
    private fun expandIcon() = ImageView(context).apply {
        setImageResource(R.drawable.ic_baseline_expand_more_24)
        imageTintList = ColorStateList.valueOf(secondary)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private inner class SchemeRow(initial: MultiItem) {
        private val id = initial.id
        private val body = column().apply { setPaddingRelative(dp(16), 0, dp(16), dp(8)) }
        private val arrow = expandIcon()
        private val header = line().apply {
            minimumHeight = dp(64)
            setPaddingRelative(dp(8), dp(4), dp(12), dp(4))
        }
        private val title = line().apply { minimumHeight = dp(56) }
        private val check = MaterialCheckBox(context).apply {
            isChecked = initial.selected
            contentDescription = initial.label
        }
        private val stack = column()
        val card = MaterialCardView(context).apply {
            radius = dp(16).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            setCardBackgroundColor(surface)
            addView(stack, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        init {
            val names = column().apply {
                addView(label(initial.label, 16f).apply {
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                })
                if (initial.current) addView(label(context.getString(R.string.rime_schema_current), 12f, primary))
            }
            title.addView(names, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (initial.runtimeSettings.isNotEmpty()) {
                title.addView(arrow, LinearLayout.LayoutParams(dp(24), dp(24)))
                title.clickSurface {
                    expansion.toggle(id)
                    refresh()
                }
            }
            header.addView(check, LinearLayout.LayoutParams(dp(48), dp(48)))
            header.addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            stack.addView(header)
            stack.addView(body)
            initial.runtimeSettings.forEach { setting ->
                val row = SettingRow(id, setting)
                rows[id to setting.group] = row
                body.addView(divider())
                body.addView(row.root)
            }
            check.setOnClickListener {
                val item = models.getValue(id)
                val enabled = check.isChecked
                if (!enabled && entries.count { it.selected } <= minimum) {
                    check.isChecked = true
                    onMinimumReached()
                } else if (enabled != item.selected) {
                    models[id] = item.copy(selected = enabled)
                    expansion.onEnabled(id, enabled)
                    onSelectionChanged()
                }
                refresh()
            }
            refresh()
        }

        private fun refresh() {
            val item = models.getValue(id)
            val expanded = id in expansion.expanded && item.runtimeSettings.isNotEmpty()
            body.isVisible = expanded
            arrow.rotation = if (expanded) 180f else 0f
            card.strokeColor = if (item.selected) primary else outline
            if (item.runtimeSettings.isNotEmpty()) {
                ViewCompat.setStateDescription(title, context.getString(
                    if (expanded) R.string.rime_settings_expanded else R.string.rime_settings_collapsed
                ))
            }
        }
    }

    private inner class SettingRow(private val schema: String, initial: RuntimeSetting) {
        private var setting = initial
        private val key = schema to initial.group
        private val expansionKey = "$schema/${initial.group}"
        private val header = line().apply { minimumHeight = dp(52) }
        private val name = label(initial.label, 15f)
        private val summary = label("", 14f, secondary).apply {
            gravity = Gravity.END
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        private val arrow = expandIcon()
        private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
            isVisible = false
            isIndeterminate = true
        }
        private val options = column()
        val root = column()
        private val checks = mutableListOf<Pair<SettingValue, MaterialCheckBox>>()

        init {
            header.addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
            header.addView(summary, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            header.addView(arrow, LinearLayout.LayoutParams(dp(24), dp(24)))
            header.addView(progress, LinearLayout.LayoutParams(dp(20), dp(20)))
            root.addView(header)
            root.addView(options)
            header.clickSurface {
                if (!setting.fixed && key !in pending) {
                    if (setting.mode == 2) {
                        if (!openGroups.remove(expansionKey)) openGroups.add(expansionKey)
                        refresh()
                    } else showChoices()
                }
            }
            refresh()
        }

        private fun showChoices() {
            PopupMenu(context, header, Gravity.END).apply {
                setting.values.forEachIndexed { index, value ->
                    menu.add(0, index, index, value.label).isChecked = value.selected
                }
                menu.setGroupCheckable(0, true, true)
                setOnMenuItemClickListener { item ->
                    setting.values.getOrNull(item.itemId)?.let { submit(listOf(it.value)) }
                    true
                }
                show()
            }
        }

        private fun submit(values: List<String>) {
            if (setting.fixed || values == setting.selected || !pending.add(key)) return
            refresh()
            onSettingChanged(models.getValue(schema), setting, values)
        }

        fun update(value: RuntimeSetting?) {
            if (value != null) setting = value
            refresh()
        }

        private fun refresh() {
            val busy = key in pending
            val editable = !setting.fixed && !busy
            val selected = if (setting.mode == 2 && setting.selected.size > 3) {
                context.getString(R.string.rime_settings_selected_count, setting.selected.size)
            } else setting.summary() ?: context.getString(R.string.none)
            summary.text = if (setting.fixed) {
                context.getString(R.string.rime_setting_fixed_value, selected)
            } else selected
            header.isEnabled = editable
            header.isClickable = editable
            header.isFocusable = editable
            arrow.isVisible = editable
            progress.isVisible = busy
            val expanded = setting.mode == 2 && !setting.fixed && expansionKey in openGroups
            arrow.rotation = if (expanded) 180f else 0f
            if (setting.mode == 2 && !setting.fixed) {
                ViewCompat.setStateDescription(header, context.getString(
                    if (expanded) R.string.rime_settings_expanded else R.string.rime_settings_collapsed
                ))
            }
            options.isVisible = expanded
            if (!expanded) return
            if (checks.map { it.first.value to it.first.label } != setting.values.map { it.value to it.label }) {
                options.removeAllViews()
                checks.clear()
                val columns = if (context.resources.configuration.screenWidthDp >= 360 &&
                    context.resources.configuration.fontScale <= 1.25f) 2 else 1
                setting.values.chunked(columns).forEach { values ->
                    val row = line()
                    values.forEach { value ->
                        val check = MaterialCheckBox(context).apply {
                            text = value.label
                            textSize = 14f
                            minimumHeight = dp(48)
                            setOnClickListener {
                                submit(setting.withChecked(value.value, isChecked))
                            }
                        }
                        checks.add(value to check)
                        row.addView(check, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    }
                    repeat(columns - values.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f)) }
                    options.addView(row)
                }
            }
            checks.forEach { (value, check) ->
                check.isChecked = value.value in setting.selected
                check.isEnabled = editable
            }
        }
    }

    fun finishSetting(schema: String, group: String, updated: RuntimeSetting?) {
        pending.remove(schema to group)
        if (updated != null) {
            val item = models.getValue(schema)
            models[schema] = item.copy(runtimeSettings = item.runtimeSettings.map {
                if (it.group == group) updated else it
            })
        }
        rows[schema to group]?.update(updated)
    }
}
