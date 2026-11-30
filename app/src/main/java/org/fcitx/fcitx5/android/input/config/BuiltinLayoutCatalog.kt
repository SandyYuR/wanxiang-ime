/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.config

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Only the bundled preset supplies default schema bindings. The old editor
 * still reads the legacy source during the staged migration. The runtime
 * indexes these rows as independent peer layouts, not as Rime sub-modes. */
internal object BuiltinLayoutCatalog {
    const val CHINESE_ID = "builtin-zh-26"
    const val ENGLISH_ID = "builtin-en-26"
    const val NUMBER_ID = "builtin-number"
    val DEFAULT_CHINESE_SCHEMA_IDS = listOf(
        "wanxiang_9key",
        "wanxiang_14key",
        "wanxiang_17key",
        "wanxiang_18key"
    )

    fun schemaIdsForPreparation(bindings: Map<String, String>, currentSchemaId: String?): List<String> =
        buildList {
            addAll(DEFAULT_CHINESE_SCHEMA_IDS)
            addAll(bindings.keys)
            currentSchemaId?.let(::add)
        }.filter { it.isNotBlank() }.distinct()

    fun create(root: JsonObject): KeyboardLayoutCatalog? {
        val source = root["default"] as? JsonObject ?: return null
        val full = source["default"] ?: return null
        fun preset(id: String, name: String, role: KeyboardRole, content: JsonElement) =
            KeyboardLayoutDefinition(id, name, role, content, author = "万象", alias = "万象")
        val layouts = mutableListOf(
            preset(CHINESE_ID, "中文26键", KeyboardRole.CHINESE, full),
            preset(ENGLISH_ID, "英文26键", KeyboardRole.ENGLISH, full),
        )
        fun chinese(id: String, name: String, content: JsonElement?) {
            if (content == null || (content !is JsonArray && content !is JsonObject)) return
            layouts += preset(id, name, KeyboardRole.CHINESE, content)
        }
        chinese("builtin-zh-9", "中文9键", source["wanxiang_t9"])
        chinese("builtin-zh-14", "中文14键", source["wanxiang_14key"])
        chinese("builtin-zh-17", "中文17键", source["wanxiang_17key"])
        chinese("builtin-zh-18", "中文18键", source["wanxiang_zrm_18keys"])
        source["__layer__:数字"]?.let {
            layouts += preset(NUMBER_ID, "数字键盘", KeyboardRole.NUMBER, it)
        }
        root["text_editor"]?.let {
            layouts += preset("builtin-editor", "文本编辑", KeyboardRole.FUNCTION, it)
        }
        return KeyboardLayoutCatalog(KeyboardLayoutLibrary(layouts))
    }

    /** Only the application preset knows these default scheme mappings. */
    fun defaultId(role: KeyboardRole, schemaId: String? = null): String = when (role) {
        KeyboardRole.ENGLISH -> ENGLISH_ID
        KeyboardRole.NUMBER -> NUMBER_ID
        KeyboardRole.FUNCTION -> "builtin-editor"
        KeyboardRole.CHINESE -> when (schemaId) {
            "wanxiang_9key" -> "builtin-zh-9"
            "wanxiang_14key" -> "builtin-zh-14"
            "wanxiang_17key" -> "builtin-zh-17"
            "wanxiang_18key" -> "builtin-zh-18"
            else -> CHINESE_ID
        }
    }

    /** Temporary write-back target for the old height editor. */
    fun legacyKey(id: String): String? = when (id) {
        CHINESE_ID, ENGLISH_ID -> "default"
        "builtin-zh-9" -> "default:wanxiang_t9"
        "builtin-zh-14" -> "default:wanxiang_14key"
        "builtin-zh-17" -> "default:wanxiang_17key"
        "builtin-zh-18" -> "default:wanxiang_zrm_18keys"
        NUMBER_ID -> "default:__layer__:数字"
        else -> null
    }
}
