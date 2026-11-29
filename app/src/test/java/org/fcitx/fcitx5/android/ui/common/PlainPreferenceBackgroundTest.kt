/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlainPreferenceBackgroundTest {
    @Test fun ordinaryRowsDoNotPaintTheirOwnSurface() {
        for ((surface, foreground) in listOf(
            Color.rgb(251, 249, 247) to Color.rgb(49, 51, 48),
            Color.rgb(25, 26, 24) to Color.rgb(221, 227, 221)
        )) {
            val bitmap = Bitmap.createBitmap(160, 48, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(surface)
                val background = plainSettingsRowBackground(foreground, 8f)
                background.setBounds(0, 0, bitmap.width, bitmap.height)
                background.state = intArrayOf(android.R.attr.state_enabled)
                background.jumpToCurrentState()
                background.draw(Canvas(bitmap))
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                    assertEquals("Resting row background at ($x, $y)", surface, bitmap.getPixel(x, y))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
