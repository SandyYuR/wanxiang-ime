/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.config

import org.junit.Assert.assertEquals
import org.junit.Test

class BuiltinLayoutCatalogTest {
    @Test fun preparationIncludesBuiltInBoundAndActiveSchemasWithoutDuplicates() {
        assertEquals(
            listOf("wanxiang_9key", "wanxiang_14key", "wanxiang_17key", "wanxiang_18key", "custom", "active"),
            BuiltinLayoutCatalog.schemaIdsForPreparation(
                bindings = mapOf("custom" to "layout", "wanxiang_17key" to "another-layout"),
                currentSchemaId = "active"
            )
        )
    }

    @Test fun preparationIgnoresBlankSchemaIds() {
        assertEquals(
            BuiltinLayoutCatalog.DEFAULT_CHINESE_SCHEMA_IDS,
            BuiltinLayoutCatalog.schemaIdsForPreparation(mapOf("" to "layout"), " ")
        )
    }

    @Test fun defaultMappingsMatchThePreparedBuiltInSchemaSet() {
        assertEquals("builtin-zh-9", BuiltinLayoutCatalog.defaultId(KeyboardRole.CHINESE, "wanxiang_9key"))
        assertEquals("builtin-zh-14", BuiltinLayoutCatalog.defaultId(KeyboardRole.CHINESE, "wanxiang_14key"))
        assertEquals("builtin-zh-17", BuiltinLayoutCatalog.defaultId(KeyboardRole.CHINESE, "wanxiang_17key"))
        assertEquals("builtin-zh-18", BuiltinLayoutCatalog.defaultId(KeyboardRole.CHINESE, "wanxiang_18key"))
    }
}
