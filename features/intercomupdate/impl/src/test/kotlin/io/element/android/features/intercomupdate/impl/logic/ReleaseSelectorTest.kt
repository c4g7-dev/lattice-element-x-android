/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class ReleaseSelectorTest {
    @Test
    fun `the newest Android release is selected, the desktop's are ignored`() {
        val releases = listOf(
            aRelease("v1.12.35-intercom.5", assets = listOf(anAsset("v1.12.35-intercom.5", "InterCom-Setup-1.12.35-intercom.5-x64.exe"))),
            anAndroidRelease("26.11.1-intercom.4"),
            anAndroidRelease("26.11.1-intercom.5"),
            anAndroidRelease("26.11.1-intercom.3"),
        )
        val selected = ReleaseSelector.select(releases, currentVersionCode = 2_026_110_123, includePrereleases = false)
        assertThat(selected?.version?.name).isEqualTo("26.11.1-intercom.5")
        assertThat(selected?.apk?.name).isEqualTo("InterCom-Android-26.11.1-intercom.5-arm64-v8a.apk")
        assertThat(selected?.manifest).isNotNull()
    }

    @Test
    fun `nothing is selected when the running version is the newest`() {
        val releases = listOf(anAndroidRelease("26.11.1-intercom.3"), anAndroidRelease("26.11.1-intercom.4"))
        assertThat(ReleaseSelector.select(releases, 2_026_110_124, includePrereleases = true)).isNull()
        assertThat(ReleaseSelector.select(emptyList(), 2_026_110_124, includePrereleases = true)).isNull()
    }

    @Test
    fun `drafts never count, pre-releases only when asked for`() {
        val releases = listOf(
            anAndroidRelease("26.11.1-intercom.4"),
            anAndroidRelease("26.11.1-intercom.5", prerelease = true),
            anAndroidRelease("26.11.1-intercom.6", draft = true),
        )
        assertThat(ReleaseSelector.select(releases, 2_026_110_123, includePrereleases = false)?.version?.revision).isEqualTo(4)
        assertThat(ReleaseSelector.select(releases, 2_026_110_123, includePrereleases = true)?.version?.revision).isEqualTo(5)
    }

    @Test
    fun `a release without the APK or without a checksum is passed over`() {
        val noApk = aRelease("android-v26.11.1-intercom.6", assets = listOf(anAsset("android-v26.11.1-intercom.6", "android-update.json")))
        val noChecksum = aRelease(
            "android-v26.11.1-intercom.5",
            assets = listOf(anAsset("android-v26.11.1-intercom.5", "InterCom-Android-26.11.1-intercom.5-arm64-v8a.apk")),
        )
        val releases = listOf(noApk, noChecksum, anAndroidRelease("26.11.1-intercom.4"))
        assertThat(ReleaseSelector.select(releases, 2_026_110_123, includePrereleases = false)?.version?.revision).isEqualTo(4)
    }

    @Test
    fun `files that are not served from the releases do not count`() {
        val name = "InterCom-Android-26.11.1-intercom.5-arm64-v8a.apk"
        val foreign = aRelease(
            "android-v26.11.1-intercom.5",
            assets = listOf(
                GitHubAsset(name, 1, "https://example.org/$name"),
                GitHubAsset("android-update.json", 1, "http://github.com/c4g7-dev/InterCom/releases/download/x/android-update.json"),
            ),
        )
        assertThat(ReleaseSelector.select(listOf(foreign), 2_026_110_123, includePrereleases = false)).isNull()
    }

    @Test
    fun `the manifest gives the candidate its version code, checksum and notes`() {
        val selected = ReleaseSelector.select(listOf(anAndroidRelease("26.11.1-intercom.4")), 2_026_110_123, false)!!
        val candidate = ReleaseSelector.toCandidate(selected, aManifest("26.11.1-intercom.4"), null, PACKAGE, 2_026_110_123)
        assertThat(candidate.versionCode).isEqualTo(2_026_110_124L)
        assertThat(candidate.versionName).isEqualTo("26.11.1-intercom.4")
        assertThat(candidate.sha256).isEqualTo(A_SHA256)
        assertThat(candidate.apkSize).isEqualTo(1234)
        assertThat(candidate.notes).isEqualTo("Notes")
        assertThat(candidate.apkUrl).startsWith(ReleaseSelector.DOWNLOAD_PREFIXES.first())
    }

    @Test
    fun `a manifest that does not fit the release is refused`() {
        val selected = ReleaseSelector.select(listOf(anAndroidRelease("26.11.1-intercom.4")), 2_026_110_123, false)!!
        val good = aManifest("26.11.1-intercom.4")
        val bad = listOf(
            good.copy(packageName = "io.element.android.x"),
            good.copy(apk = "other.apk"),
            good.copy(versionName = "26.11.1-intercom.5"),
            good.copy(versionCode = 2_026_110_123),
            good.copy(sha256 = "abc"),
            good.copy(schema = 2),
        )
        bad.forEach { manifest ->
            assertThrows(IllegalArgumentException::class.java) {
                ReleaseSelector.toCandidate(selected, manifest, null, PACKAGE, 2_026_110_123)
            }
        }
    }

    @Test
    fun `without a manifest the checksum comes from SHA256SUMS and the version code from the tag`() {
        val selected = ReleaseSelector.select(listOf(anAndroidRelease("26.11.1-intercom.4", withManifest = false)), 2_026_110_123, false)!!
        assertThat(selected.manifest).isNull()
        val sums = "${A_SHA256.uppercase()}  InterCom-Android-26.11.1-intercom.4-arm64-v8a.apk\n"
        val candidate = ReleaseSelector.toCandidate(selected, null, sums, PACKAGE, 2_026_110_123)
        assertThat(candidate.versionCode).isEqualTo(2_026_110_124L)
        assertThat(candidate.sha256).isEqualTo(A_SHA256)
        assertThat(candidate.notes).isEqualTo("Body")
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseSelector.toCandidate(selected, null, "$A_SHA256  another-file.apk\n", PACKAGE, 2_026_110_123)
        }
    }

    @Test
    fun `a release with the APK under both names gives the one its manifest names`() {
        val version = "26.11.1-intercom.15"
        val selected = ReleaseSelector.select(listOf(aLatticeRelease(version)), 2_026_110_134, includePrereleases = false)!!
        assertThat(selected.apk.name).isEqualTo("Lattice-Android-$version-arm64-v8a.apk")
        assertThat(selected.otherApks.map { it.name }).containsExactly("InterCom-Android-$version-arm64-v8a.apk")
        // As published: the manifest names the file the versions before the new name look for.
        val old = ReleaseSelector.toCandidate(selected, aManifest(version), null, PACKAGE, 2_026_110_134)
        assertThat(old.apkName).isEqualTo("InterCom-Android-$version-arm64-v8a.apk")
        assertThat(old.apkUrl).endsWith("/android-v$version/InterCom-Android-$version-arm64-v8a.apk")
        // And once it names the new one.
        val new = ReleaseSelector.toCandidate(selected, aManifest(version).copy(apk = "Lattice-Android-$version-arm64-v8a.apk"), null, PACKAGE, 2_026_110_134)
        assertThat(new.apkName).isEqualTo("Lattice-Android-$version-arm64-v8a.apk")
        assertThat(new.apkUrl).endsWith("/android-v$version/Lattice-Android-$version-arm64-v8a.apk")
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseSelector.toCandidate(selected, aManifest(version).copy(apk = "Another-$version.apk"), null, PACKAGE, 2_026_110_134)
        }
    }

    @Test
    fun `without a manifest the new name is taken where SHA256SUMS lists it, the old one otherwise`() {
        val version = "26.11.1-intercom.15"
        val selected = ReleaseSelector.select(listOf(aLatticeRelease(version, withManifest = false)), 2_026_110_134, false)!!
        val oldLine = "$A_SHA256  InterCom-Android-$version-arm64-v8a.apk\n"
        val newLine = "$A_SHA256  Lattice-Android-$version-arm64-v8a.apk\n"
        assertThat(ReleaseSelector.toCandidate(selected, null, oldLine + newLine, PACKAGE, 2_026_110_134).apkName)
            .isEqualTo("Lattice-Android-$version-arm64-v8a.apk")
        assertThat(ReleaseSelector.toCandidate(selected, null, oldLine, PACKAGE, 2_026_110_134).apkName)
            .isEqualTo("InterCom-Android-$version-arm64-v8a.apk")
    }

    @Test
    fun `a release with the new name alone is selected`() {
        val version = "26.11.1-intercom.16"
        val tag = "android-v$version"
        val release = aRelease(tag, assets = listOf(anAsset(tag, "Lattice-Android-$version-arm64-v8a.apk"), anAsset(tag, "android-update.json")))
        val selected = ReleaseSelector.select(listOf(release), 2_026_110_135, includePrereleases = false)!!
        val manifest = aManifest(version).copy(apk = "Lattice-Android-$version-arm64-v8a.apk")
        assertThat(ReleaseSelector.toCandidate(selected, manifest, null, PACKAGE, 2_026_110_135).apkName).isEqualTo(manifest.apk)
    }

    @Test
    fun `the files of the repository under either of its names count, and of no other`() {
        val version = "26.11.1-intercom.16"
        val tag = "android-v$version"
        fun releaseAt(prefix: String) = aRelease(
            tag,
            assets = listOf("Lattice-Android-$version-arm64-v8a.apk", "android-update.json").map { GitHubAsset(it, 1234, "$prefix$tag/$it") },
        )
        val renamed = "https://github.com/c4g7-dev/Lattice/releases/download/"
        assertThat(ReleaseSelector.DOWNLOAD_PREFIXES).containsExactly(renamed, "https://github.com/c4g7-dev/InterCom/releases/download/").inOrder()
        val selected = ReleaseSelector.select(listOf(releaseAt(renamed)), 2_026_110_135, includePrereleases = false)
        assertThat(selected?.apk?.downloadUrl).startsWith(renamed)
        assertThat(ReleaseSelector.isReleaseUrl("$renamed$tag/android-update.json")).isTrue()
        listOf(
            "https://github.com/c4g7-dev/Lattice-other/releases/download/",
            "https://github.com/someone/Lattice/releases/download/",
            "http://github.com/c4g7-dev/Lattice/releases/download/",
            "https://github.com.example.org/c4g7-dev/Lattice/releases/download/",
        ).forEach { prefix ->
            assertThat(ReleaseSelector.select(listOf(releaseAt(prefix)), 2_026_110_135, includePrereleases = false)).isNull()
            assertThat(ReleaseSelector.isReleaseUrl("$prefix$tag/android-update.json")).isFalse()
        }
    }

    /**
     * The rules of 26.11.1-intercom.14 and older, which are installed and cannot be changed: only files below the
     * repository's old name, the APK under the old name, and a manifest that names exactly that file. Since the
     * repository was renamed (after 26.11.1-intercom.20) GitHub gives the new name and those installs find nothing; a
     * release still has the layout they need, for one served under the old name.
     */
    @Test
    fun `a release with both names is still one that 26_11_1-intercom_14 accepts`() {
        val version = "26.11.1-intercom.15"
        val oldPrefix = "https://github.com/c4g7-dev/InterCom/releases/download/"
        val newPrefix = ReleaseSelector.DOWNLOAD_PREFIXES.first()
        val served = aLatticeRelease(version)
        val release = served.copy(assets = served.assets.map { it.copy(downloadUrl = it.downloadUrl.replace(newPrefix, oldPrefix)) })
        val manifest = aManifest(version)
        val oldName = "InterCom-Android-$version-arm64-v8a.apk"
        val assets = release.assets.filter { it.downloadUrl.startsWith(oldPrefix) }
        val apk = assets.firstOrNull { it.name == oldName }
        assertThat(apk).isNotNull()
        assertThat(assets.any { it.name == ReleaseSelector.MANIFEST_NAME }).isTrue()
        assertThat(manifest.apk).isEqualTo(apk!!.name)
        assertThat(manifest.versionName).isEqualTo(version)
        assertThat(manifest.versionCode).isGreaterThan(2_026_110_134L)
    }

    @Test
    fun `a release labelled lattice is taken, with the APK its manifest names, and not its bridge`() {
        val releases = listOf(aBridgeRelease("26.11.1-intercom.21"), aLatticeLabelledRelease("26.11.1-lattice.21"), aLatticeRelease("26.11.1-intercom.20"))
        listOf(releases, releases.reversed()).forEach { list ->
            val selected = ReleaseSelector.select(list, 2_026_110_140, includePrereleases = false)!!
            assertThat(selected.version.name).isEqualTo("26.11.1-lattice.21")
            assertThat(selected.apk.name).isEqualTo("Lattice-Android-26.11.1-lattice.21-arm64-v8a.apk")
            val manifest = aManifest("26.11.1-lattice.21").copy(apk = "Lattice-Android-26.11.1-lattice.21-arm64-v8a.apk")
            val candidate = ReleaseSelector.toCandidate(selected, manifest, null, PACKAGE, 2_026_110_140)
            assertThat(candidate.versionName).isEqualTo("26.11.1-lattice.21")
            assertThat(candidate.versionCode).isEqualTo(2_026_110_141L)
            assertThat(candidate.apkUrl).endsWith("/android-v26.11.1-lattice.21/Lattice-Android-26.11.1-lattice.21-arm64-v8a.apk")
        }
        // A manifest of the other label is not the release's.
        val selected = ReleaseSelector.select(releases, 2_026_110_140, includePrereleases = false)!!
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseSelector.toCandidate(selected, aManifest("26.11.1-intercom.21").copy(apk = selected.apk.name), null, PACKAGE, 2_026_110_140)
        }
    }

    @Test
    fun `neither a release nor its bridge is offered to the release itself, and the newest of a mixed list is taken`() {
        val releases = listOf(
            aBridgeRelease("26.11.1-intercom.22"),
            aLatticeLabelledRelease("26.11.1-lattice.21"),
            aLatticeLabelledRelease("26.11.1-lattice.22"),
            aBridgeRelease("26.11.1-intercom.21"),
            aLatticeRelease("26.11.1-intercom.20"),
        )
        assertThat(ReleaseSelector.select(releases, 2_026_110_142, includePrereleases = true)).isNull()
        assertThat(ReleaseSelector.select(releases.take(4).drop(1), 2_026_110_141, includePrereleases = true)?.version?.name).isEqualTo("26.11.1-lattice.22")
        listOf(2_026_110_139L, 2_026_110_140L, 2_026_110_141L).forEach { current ->
            assertThat(ReleaseSelector.select(releases, current, includePrereleases = false)?.version?.name).isEqualTo("26.11.1-lattice.22")
        }
        // A bridge alone, its release not seen yet, holds the same APK.
        assertThat(ReleaseSelector.select(listOf(aBridgeRelease("26.11.1-intercom.21")), 2_026_110_140, false)?.apk?.name)
            .isEqualTo("InterCom-Android-26.11.1-intercom.21-arm64-v8a.apk")
    }

    @Test
    fun `the notes count a release and its bridge once, as the release`() {
        val releases = listOf(
            aBridgeRelease("26.11.1-intercom.22").copy(body = "bridge 22"),
            aLatticeLabelledRelease("26.11.1-lattice.22").copy(body = "twenty-two"),
            aBridgeRelease("26.11.1-intercom.21").copy(body = "bridge 21"),
            aLatticeLabelledRelease("26.11.1-lattice.21").copy(body = "twenty-one"),
            aLatticeRelease("26.11.1-intercom.20").copy(body = "twenty"),
        )
        listOf(releases, releases.reversed()).forEach { list ->
            val notes = ReleaseSelector.notes(list, afterVersionCode = 2_026_110_139, upToVersionCode = 2_026_110_142, includePrereleases = false)
            assertThat(notes.map { it.versionName to it.notes }).containsExactly(
                "26.11.1-lattice.22" to "twenty-two",
                "26.11.1-lattice.21" to "twenty-one",
                "26.11.1-intercom.20" to "twenty",
            ).inOrder()
        }
    }

    /**
     * The rules of 26.11.1-intercom.15 to .20, which are installed and cannot be changed: tags
     * `android-v<yy.mm.n>-intercom.<revision>` alone, the APK under either name of the tag's version, the one the
     * manifest names, a manifest of the tag's version, and a version code above the installed one; Android then
     * checks the APK's version code against the manifest's. A release labelled `lattice` is nothing to them; its
     * bridge, as tools/android-release.sh publishes it, is the release they take, and the APK in it installs
     * 26.11.1-lattice.21.
     */
    @Test
    fun `a bridge is a release that 26_11_1-intercom_15 to _20 take, the release it leads to is none`() {
        val oldTag = Regex("""android-v(\d{2})\.(\d{1,2})\.(\d{1,2})-intercom\.(\d{1,2})""")
        val release = aLatticeLabelledRelease("26.11.1-lattice.21")
        val bridge = aBridgeRelease("26.11.1-intercom.21")
        assertThat(oldTag.matches(release.tagName)).isFalse()
        assertThat(oldTag.matches(bridge.tagName)).isTrue()
        val tagVersion = bridge.tagName.removePrefix("android-v")
        // As the script writes it: the bridge's name and file, the real APK's version code.
        val manifest = aManifest(tagVersion).copy(versionCode = InterComVersion.parse("26.11.1-lattice.21")!!.versionCode())
        val oldNames = listOf("Lattice-Android-$tagVersion-arm64-v8a.apk", "InterCom-Android-$tagVersion-arm64-v8a.apk")
        val apk = bridge.assets.firstOrNull { it.name == manifest.apk }
        assertThat(apk).isNotNull()
        assertThat(manifest.apk).isIn(oldNames)
        val prefixes = listOf("https://github.com/c4g7-dev/InterCom/releases/download/", "https://github.com/c4g7-dev/Lattice/releases/download/")
        assertThat(prefixes.any { apk!!.downloadUrl.startsWith(it) }).isTrue()
        assertThat(bridge.assets.any { it.name == ReleaseSelector.MANIFEST_NAME }).isTrue()
        assertThat(manifest.versionName).isEqualTo(tagVersion)
        listOf(2_026_110_135L, 2_026_110_139L, 2_026_110_140L).forEach { installed ->
            assertThat(manifest.versionCode).isGreaterThan(installed)
        }
        // And this version takes the bridge for what it is, should it be the only one it sees.
        val selected = ReleaseSelector.select(listOf(bridge), 2_026_110_140, includePrereleases = false)!!
        assertThat(ReleaseSelector.toCandidate(selected, manifest, null, PACKAGE, 2_026_110_140).versionCode).isEqualTo(2_026_110_141L)
    }

    @Test
    fun `the notes of an update are those of every release it skips, newest first`() {
        val releases = listOf(
            anAndroidRelease("26.11.1-intercom.5").copy(body = "five"),
            aRelease("v1.12.35-intercom.14").copy(body = "desktop"),
            anAndroidRelease("26.11.1-intercom.14").copy(body = "fourteen"),
            anAndroidRelease("26.11.1-intercom.7").copy(body = "seven"),
            anAndroidRelease("26.11.1-intercom.9", prerelease = true).copy(body = "nine, a pre-release"),
            anAndroidRelease("26.11.1-intercom.8", draft = true).copy(body = "a draft"),
            anAndroidRelease("26.11.1-intercom.6").copy(body = "  "),
            anAndroidRelease("26.11.2-intercom.1").copy(body = "newer than the update"),
        )
        val notes = ReleaseSelector.notes(releases, afterVersionCode = 2_026_110_125, upToVersionCode = 2_026_110_134, includePrereleases = false)
        assertThat(notes).containsExactly(
            ReleaseNote("26.11.1-intercom.14", 2_026_110_134, "fourteen"),
            ReleaseNote("26.11.1-intercom.7", 2_026_110_127, "seven"),
        ).inOrder()
        val withPrereleases = ReleaseSelector.notes(releases, 2_026_110_125, 2_026_110_134, includePrereleases = true)
        assertThat(withPrereleases.map { it.versionName }).containsExactly("26.11.1-intercom.14", "26.11.1-intercom.9", "26.11.1-intercom.7").inOrder()
    }

    @Test
    fun `the notes keep the day the release was published and its page, a page elsewhere is not kept`() {
        val page = "https://github.com/c4g7-dev/InterCom/releases/tag/android-v26.11.1-intercom.20"
        val releases = listOf(
            anAndroidRelease("26.11.1-intercom.20").copy(body = "twenty", publishedAt = "2026-12-05T18:04:11Z", htmlUrl = page),
            anAndroidRelease("26.11.1-intercom.19").copy(body = "nineteen", htmlUrl = "https://example.org/releases/19"),
        )
        val notes = ReleaseSelector.notes(releases, afterVersionCode = 2_026_110_128, upToVersionCode = 2_026_110_140, includePrereleases = false)
        assertThat(notes).containsExactly(
            ReleaseNote("26.11.1-intercom.20", 2_026_110_140, "twenty", publishedAt = "2026-12-05T18:04:11Z", releaseUrl = page),
            ReleaseNote("26.11.1-intercom.19", 2_026_110_139, "nineteen"),
        ).inOrder()
        // Without a page of its own, "Full release notes" opens the page of the release's tag.
        assertThat(ReleaseSelector.releasePage("26.11.1-intercom.19", "https://example.org/releases/19"))
            .isEqualTo("https://github.com/c4g7-dev/Lattice/releases/tag/android-v26.11.1-intercom.19")
        assertThat(ReleaseSelector.releasePage("26.11.1-intercom.20", page)).isEqualTo(page)
        assertThat(ReleaseSelector.releasePage("26.11.1-intercom.20", "https://github.com/c4g7-dev/Lattice/releases/tag/android-v26.11.1-intercom.20"))
            .isEqualTo("https://github.com/c4g7-dev/Lattice/releases/tag/android-v26.11.1-intercom.20")
    }
}

const val PACKAGE = "com.c4g7.intercom.android"
const val A_SHA256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

fun anAsset(tag: String, name: String, size: Long = 1234) = GitHubAsset(name, size, "${ReleaseSelector.DOWNLOAD_PREFIXES.first()}$tag/$name")

fun aRelease(
    tag: String,
    draft: Boolean = false,
    prerelease: Boolean = false,
    assets: List<GitHubAsset> = emptyList(),
) = GitHubRelease(tagName = tag, draft = draft, prerelease = prerelease, body = "Body", htmlUrl = null, assets = assets)

fun anAndroidRelease(
    versionName: String,
    draft: Boolean = false,
    prerelease: Boolean = false,
    withManifest: Boolean = true,
): GitHubRelease {
    val tag = "android-v$versionName"
    return aRelease(
        tag = tag,
        draft = draft,
        prerelease = prerelease,
        assets = listOfNotNull(
            anAsset(tag, "InterCom-Android-$versionName-arm64-v8a.apk"),
            anAsset(tag, "SHA256SUMS"),
            anAsset(tag, "android-update.json").takeIf { withManifest },
        ),
    )
}

/** A release from 26.11.1-intercom.15 on: the APK under both names, the old one first as GitHub lists by name. */
fun aLatticeRelease(versionName: String, withManifest: Boolean = true): GitHubRelease {
    val tag = "android-v$versionName"
    return aRelease(
        tag = tag,
        assets = listOfNotNull(
            anAsset(tag, "InterCom-Android-$versionName-arm64-v8a.apk"),
            anAsset(tag, "Lattice-Android-$versionName-arm64-v8a.apk"),
            anAsset(tag, "SHA256SUMS"),
            anAsset(tag, "android-update.json").takeIf { withManifest },
        ),
    )
}

/** A release labelled `lattice`, as tools/android-release.sh publishes it: the APK under the app's name alone. */
fun aLatticeLabelledRelease(versionName: String): GitHubRelease {
    val tag = "android-v$versionName"
    return aRelease(
        tag = tag,
        assets = listOf(
            anAsset(tag, "Lattice-Android-$versionName-arm64-v8a.apk"),
            anAsset(tag, "SHA256SUMS"),
            anAsset(tag, "android-update.json"),
        ),
    )
}

/** The bridge of a release labelled `lattice`: its APK under the tag of the same revision labelled `intercom`. */
fun aBridgeRelease(bridgeName: String): GitHubRelease {
    val tag = "android-v$bridgeName"
    return aRelease(
        tag = tag,
        assets = listOf(
            anAsset(tag, "InterCom-Android-$bridgeName-arm64-v8a.apk"),
            anAsset(tag, "SHA256SUMS"),
            anAsset(tag, "android-update.json"),
        ),
    )
}

fun aManifest(versionName: String, sha256: String = A_SHA256, size: Long = 1234) = UpdateManifest(
    packageName = PACKAGE,
    versionCode = InterComVersion.parse(versionName)!!.versionCode(),
    versionName = versionName,
    apk = "InterCom-Android-$versionName-arm64-v8a.apk",
    sha256 = sha256,
    size = size,
    abi = "arm64-v8a",
    minSdk = 24,
    notes = "Notes",
)
