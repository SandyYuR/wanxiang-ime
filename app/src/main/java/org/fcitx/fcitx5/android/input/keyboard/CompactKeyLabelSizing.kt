/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

/** The compact presets use ASCII letter groups with optional spaces between letters. */
internal fun compactUppercaseLabelScale(label: CharSequence): Float {
    var letters = 0
    for (character in label) {
        when (character) {
            in 'A'..'Z' -> letters++
            ' ' -> Unit
            else -> return 1f
        }
    }
    return when (letters) {
        1 -> 0.80f
        in 2..4 -> 0.74f
        else -> 1f
    }
}
