import extension.WhatsNewPictureTask
import extension.setupDependencyInjection
import extension.testCommonDependencies

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

plugins {
    id("io.element.android-compose-library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.element.android.features.intercomupdate.impl"
}

setupDependencyInjection()

// Lattice: the picture of "What's new" for this version, from the main repository's CHANGELOG.md and docs/images (see
// WhatsNewPictureTask). The repository is the parent of this one, where it is its submodule; a build can name another
// with -Plattice.whatsNewRepository=<path>, absolute or relative to this repository. Without one nothing is bundled.
val whatsNewRepository: File = rootDir.resolve(providers.gradleProperty("lattice.whatsNewRepository").getOrElse("..")).normalize()
val bundleWhatsNewPicture = tasks.register<WhatsNewPictureTask>("bundleWhatsNewPicture") {
    versionName.set(Versions.VERSION_NAME)
    changelog.from(whatsNewRepository.resolve("CHANGELOG.md"))
    images.from(fileTree(whatsNewRepository.resolve("docs/images")) { include("*") })
    outputDirectory.set(layout.buildDirectory.dir("generated/lattice/whatsNewPicture"))
}
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleWhatsNewPicture, WhatsNewPictureTask::outputDirectory)
    }
}

dependencies {
    api(projects.features.intercomupdate.api)
    implementation(projects.features.call.api)
    implementation(projects.features.enterprise.api)
    implementation(projects.libraries.architecture)
    implementation(projects.libraries.core)
    implementation(projects.libraries.designsystem)
    implementation(projects.libraries.di)
    implementation(projects.libraries.preferences.api)
    implementation(projects.libraries.uiStrings)
    implementation(projects.libraries.workmanager.api)
    implementation(projects.services.toolbox.api)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.workmanager.runtime)
    implementation(libs.serialization.json)
    implementation(platform(libs.network.okhttp.bom))
    implementation(libs.network.okhttp)

    testCommonDependencies(libs)
    testImplementation(libs.coroutines.core)
    testImplementation(projects.libraries.matrix.test)
    testImplementation(projects.services.toolbox.test)
}
