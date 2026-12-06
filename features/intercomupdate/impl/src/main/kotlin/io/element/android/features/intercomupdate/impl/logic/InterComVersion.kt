/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

/**
 * A Lattice for Android version, `<yy>.<mm>.<n>-lattice.<revision>`: the Element X version it is based on and the
 * revision of the fork. Up to 26.11.1-intercom.20 the word before the revision was `intercom` ([Label]); the installs
 * of those versions read nothing else, and find each release labelled `lattice` through its bridge, the same APK
 * under the tag of the same revision labelled `intercom` (tools/android-release.sh).
 *
 * The version code follows from it, as `plugins/src/main/kotlin/Versions.kt` and `app/build.gradle.kts` compute it:
 * `((2000 + yy) * 10_000 + mm * 100 + n) * 100 + abi * 10 + revision`, e.g. `26.11.1-intercom.4` for arm64-v8a
 * (ABI digit 2) is `2026110124`, and `26.11.1-intercom.14` is `2026110134`: a revision of two digits runs into the
 * ABI's digit, which is the same in every release, so the codes keep rising up to revision 79. The label is not in
 * it: `26.11.1-lattice.21` and its bridge `26.11.1-intercom.21` are both `2026110141`. A release states its version
 * code in `android-update.json`; this derivation is what orders the releases before that file is read, and what a
 * release without the file falls back to.
 */
data class InterComVersion(
    val year: Int,
    val month: Int,
    val release: Int,
    val revision: Int,
    val label: Label = Label.Lattice,
) : Comparable<InterComVersion> {
    /** The word before the revision, in the order the labels came: at the same revision the later is the newer. */
    enum class Label(val text: String) {
        /** Up to 26.11.1-intercom.20, and the bridges for the installs of those versions. */
        Intercom("intercom"),

        /** From 26.11.1-lattice.21 on. */
        Lattice("lattice"),
    }

    val name: String
        get() = "$year.${month.toString().padStart(2, '0')}.$release-${label.text}.$revision"

    fun versionCode(abiCode: Int = ABI_CODE_ARM64): Long {
        val base = (2000L + year) * 10_000 + month * 100 + release
        return base * 100 + abiCode * 10 + revision
    }

    /** By the Element X version, then the revision, then the label: `26.11.1-intercom.21` (a bridge) < `26.11.1-lattice.21`. */
    override fun compareTo(other: InterComVersion): Int = compareValuesBy(
        this,
        other,
        InterComVersion::year,
        InterComVersion::month,
        InterComVersion::release,
        InterComVersion::revision,
        InterComVersion::label,
    )

    companion object {
        const val TAG_PREFIX = "android-v"

        /** The ABI digit of the one APK there is, arm64-v8a. */
        const val ABI_CODE_ARM64 = 2

        /** The last revision whose version code is below the next upstream version's first. */
        const val MAX_REVISION = 79

        private val pattern = Regex("""(\d{2})\.(\d{1,2})\.(\d{1,2})-(intercom|lattice)\.(\d{1,2})""")

        /** Parses a version name of either label, or returns null when it is not one of Lattice for Android. */
        fun parse(name: String): InterComVersion? {
            val match = pattern.matchEntire(name.trim()) ?: return null
            val (year, month, release, label, revision) = match.destructured
            return InterComVersion(year.toInt(), month.toInt(), release.toInt(), revision.toInt(), Label.entries.first { it.text == label })
                .takeIf { it.month in 1..12 && it.revision <= MAX_REVISION }
        }

        /**
         * Parses a release tag, `android-v<version name>`. The desktop's releases are tagged `v<version>` and give null.
         */
        fun parseTag(tag: String): InterComVersion? {
            if (!tag.startsWith(TAG_PREFIX)) return null
            return parse(tag.removePrefix(TAG_PREFIX))
        }
    }
}
