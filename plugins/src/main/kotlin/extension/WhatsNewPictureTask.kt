/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package extension

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.IgnoreEmptyDirectories
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Lattice: the picture of "What's new" for the release being built, so that the app shows it after an update without
 * loading anything from the network (features/intercomupdate, `AssetWhatsNewPictureSource`).
 *
 * It reads the `## Android <version>` section of the main repository's CHANGELOG.md (the release's notes), takes the
 * first picture outside code blocks, and where its address is an https one ending in `docs/images/<file>` and that file
 * is in the repository, copies it to `whats-new/<file>` of [outputDirectory], beside `whats-new/picture.json`:
 * `{"version": …, "file": …, "alt": …}`. Where there is no changelog (the app built on its own), no section for the
 * version, no picture in it or no such file, it bundles nothing and says so, and the build goes on: the dialog then
 * shows a band with Lattice's mark. The desktop does the same in `apps/desktop/intercom/whats-new-picture.sh`.
 */
@DisableCachingByDefault(because = "Copies one picture")
abstract class WhatsNewPictureTask : DefaultTask() {
    /** e.g. `26.11.1-intercom.20`. */
    @get:Input
    abstract val versionName: Property<String>

    /** The repository's CHANGELOG.md; it may be missing. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val changelog: ConfigurableFileCollection

    /** The files of the repository's docs/images; there may be none. */
    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val images: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun bundle() {
        val out = outputDirectory.get().asFile.resolve(DIRECTORY)
        out.deleteRecursively()
        val version = versionName.get()
        val notes = changelog.files.firstOrNull { it.isFile }?.readLines()
        if (notes == null) return say("no CHANGELOG.md, none bundled")
        val picture = firstPicture(section(notes, version)) ?: return say("no picture in the notes of Android $version, none bundled")
        val file = DOCS_IMAGE.matchEntire(picture.second)?.groupValues?.get(1)
            ?: return say("the first picture of Android $version (${picture.second}) is not one of docs/images, none bundled")
        val image = images.files.firstOrNull { it.name == file && it.isFile } ?: return say("docs/images/$file is not there, none bundled")
        out.mkdirs()
        image.copyTo(out.resolve(file), overwrite = true)
        out.resolve("picture.json").writeText("""{"version":${json(version)},"file":${json(file)},"alt":${json(picture.first)}}""" + "\n")
        say("docs/images/$file for Android $version")
    }

    private fun say(message: String) = logger.lifecycle("What's new picture: $message")

    /** The lines of the `## Android <version>` section, without its heading, as tools/android-release.sh takes them. */
    private fun section(lines: List<String>, version: String): List<String> {
        val start = lines.indexOf("## Android $version")
        if (start < 0) return emptyList()
        val after = lines.drop(start + 1)
        return after.takeWhile { !it.startsWith("## ") }
    }

    /** The alt text and the address of the first picture outside code blocks. */
    private fun firstPicture(lines: List<String>): Pair<String, String>? {
        var fenced = false
        for (line in lines) {
            if (FENCE.containsMatchIn(line)) {
                fenced = !fenced
                continue
            }
            if (fenced) continue
            PICTURE.find(line)?.let { return it.groupValues[1].trim() to it.groupValues[2] }
        }
        return null
    }

    private fun json(text: String): String = buildString {
        append('"')
        for (c in text) {
            when {
                c == '"' || c == '\\' -> append('\\').append(c)
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
        append('"')
    }

    private companion object {
        /** Where the picture goes among the app's assets. */
        const val DIRECTORY = "whats-new"
        val FENCE = Regex("""^\s{0,3}(```|~~~)""")

        /** `![alt](address)`, the address maybe in angle brackets and with a title. */
        val PICTURE = Regex("""!\[([^\]]*)]\(\s*<?([^\s)>]+)>?(?:\s+"[^"]*")?\s*\)""")

        /** A picture of the repository's docs/images, as the changelog links it, and nothing else. */
        val DOCS_IMAGE = Regex(
            """^https://[^?#]*/docs/images/([A-Za-z0-9][A-Za-z0-9._-]*\.(?:png|jpe?g|webp|gif))(?:[?#].*)?$""",
            RegexOption.IGNORE_CASE,
        )
    }
}
