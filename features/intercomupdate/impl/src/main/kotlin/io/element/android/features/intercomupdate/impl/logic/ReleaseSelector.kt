/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

/** A release picked from the list, before its `android-update.json` or `SHA256SUMS` has been read. */
data class SelectedRelease(
    val version: InterComVersion,
    val release: GitHubRelease,
    /** The APK under the name this version prefers, `Lattice-Android-…` where the release has it. */
    val apk: GitHubAsset,
    val manifest: GitHubAsset?,
    val sha256Sums: GitHubAsset?,
    /** The same APK under its other names in the release, see [ReleaseSelector.apkNames]. */
    val otherApks: List<GitHubAsset> = emptyList(),
)

object ReleaseSelector {
    const val MANIFEST_NAME = "android-update.json"
    const val SHA256SUMS_NAME = "SHA256SUMS"
    const val ABI = "arm64-v8a"

    /**
     * Every file of a release is downloaded from below one of these, and from nowhere else. The releases are in
     * `c4g7-dev/Lattice`, called `c4g7-dev/InterCom` up to 26.11.1-intercom.20. GitHub's API names a renamed
     * repository's files by its new name, which 26.11.1-intercom.15 and newer accept; the old name stays accepted for
     * addresses kept from before.
     */
    val DOWNLOAD_PREFIXES = listOf(
        "https://github.com/c4g7-dev/Lattice/releases/download/",
        "https://github.com/c4g7-dev/InterCom/releases/download/",
    )

    /** Whether [url] is a file of a release of this app. */
    fun isReleaseUrl(url: String): Boolean = DOWNLOAD_PREFIXES.any { url.startsWith(it) }

    /** The pages of the releases, under either name of the repository (see [DOWNLOAD_PREFIXES]). */
    private val RELEASE_PAGE_PREFIXES = listOf(
        "https://github.com/c4g7-dev/Lattice/releases/",
        "https://github.com/c4g7-dev/InterCom/releases/",
    )

    /** Whether [url] is the page of a release of this app, which "Full release notes" may open. */
    fun isReleasePage(url: String): Boolean = RELEASE_PAGE_PREFIXES.any { url.startsWith(it) }

    /** The page of the release [versionName]: the one GitHub gave with its notes, else the page of its tag. */
    fun releasePage(versionName: String, url: String? = null): String {
        return url?.takeIf(::isReleasePage) ?: "${RELEASE_PAGE_PREFIXES.first()}tag/${InterComVersion.TAG_PREFIX}$versionName"
    }

    /**
     * The newest release of Lattice for Android that is newer than [currentVersionCode], or null.
     *
     * Only tags `android-v<version>` count, of either label, which leaves out the desktop's releases (`v<version>`) of
     * the same repository; of a release and its bridge (the same revision labelled `intercom`), the release. Drafts
     * never count, pre-releases only with [includePrereleases]. A release must carry the arm64-v8a APK and something
     * to check it against.
     */
    fun select(
        releases: List<GitHubRelease>,
        currentVersionCode: Long,
        includePrereleases: Boolean,
    ): SelectedRelease? {
        return releases
            .asSequence()
            .filter { !it.draft && (includePrereleases || !it.prerelease) }
            .mapNotNull { release -> InterComVersion.parseTag(release.tagName)?.let { toSelected(it, release) } }
            .filter { it.version.versionCode() > currentVersionCode }
            .maxByOrNull { it.version }
    }

    private fun toSelected(version: InterComVersion, release: GitHubRelease): SelectedRelease? {
        val assets = release.assets.filter { isReleaseUrl(it.downloadUrl) }
        val apks = apkNames(version).mapNotNull { name -> assets.firstOrNull { it.name == name } }
        val apk = apks.firstOrNull() ?: return null
        val manifest = assets.firstOrNull { it.name == MANIFEST_NAME }
        val sums = assets.firstOrNull { it.name == SHA256SUMS_NAME }
        if (manifest == null && sums == null) return null
        return SelectedRelease(version, release, apk, manifest, sums, otherApks = apks.drop(1))
    }

    /**
     * The notes of the Android releases above [afterVersionCode] and up to [upToVersionCode], newest first: what an
     * update from the one to the other brings. Releases without notes are left out, and at most [MAX_NOTES] are kept.
     * Of a release and its bridge, which have the same version code, the release's are kept.
     */
    fun notes(
        releases: List<GitHubRelease>,
        afterVersionCode: Long,
        upToVersionCode: Long,
        includePrereleases: Boolean,
    ): List<ReleaseNote> {
        return releases
            .asSequence()
            .filter { !it.draft && (includePrereleases || !it.prerelease) }
            .mapNotNull { release -> InterComVersion.parseTag(release.tagName)?.let { it to release } }
            .filter { (version, _) -> version.versionCode() in afterVersionCode + 1..upToVersionCode }
            .sortedByDescending { it.first }
            .distinctBy { it.first.versionCode() }
            .map { (version, release) ->
                ReleaseNote(
                    versionName = version.name,
                    versionCode = version.versionCode(),
                    notes = release.body.orEmpty().take(MAX_NOTE_LENGTH),
                    publishedAt = release.publishedAt,
                    releaseUrl = release.htmlUrl?.takeIf(::isReleasePage),
                )
            }
            .filter { it.notes.isNotBlank() }
            .take(MAX_NOTES)
            .toList()
    }

    const val MAX_NOTES = 8
    const val MAX_NOTE_LENGTH = 6000

    /**
     * The names a release's APK may have, the preferred first. The releases from 26.11.1-intercom.15 to .20 carry the
     * same file under both: `Lattice-Android-…`, and `InterCom-Android-…`, the only name 26.11.1-intercom.14 and older
     * look for, which is also the one their `android-update.json` states. Older releases have the second alone. The
     * releases labelled `lattice` have the first alone; their bridges the second, as the versions they are for know.
     */
    fun apkNames(version: InterComVersion) = listOf(
        "Lattice-Android-${version.name}-$ABI.apk",
        "InterCom-Android-${version.name}-$ABI.apk",
    )

    /**
     * Joins a selected release with its [manifest] (preferred) or the text of its `SHA256SUMS`.
     *
     * @throws IllegalArgumentException when what the release says about itself does not fit together.
     */
    fun toCandidate(
        selected: SelectedRelease,
        manifest: UpdateManifest?,
        sha256Sums: String?,
        packageName: String,
        currentVersionCode: Long,
    ): UpdateCandidate {
        val apks = listOf(selected.apk) + selected.otherApks
        val apk: GitHubAsset
        val versionCode: Long
        val sha256: String
        if (manifest != null) {
            require(manifest.schema == 1) { "android-update.json has schema ${manifest.schema}, this version reads 1" }
            require(manifest.packageName == packageName) { "android-update.json is for ${manifest.packageName}" }
            // The file the manifest names is the one its size and checksum are of, so that one is downloaded.
            apk = requireNotNull(apks.firstOrNull { it.name == manifest.apk }) {
                "android-update.json names ${manifest.apk}, the release has ${apks.joinToString { it.name }}"
            }
            require(manifest.versionName == selected.version.name) {
                "android-update.json is for ${manifest.versionName}, the tag for ${selected.version.name}"
            }
            versionCode = manifest.versionCode
            sha256 = manifest.sha256
        } else {
            versionCode = selected.version.versionCode()
            val listed = apks.firstNotNullOfOrNull { asset -> sha256Sums?.let { Sha256.findInSums(it, asset.name) }?.let { asset to it } }
            val (listedApk, listedSha256) = requireNotNull(listed) { "SHA256SUMS has no line for ${selected.apk.name}" }
            apk = listedApk
            sha256 = listedSha256
        }
        require(versionCode > currentVersionCode) { "version code $versionCode is not newer than $currentVersionCode" }
        require(Sha256.isHex(sha256)) { "not a SHA-256: $sha256" }
        return UpdateCandidate(
            versionName = selected.version.name,
            versionCode = versionCode,
            apkName = apk.name,
            apkUrl = apk.downloadUrl,
            apkSize = manifest?.size?.takeIf { it > 0 } ?: apk.size,
            sha256 = sha256.lowercase(),
            notes = manifest?.notes?.takeIf { it.isNotBlank() } ?: selected.release.body.orEmpty(),
            releaseUrl = selected.release.htmlUrl,
            minSdk = manifest?.minSdk,
        )
    }
}
