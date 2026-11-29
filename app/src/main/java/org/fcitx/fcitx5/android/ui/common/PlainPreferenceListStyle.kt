/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.common

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.preference.ListPreference
import android.widget.LinearLayout
import android.view.Gravity
import androidx.preference.PreferenceCategory
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import androidx.preference.PreferenceViewHolder
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.main.settings.search.SettingsSearchPreference
import java.util.WeakHashMap

/** Flat settings rows with a quiet search field and restrained section spacing. */
class PlainPreferenceListStyle(
    private val recyclerView: RecyclerView,
    private val screen: () -> PreferenceGroup
) : RecyclerView.ItemDecoration(), RecyclerView.OnChildAttachStateChangeListener {

    private val context = recyclerView.context
    private var observedAdapter: RecyclerView.Adapter<*>? = null
    private var positionsDirty = true
    private val preferencesByPosition = mutableMapOf<Int, Preference>()

    private fun preferenceAt(position: Int): Preference? {
        if (positionsDirty) {
            preferencesByPosition.clear()
            val positions = recyclerView.adapter as? PreferenceGroup.PreferencePositionCallback
            if (positions != null) {
                fun visit(group: PreferenceGroup) {
                    for (index in 0 until group.preferenceCount) {
                        val preference = group.getPreference(index)
                        val adapterPosition = positions.getPreferenceAdapterPosition(preference)
                        if (adapterPosition >= 0) preferencesByPosition[adapterPosition] = preference
                        if (preference is PreferenceGroup) visit(preference)
                    }
                }
                visit(screen())
            }
            positionsDirty = false
        }
        return preferencesByPosition[position]
    }
    private val rowBackgrounds = WeakHashMap<View, Drawable?>()
    private var drawObserver: ViewTreeObserver? = null
    private val attachment = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            drawObserver = view.viewTreeObserver.also { it.addOnPreDrawListener(beforeDraw) }
        }

        override fun onViewDetachedFromWindow(view: View) = removeDrawListener()
    }
    private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
        if (recyclerView.adapter !== observedAdapter) {
            observeAdapter()
            refresh()
        }
        // Preference binding can replace a row's background without detaching its holder.
        // Restore only replaced backgrounds, so switches and custom controls keep their shape.
        for (index in 0 until recyclerView.childCount) {
            val row = recyclerView.getChildAt(index)
            if (!rowBackgrounds.containsKey(row) || row.background !== rowBackgrounds[row]) {
                styleRow(row)
            }
        }
        true
    }
    private var refreshScheduled = false
    private val refreshRows = Runnable {
        refreshScheduled = false
        observeAdapter()
        recyclerView.invalidateItemDecorations()
        for (index in 0 until recyclerView.childCount) styleRow(recyclerView.getChildAt(index))
    }

    private val adapterObserver = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = refresh()

        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = refresh()

        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = refresh()

        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = refresh()

        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = refresh()
    }

    fun attach() {
        recyclerView.setBackgroundColor(color(MaterialR.attr.colorSurface, Color.WHITE))
        recyclerView.addItemDecoration(this)
        recyclerView.addOnChildAttachStateChangeListener(this)
        recyclerView.addOnAttachStateChangeListener(attachment)
        if (recyclerView.isAttachedToWindow) attachment.onViewAttachedToWindow(recyclerView)
        (recyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        observeAdapter()
        refresh()
    }

    fun detach() {
        observedAdapter?.unregisterAdapterDataObserver(adapterObserver)
        observedAdapter = null
        recyclerView.removeCallbacks(refreshRows)
        refreshScheduled = false
        recyclerView.removeOnChildAttachStateChangeListener(this)
        recyclerView.removeOnAttachStateChangeListener(attachment)
        removeDrawListener()
        rowBackgrounds.clear()
        recyclerView.removeItemDecoration(this)
    }

    override fun getItemOffsets(
        outRect: android.graphics.Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        val adapter = parent.adapter ?: return
        val position = parent.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION || position >= adapter.itemCount) return

        outRect.left = dp(12f)
        outRect.right = dp(12f)
        if (preferenceAt(position) is PreferenceCategory) {
            outRect.top = dp(if (position == 0) 8f else 18f)
            outRect.bottom = dp(4f)
        } else {
            val search = preferenceAt(position) is SettingsSearchPreference
            outRect.top = dp(if (position == 0 || search) 6f else 0f)
            outRect.bottom = dp(if (position == adapter.itemCount - 1) 16f else if (search) 6f else 0f)
        }
    }

    override fun onChildViewAttachedToWindow(view: View) {
        styleRow(view)
    }

    override fun onChildViewDetachedFromWindow(view: View) {
        rowBackgrounds.remove(view)
    }

    private fun removeDrawListener() {
        drawObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(beforeDraw)
        drawObserver = null
    }

    private fun observeAdapter() {
        val adapter = recyclerView.adapter
        if (adapter === observedAdapter) return
        observedAdapter?.unregisterAdapterDataObserver(adapterObserver)
        observedAdapter = adapter
        positionsDirty = true
        adapter?.registerAdapterDataObserver(adapterObserver)
    }

    private fun refresh() {
        positionsDirty = true
        if (refreshScheduled) return
        refreshScheduled = true
        recyclerView.post(refreshRows)
    }

    private fun styleRow(view: View) {
        val adapter = recyclerView.adapter ?: return
        val position = recyclerView.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION || position >= adapter.itemCount) return

        val preference = preferenceAt(position) ?: run {
            // Adapter replacement may leave the old position map visible for one frame.
            positionsDirty = true
            preferenceAt(position)
        } ?: return
        (recyclerView.getChildViewHolder(view) as? PreferenceViewHolder)?.apply {
            isDividerAllowedAbove = false
            isDividerAllowedBelow = false
        }
        if (preference is PreferenceCategory) {
            view.background = null
            rowBackgrounds[view] = null
            view.clipToOutline = false
            styleCategoryTitle(view)
            return
        }

        val isSearch = preference is SettingsSearchPreference
        // A regular row must never paint a second surface over the list. Use only a
        // bounded ripple mask for feedback; the search field alone owns a tinted fill.
        view.background = if (isSearch) {
            GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(color(MaterialR.attr.colorSurfaceContainer, Color.LTGRAY))
            }
        } else if (preference.isSelectable) {
            plainSettingsRowBackground(
                color(MaterialR.attr.colorOnSurface, Color.BLACK), dp(8f).toFloat()
            )
        } else null
        // Right-align short enum values; descriptive summaries retain their own line.
        styleValue(view, preference is ListPreference)
        rowBackgrounds[view] = view.background
        view.clipToOutline = false
    }

    private fun styleCategoryTitle(view: View) {
        val title = view.findViewById<TextView>(android.R.id.title) ?: return
        title.setTextColor(color(MaterialR.attr.colorOnSurfaceVariant, Color.DKGRAY))
    }

    private fun styleValue(view: View, isEnum: Boolean) {
        val column = view.findViewById<LinearLayout>(R.id.settings_row_text) ?: return
        val title = column.findViewById<TextView>(android.R.id.title) ?: return
        val summary = column.findViewById<TextView>(android.R.id.summary) ?: return
        val config = context.resources.configuration
        val available = (recyclerView.width.takeIf { it > 0 }
            ?: context.resources.displayMetrics.widthPixels) - dp(104f)
        val textWidth = title.paint.measureText(title.text.toString()) +
            summary.paint.measureText(summary.text.toString()) + dp(12f)
        val inline = isEnum && config.fontScale <= 1.2f && config.screenWidthDp >= 360 &&
            !summary.text.isNullOrBlank() && textWidth <= available &&
            title.paint.measureText(title.text.toString()) <= (available - dp(12f)) / 1.85f &&
            summary.paint.measureText(summary.text.toString()) <= (available - dp(12f)) * 0.85f / 1.85f
        column.orientation = if (inline) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        column.gravity = if (inline) Gravity.CENTER_VERTICAL else Gravity.START
        title.layoutParams = LinearLayout.LayoutParams(
            if (inline) 0 else LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT, if (inline) 1f else 0f)
        summary.layoutParams = LinearLayout.LayoutParams(
            if (inline) 0 else LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT, if (inline) 0.85f else 0f
        ).apply {
            if (inline) marginStart = dp(12f) else topMargin = dp(3f)
        }
        summary.gravity = if (inline) Gravity.END else Gravity.START
    }

    private fun color(attribute: Int, fallback: Int): Int =
        MaterialColors.getColor(context, attribute, fallback)

    private fun dp(value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()
}

/** No content drawable: at rest every ordinary row exposes the exact same parent surface. */
internal fun plainSettingsRowBackground(onSurface: Int, radius: Float): RippleDrawable {
    val mask = GradientDrawable().apply {
        cornerRadius = radius
        setColor(Color.WHITE)
    }
    return RippleDrawable(
        ColorStateList.valueOf(ColorUtils.setAlphaComponent(onSurface, 14)),
        null, mask
    )
}
