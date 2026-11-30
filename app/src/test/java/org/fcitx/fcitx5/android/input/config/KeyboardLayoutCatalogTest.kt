/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.config

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class KeyboardLayoutCatalogTest {
    private val rows = JsonArray(listOf(JsonArray(listOf(JsonObject(mapOf("type" to JsonPrimitive("SpaceKey")))))))
    private fun keyboard(id: String, role: KeyboardRole = KeyboardRole.CHINESE) =
        KeyboardLayoutDefinition(id, id, role, rows)
    private val catalog = KeyboardLayoutCatalog(KeyboardLayoutLibrary(listOf(
        keyboard("builtin-zh-26"), keyboard("builtin-zh-9"), keyboard("custom"),
        keyboard("builtin-en-26", KeyboardRole.ENGLISH), keyboard("builtin-number", KeyboardRole.NUMBER)
    )))

    @Test fun schemesOwnTheBindingAndUnknownSchemesUseTheDefault() {
        assertEquals("builtin-zh-9", catalog.resolve(KeyboardRole.CHINESE, "wanxiang_9key")?.id)
        assertEquals("builtin-zh-26", catalog.resolve(KeyboardRole.CHINESE, "other")?.id)
        assertEquals("custom", catalog.resolve(KeyboardRole.CHINESE, "other",
            mapOf("other" to "custom"))?.id)
        assertEquals("builtin-zh-9", catalog.resolve(KeyboardRole.CHINESE, "wanxiang_9key",
            mapOf("wanxiang_9key" to "deleted"))?.id)
        assertEquals("builtin-zh-26", catalog.resolve(KeyboardRole.CHINESE, "other",
            mapOf("other" to "builtin-number"))?.id)
    }

    @Test fun asciiAndNumericContextsIgnoreChineseSchemeBindings() {
        val bindings = mapOf("wanxiang" to "custom")
        assertEquals("builtin-en-26", catalog.resolve(KeyboardRole.ENGLISH, "wanxiang", bindings)?.id)
        assertEquals("builtin-number", catalog.resolve(KeyboardRole.NUMBER, "wanxiang", bindings)?.id)
        assertEquals("builtin-en-26", catalog.resolve(KeyboardRole.CHINESE, "english-schema",
            mapOf("english-schema" to "builtin-en-26"))?.id)
    }

    @Test fun metadataRoundTripsWithoutAffectingResourceIdentity() {
        val layout = keyboard("stable").copy(name = "中文26键", alias = "声笔", author = "作者")
        val source = KeyboardLibraryFile(library = KeyboardLayoutLibrary(listOf(layout)))
        val json = Json.encodeToString(source)
        assertEquals(source, Json.decodeFromString<KeyboardLibraryFile>(json))
        assertFalse(json.contains("supportedSchemaIds"))
        assertFalse(json.contains("targetSchemaId"))
        assertFalse(json.contains("groups"))
        assertTrue(KeyboardLibraryStore.validContent(rows))
        assertFalse(KeyboardLibraryStore.validContent(JsonObject(emptyMap())))
    }

    @Test fun versionOneLayoutContentSurvivesDiscardedGroupMetadata() {
        val old = """{"version":1,"library":{"layouts":[{"id":"old","name":"旧键盘","role":"CHINESE","content":${rows},"supportedSchemaIds":["x"],"targetSchemaId":"x"}],"groups":[]}}"""
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString<KeyboardLibraryFile>(old)
        assertEquals("old", decoded.library.layouts.single().id)
        assertEquals(rows, decoded.library.layouts.single().content)
    }
}
