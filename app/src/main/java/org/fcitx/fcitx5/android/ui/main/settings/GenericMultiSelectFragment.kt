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
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.RawConfig
import org.fcitx.fcitx5.android.input.config.KeyboardLibraryStore
import org.fcitx.fcitx5.android.input.config.KeyboardLayoutCatalog
import org.fcitx.fcitx5.android.input.config.KeyboardRole
import org.fcitx.fcitx5.android.ui.common.SettingsChoiceDialogBuilder
import org.fcitx.fcitx5.android.ui.common.setSettingsChoices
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
    private var configurationRevision: StateFlow<Long>? = null
    private var loadedRevision: Long? = null
    private val schemeRefresh = Mutex()
    private var keyboardCatalog: KeyboardLayoutCatalog? = null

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
        if (isSchemaSelector) {
            page.findViewById<TextView>(R.id.settings_preparing_message)?.setText(R.string.rime_scheme_reading)
            preparing?.visibility = View.VISIBLE
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = try {
                if (isSchemaSelector) {
                    configurationRevision = viewModel.fcitx.runOnReady { schemeConfigurationRevision }
                    loadedRevision = configurationRevision?.value
                }
                loadItems()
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
                renderSchemes(root, loaded,
                    savedInstanceState?.getStringArrayList("expanded_schemes")?.toSet(),
                    savedInstanceState?.getStringArrayList("expanded_groups")?.toSet(),
                    savedInstanceState?.getInt("scheme_scroll") ?: 0)
                viewModel.disableToolbarEditButton()
                isLoading = false
                observeSchemeChanges(root)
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

    private suspend fun loadItems(): List<MultiItem> =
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
            if (isSchemaSelector) items.map { it.copy(current = !it.failed && it.id == current,
                keyboardBindingAvailable = true) } else items
        }

    private fun renderSchemes(root: FrameLayout, items: List<MultiItem>,
                              expanded: Set<String>?, groups: Set<String>?, scroll: Int) {
        val schemeUi = SchemeSettingsList(
            requireContext(), items, args.min, expanded, groups,
            onSelectionChanged = ::deploySelection,
            onMinimumReached = {
                requireContext().toast(getString(R.string.generic_multiselect_min, args.min))
            },
            onSettingChanged = ::switchRuntimeSetting,
            onLoadSettings = ::loadSchemeSettings,
            onChooseKeyboard = ::chooseKeyboard,
            keyboardSummary = ::keyboardSummary,
        )
        schemes = schemeUi
        root.removeAllViews()
        root.addView(schemeUi.root)
        schemeUi.root.post { schemeUi.root.scrollTo(0, scroll) }
        schemeUi.loadExpanded()
    }

    private suspend fun observeSchemeChanges(root: FrameLayout) {
        val revisions = configurationRevision ?: return
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            revisions.collect {
                schemeRefresh.withLock {
                    if (containerView === root && revisions.value != loadedRevision) {
                        refreshSchemes(root)
                    }
                }
            }
        }
    }

    // All invalidation comes from explicit engine maintenance. The row models
    // own their settings for the life of this view; no timer or file scan.
    private suspend fun refreshSchemes(root: FrameLayout) {
        val previous = schemes ?: return
        previous.setDeploying(true)
        val revision = configurationRevision?.value
        try {
            val refreshed = loadItems()
            if (containerView === root) {
                renderSchemes(root, refreshed, previous.expandedSchemes,
                    previous.expandedGroups, previous.root.scrollY)
                loadedRevision = revision
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Timber.w(e, "Failed to refresh input schemes")
            if (isAdded) context?.toast(R.string.direct_rime_config_unavailable)
        } finally {
            previous.setDeploying(false)
        }
    }

    private fun keyboardSummary(item: MultiItem): String {
        val layout = keyboardCatalog?.resolve(KeyboardRole.CHINESE, item.id, KeyboardLibraryStore.bindings())
        return layout?.let { it.name + if (it.alias.isBlank()) "" else " · " + it.alias }
            ?: getString(R.string.default_)
    }

    private fun chooseKeyboard(item: MultiItem, updated: (String) -> Unit) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val catalog = withContext(Dispatchers.IO) { KeyboardLibraryStore.read() }
                keyboardCatalog = catalog
                if (!isAdded) return@launch
                val layouts = catalog.layouts.values.filter {
                    it.role == KeyboardRole.CHINESE || it.role == KeyboardRole.ENGLISH
                }.sortedWith(compareBy({ it.name }, { it.alias }))
                val current = KeyboardLibraryStore.bindings()[item.id]
                val default = catalog.resolve(KeyboardRole.CHINESE, item.id)?.name.orEmpty()
                val labels = listOf(getString(R.string.rime_schema_keyboard_default, default)) +
                    layouts.map { it.name + if (it.alias.isEmpty()) "" else " · " + it.alias }
                SettingsChoiceDialogBuilder(requireContext())
                    .setTitle(R.string.rime_schema_keyboard)
                    .setSettingsChoices(labels.toTypedArray(), layouts.indexOfFirst { it.id == current } + 1) { dialog, index ->
                        dialog.dismiss()
                        try {
                            KeyboardLibraryStore.bind(item.id, layouts.getOrNull(index - 1)?.id)
                            updated(keyboardSummary(item))
                        } catch (e: Exception) {
                            Timber.w(e, "Failed to bind keyboard to %s", item.id)
                            context?.toast(R.string.keyboard_library_error)
                        }
                    }.setNegativeButton(android.R.string.cancel, null).show()
            } catch (c: CancellationException) { throw c }
            catch (e: Exception) {
                Timber.w(e, "Failed to load keyboard choices")
                context?.toast(R.string.keyboard_library_error)
            }
        }
    }

    private fun loadSchemeSettings(item: MultiItem) {
        val schemeUi = schemes ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            var settings: List<RuntimeSetting>? = null
            try {
                if (keyboardCatalog == null) {
                    keyboardCatalog = withContext(Dispatchers.IO) {
                        runCatching { KeyboardLibraryStore.read() }
                            .onFailure { Timber.w(it, "Failed to load keyboard library") }.getOrNull()
                    }
                }
                settings = viewModel.fcitx.runOnReady { readRuntimeSettings(item.id) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Timber.w(e, "Failed to read settings for scheme %s", item.id)
                if (isAdded) context?.toast(R.string.rime_runtime_settings_failed)
            } finally {
                if (schemes === schemeUi) schemeUi.finishLoading(item.id, settings)
            }
        }
    }

    private fun deploySelection() {
        val previous = schemes ?: return
        val root = containerView ?: return
        val page = view ?: return
        val preparing = page.findViewById<View>(R.id.settings_preparing_data)
        page.findViewById<TextView>(R.id.settings_preparing_message)?.setText(R.string.rime_scheme_deploying)
        preparing?.visibility = View.VISIBLE
        previous.setDeploying(true)
        val payload = encodeItems(previous.entries)
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                schemeRefresh.withLock {
                    try {
                        withContext(NonCancellable) {
                            viewModel.fcitx.runOnReady {
                                setAddonSubConfig(args.addon, args.path, RawConfig(arrayOf(RawConfig(args.option, payload))))
                            }
                        }
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to deploy selected schemes")
                        if (isAdded) ctx.toast(R.string.rime_scheme_deploy_failed)
                    } finally {
                        if (containerView === root) refreshSchemes(root)
                    }
                }
            } finally {
                previous.setDeploying(false)
                preparing?.visibility = View.GONE
            }
        }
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
        if (isSchemaSelector || !dirty) return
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
            try {
                viewModel.fcitx.runOnReady {
                    setAddonSubConfig(args.addon, args.path, config)
                }
                if (revision == selectionRevision) dirty = false
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Timber.e(e, "Failed to save selection")
                context?.toast(R.string.direct_rime_config_unavailable)
            }
        }
    }

    override fun onDestroyView() {
        containerView = null
        ui = null
        schemes = null
        configurationRevision = null
        loadedRevision = null
        keyboardCatalog = null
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
                selected = parts[0] == "1" || parts[0] == "2",
                id = parts[1],
                label = sanitizeLabel(parts[2]),
                failed = parts[0] == "2" || parts[0] == "3"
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
