/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

import com.google.common.truth.Truth.assertThat
import io.element.android.features.intercomupdate.impl.logic.InterComVersion.Label
import org.junit.Test

class InterComVersionTest {
    @Test
    fun `a version name is parsed and written back`() {
        val version = InterComVersion.parse("26.11.1-intercom.4")
        assertThat(version).isEqualTo(InterComVersion(26, 11, 1, 4, Label.Intercom))
        assertThat(version!!.name).isEqualTo("26.11.1-intercom.4")
        assertThat(InterComVersion(27, 1, 0, 1).name).isEqualTo("27.01.0-lattice.1")
        assertThat(InterComVersion(27, 1, 0, 1, Label.Intercom).name).isEqualTo("27.01.0-intercom.1")
    }

    @Test
    fun `the label lattice of the versions from 26_11_1-lattice_21 on is parsed and written back`() {
        val version = InterComVersion.parse("26.11.1-lattice.21")
        assertThat(version).isEqualTo(InterComVersion(26, 11, 1, 21, Label.Lattice))
        assertThat(version!!.name).isEqualTo("26.11.1-lattice.21")
        assertThat(InterComVersion.parseTag("android-v26.11.1-lattice.21")).isEqualTo(version)
        listOf("26.11.1-Lattice.21", "26.11.1-element.21", "26.11.1-lattice-21", "26.11.1-lattice.80").forEach {
            assertThat(InterComVersion.parse(it)).isNull()
        }
        // The desktop's releases of either label are not Android's.
        assertThat(InterComVersion.parseTag("v1.12.36-lattice.21")).isNull()
    }

    @Test
    fun `the label is not in the version code, and at the same revision lattice is above intercom`() {
        val bridge = InterComVersion.parse("26.11.1-intercom.21")!!
        val release = InterComVersion.parse("26.11.1-lattice.21")!!
        assertThat(bridge.versionCode()).isEqualTo(2_026_110_141L)
        assertThat(release.versionCode()).isEqualTo(2_026_110_141L)
        val versions = listOf(
            "26.11.1-intercom.20",
            "26.11.1-intercom.21",
            "26.11.1-lattice.21",
            "26.11.1-intercom.22",
            "26.11.1-lattice.22",
            "26.11.2-intercom.1",
            "26.11.2-lattice.1",
        ).map { InterComVersion.parse(it)!! }
        assertThat(versions.shuffled().sorted()).isEqualTo(versions)
        assertThat(versions.map { it.versionCode() }).isInOrder()
        assertThat(InterComVersion.parse("26.11.1-lattice.22")!!.versionCode()).isGreaterThan(InterComVersion.parse("26.11.1-intercom.21")!!.versionCode())
    }

    @Test
    fun `the version code is the one the build gives the arm64 APK`() {
        // 26.11.1-intercom.3 was released with version code 2026110123.
        assertThat(InterComVersion(26, 11, 1, 3).versionCode()).isEqualTo(2_026_110_123L)
        assertThat(InterComVersion(26, 11, 1, 4).versionCode()).isEqualTo(2_026_110_124L)
        assertThat(InterComVersion(27, 1, 12, 1).versionCode()).isEqualTo(2_027_011_221L)
    }

    @Test
    fun `only tags of InterCom for Android are versions`() {
        assertThat(InterComVersion.parseTag("android-v26.11.1-intercom.4")).isEqualTo(InterComVersion(26, 11, 1, 4, Label.Intercom))
        // The desktop's releases live in the same repository.
        assertThat(InterComVersion.parseTag("v1.12.35-intercom.5")).isNull()
        assertThat(InterComVersion.parseTag("android-v26.11.1")).isNull()
        assertThat(InterComVersion.parseTag("android-v26.13.1-intercom.1")).isNull()
        assertThat(InterComVersion.parseTag("android-v26.11.1-intercom.100")).isNull()
        assertThat(InterComVersion.parseTag("android-v26.11.1-intercom.4-rc1")).isNull()
        assertThat(InterComVersion.parseTag("")).isNull()
    }

    @Test
    fun `versions are ordered as their version codes`() {
        val versions = listOf(
            InterComVersion(26, 11, 1, 3),
            InterComVersion(26, 11, 1, 4),
            InterComVersion(26, 11, 2, 1),
            InterComVersion(26, 12, 0, 1),
            InterComVersion(27, 1, 0, 1),
        )
        assertThat(versions.shuffled().sorted()).isEqualTo(versions)
        assertThat(versions.map { it.versionCode() }).isInStrictOrder()
    }

    @Test
    fun `a revision of two digits is newer than every revision of one, in the name and in the version code`() {
        val fourteen = InterComVersion.parseTag("android-v26.11.1-intercom.14")!!
        val seven = InterComVersion.parse("26.11.1-intercom.7")!!
        assertThat(fourteen).isEqualTo(InterComVersion(26, 11, 1, 14, Label.Intercom))
        assertThat(fourteen.name).isEqualTo("26.11.1-intercom.14")
        assertThat(fourteen).isGreaterThan(seven)
        assertThat(fourteen).isGreaterThan(InterComVersion(26, 11, 1, 9))
        // 26.11.1-intercom.7 was released with version code 2026110127.
        assertThat(seven.versionCode()).isEqualTo(2_026_110_127L)
        assertThat(fourteen.versionCode()).isEqualTo(2_026_110_134L)
        // The codes rise with the revision up to 79, and stay below the next upstream version's first.
        val codes = (1..InterComVersion.MAX_REVISION).map { InterComVersion(26, 11, 1, it).versionCode() }
        assertThat(codes).isInStrictOrder()
        assertThat(codes.last()).isLessThan(InterComVersion(26, 11, 2, 1).versionCode())
        assertThat(InterComVersion.parse("26.11.1-intercom.80")).isNull()
        assertThat(InterComVersion.parse("26.11.1-intercom.100")).isNull()
    }
}
