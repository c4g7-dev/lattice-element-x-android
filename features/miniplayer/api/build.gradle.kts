import extension.testCommonDependencies

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */
plugins {
    // MiniPlayerHost draws the player, so this module carries a composable.
    id("io.element.android-compose-library")
}

android {
    namespace = "io.element.android.features.miniplayer.api"
}

dependencies {
    implementation(projects.libraries.matrix.api)
    implementation(libs.coroutines.core)

    testCommonDependencies(libs)
}
