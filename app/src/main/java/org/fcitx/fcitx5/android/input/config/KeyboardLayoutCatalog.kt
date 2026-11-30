/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.config

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Usage is structural; an alias is display metadata, never a selection rule. */
@Serializable
internal enum class KeyboardRole { CHINESE, ENGLISH, NUMBER, FUNCTION }

@Serializable
internal data class KeyboardLayoutDefinition(
    val id: String,
    val name: String,
    val role: KeyboardRole,
    val content: JsonElement,
    val author: String = "",
    val alias: String = "",
    val themeId: String? = null,
    val fontId: String? = null,
)

@Serializable
internal data class KeyboardLayoutLibrary(val layouts: List<KeyboardLayoutDefinition>) {
    init {
        require(layouts.all { it.id.isNotBlank() && it.name.isNotBlank() })
        require(layouts.map { it.id }.distinct().size == layouts.size)
    }
}

/** Read-only index. A scheme owns its optional layout ID, not the reverse. */
internal class KeyboardLayoutCatalog(library: KeyboardLayoutLibrary) {
    val layouts = library.layouts.associateBy { it.id }

    fun resolve(role: KeyboardRole, schemaId: String? = null,
                bindings: Map<String, String> = emptyMap()): KeyboardLayoutDefinition? {
        if (role == KeyboardRole.CHINESE) {
            val bound = schemaId?.let(bindings::get)?.let(layouts::get)
            bound?.takeIf { it.role == KeyboardRole.CHINESE || it.role == KeyboardRole.ENGLISH }
                ?.let { return it }
        }
        return layouts[BuiltinLayoutCatalog.defaultId(role, schemaId)]?.takeIf { it.role == role }
            ?: layouts[BuiltinLayoutCatalog.defaultId(role)]?.takeIf { it.role == role }
    }
}
