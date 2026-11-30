/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactKeyLabelSizingTest {
    @Test fun singleUppercaseLettersUseEightyPercent() {
        for (label in listOf("A", "M", "W")) {
            assertEquals(label, 0.80f, compactUppercaseLabelScale(label), 0f)
        }
    }

    @Test fun sharedAndTelephoneLetterGroupsShrinkSlightlyMore() {
        for (label in listOf("QW", "Q W", "ABC", "PQRS", "WXYZ")) {
            assertEquals(label, 0.74f, compactUppercaseLabelScale(label), 0f)
        }
    }

    @Test fun otherLabelsRetainTheirSize() {
        for (label in listOf("", " ", "q", "Qw", "123", "A1", "A/B", "分词", "SHIFT", "？")) {
            assertEquals(label, 1f, compactUppercaseLabelScale(label), 0f)
        }
    }
}
