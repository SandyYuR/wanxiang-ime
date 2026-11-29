/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.RawConfig
import org.fcitx.fcitx5.android.ui.common.BaseDynamicListUi
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.ui.main.withSettingsPage
import org.fcitx.fcitx5.android.utils.lazyRoute
import org.fcitx.fcitx5.android.utils.toast
import timber.log.Timber

class GenericMultiSelectFragment : Fragment() {
    private val args by lazyRoute<SettingsRoute.MultiSelect>()
    private val viewModel: MainViewModel by activityViewModels()

    private var containerView: FrameLayout? = null
    private var ui: BaseDynamicListUi<MultiItem>? = null
    private var schemes: SchemeSettingsList? = null
    private var dirty = false
    private var selectionRevision = 0L
    private var isLoading = true

    private val isSchemaSelector: Boolean
        get() = args.addon == ADDON_RIME && args.path == PATH_SCHEMA_SELECTOR &&
                args.option == OPTION_SCHEMA_ITEMS

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val root = FrameLayout(requireContext())
        containerView = root
        val page = withSettingsPage(root)
        val preparing = page.findViewById<View>(R.id.settings_preparing_data)
        if (isSchemaSelector) preparing?.visibility = View.VISIBLE
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = try {
                viewModel.fcitx.runOnReady {
                    val raw = getAddonSubConfig(args.addon, args.path)
                    val cfg = raw.findByName("cfg") ?: raw
                    val payload = cfg.findByName(args.option)?.value.orEmpty()
                    val items = parseItems(payload)
                    val current = if (isSchemaSelector) readCurrentSchema() else null
                    Timber.i(
                        "GenericMultiSelect load addon=%s path=%s option=%s rawItems=%s payloadLen=%d",
                        args.addon,
                        args.path,
                        args.option,
                        cfg.subItems?.joinToString(",") { it.name },
                        payload.length
                    )
                    if (isSchemaSelector) annotateSchemes(items, current) else items
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Timber.w(e, "Failed to load scheme selection")
                if (isAdded) requireContext().toast(R.string.direct_rime_config_unavailable)
                return@launch
            } finally {
                preparing?.visibility = View.GONE
            }

            if (isSchemaSelector) {
                val schemeUi = SchemeSettingsList(
                    requireContext(), loaded, args.min,
                    savedInstanceState?.getStringArrayList("expanded_schemes")?.toSet(),
                    savedInstanceState?.getStringArrayList("expanded_groups")?.toSet(),
                    onSelectionChanged = { dirty = true; selectionRevision++ },
                    onMinimumReached = {
                        requireContext().toast(getString(R.string.generic_multiselect_min, args.min))
                    },
                    onSettingChanged = ::switchRuntimeSetting,
                )
                schemes = schemeUi
                root.addView(schemeUi.root)
                savedInstanceState?.getInt("scheme_scroll")?.let { y ->
                    schemeUi.root.post { schemeUi.root.scrollTo(0, y) }
                }
                viewModel.disableToolbarEditButton()
                isLoading = false
                return@launch
            }

            var uiRef: BaseDynamicListUi<MultiItem>? = null
            val listUi = object : BaseDynamicListUi<MultiItem>(
                requireContext(),
                Mode.Custom(),
                loaded,
                enableOrder = false,
                initCheckBox = { item ->
                    visibility = View.VISIBLE
                    // Do not set text, checkbox width is only dp(30), text will overflow
                    // nameText already displays the item label
                    contentDescription = item.label
                    isChecked = item.selected
                    setOnCheckedChangeListener { _, checked ->
                        if (isLoading) return@setOnCheckedChangeListener
                        val idx = uiRef?.entries?.indexOfFirst { it.id == item.id } ?: -1
                        if (idx >= 0) {
                            uiRef?.updateItem(idx, item.copy(selected = checked))
                            dirty = true
                            selectionRevision++
                        }
                    }
                }
            ) {
                override fun showEntry(x: MultiItem): String = x.label
            }
            uiRef = listUi
            ui = listUi
            viewModel.disableToolbarEditButton()
            withContext(Dispatchers.Main) {
                containerView?.removeAllViews()
                containerView?.addView(listUi.root)
            }
            isLoading = false
        }
        return page
    }

    private suspend fun org.fcitx.fcitx5.android.core.FcitxAPI.readRuntimeSettings(schema: String): List<RuntimeSetting> {
        val raw = getAddonSubConfig(ADDON_RIME, "runtime-settings/$schema")
        return raw.subItems.orEmpty().mapNotNull { group ->
            val values = group.findByName("Values")?.subItems.orEmpty().map {
                SettingValue(it.name, it.findByName("Label")?.value ?: it.name,
                    it.findByName("Selected")?.value == "1")
            }
            val mode = group.findByName("Mode")?.value?.toIntOrNull() ?: return@mapNotNull null
            if (values.isEmpty() || mode !in 0..2) return@mapNotNull null
            RuntimeSetting(group.name, group.findByName("Label")?.value ?: group.name,
                mode, group.findByName("Fixed")?.value == "1", values,
                group.findByName("Path")?.value.orEmpty())
        }
    }

    private suspend fun org.fcitx.fcitx5.android.core.FcitxAPI.annotateSchemes(
        items: List<MultiItem>, current: String?,
    ): List<MultiItem> = items.map { item ->
        val types = try {
            readRuntimeSettings(item.id)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Timber.w(e, "Failed to read type groups for scheme %s", item.id)
            emptyList()
        }
        item.copy(runtimeSettings = types, current = item.id == current)
    }

    private suspend fun org.fcitx.fcitx5.android.core.FcitxAPI.readCurrentSchema(): String? = try {
        getAddonSubConfig(ADDON_RIME, PATH_CURRENT_SCHEMA)
            .findByName("Schema")?.value?.takeIf { it.isNotBlank() }
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        Timber.w(e, "Failed to read the active scheme")
        null
    }

    private fun switchRuntimeSetting(item: MultiItem, setting: RuntimeSetting, values: List<String>) {
        val schemeUi = schemes ?: return
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            var updated: RuntimeSetting? = null
            try {
                updated = viewModel.fcitx.runOnReady {
                    setAddonSubConfig(ADDON_RIME, "runtime-setting", RawConfig(arrayOf(
                        RawConfig("Path", setting.path),
                        RawConfig("Schema", item.id),
                        RawConfig("Group", setting.group),
                        RawConfig("Values", values.mapIndexed { index, value ->
                            RawConfig(index.toString(), value)
                        }.toTypedArray()),
                    )))
                    readRuntimeSettings(item.id).firstOrNull { it.group == setting.group }
                        ?: error("Updated setting is unavailable")
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Timber.w(e, "Failed to select runtime setting %s", setting.group)
                if (isAdded) ctx.toast(R.string.rime_runtime_settings_failed)
                // A write may have succeeded even if the subsequent read failed.
                try {
                    updated = viewModel.fcitx.runOnReady {
                        readRuntimeSettings(item.id).firstOrNull { it.group == setting.group }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Timber.w(e, "Failed to refresh runtime setting %s", setting.group)
                }
            } finally {
                schemeUi.finishSetting(item.id, setting.group, updated)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        schemes?.let {
            outState.putStringArrayList("expanded_schemes", ArrayList(it.expandedSchemes))
            outState.putStringArrayList("expanded_groups", ArrayList(it.expandedGroups))
            outState.putInt("scheme_scroll", it.root.scrollY)
        }
    }

    override fun onStop() {
        super.onStop()
        val entries = (schemes?.entries ?: ui?.entries)?.toList() ?: return
        if (!dirty) return
        val selectedCount = entries.count { it.selected }
        if (selectedCount < args.min) {
            requireContext().toast(getString(R.string.generic_multiselect_min, args.min))
            return
        }

        val payload = encodeItems(entries)
        val revision = selectionRevision
        lifecycleScope.launch(NonCancellable) {
            Timber.i(
                "GenericMultiSelect save addon=%s path=%s option=%s rows=%d payloadLen=%d",
                args.addon,
                args.path,
                args.option,
                entries.size,
                payload.length
            )
            val config = RawConfig(arrayOf(RawConfig(args.option, payload)))
            viewModel.fcitx.runOnReady {
                setAddonSubConfig(args.addon, args.path, config)
            }
            if (revision == selectionRevision) dirty = false
        }
    }

    override fun onDestroyView() {
        containerView = null
        ui = null
        schemes = null
        isLoading = true
        super.onDestroyView()
    }

    private fun parseItems(text: String): List<MultiItem> {
        if (text.isBlank()) return emptyList()
        return text.lineSequence().mapNotNull { line ->
            if (line.isBlank()) return@mapNotNull null
            val parts = line.split('\t', limit = 3)
            if (parts.size < 3) return@mapNotNull null
            MultiItem(
                selected = parts[0] == "1",
                id = parts[1],
                label = sanitizeLabel(parts[2])
            )
        }.toList()
    }

    private fun sanitizeLabel(raw: String): String {
        val cleaned = raw.replace('\t', ' ').replace('|', ' ').trim()
        return cleaned.ifEmpty { raw.trim() }
    }

    private fun encodeItems(items: List<MultiItem>): String =
        items.joinToString("\n") { "${if (it.selected) "1" else "0"}\t${it.id}\t${it.label}" }

    companion object {
        private const val ADDON_RIME = "rime"
        private const val PATH_SCHEMA_SELECTOR = "schema-selector"
        private const val PATH_CURRENT_SCHEMA = "current-schema"
        private const val OPTION_SCHEMA_ITEMS = "Items"
    }
}
