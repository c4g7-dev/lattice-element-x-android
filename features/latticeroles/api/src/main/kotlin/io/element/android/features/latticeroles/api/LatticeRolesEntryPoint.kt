/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.api

import io.element.android.libraries.architecture.SimpleFeatureEntryPoint

/**
 * Lattice: the Roles settings of the room in scope (a space, or a room that belongs to no space), as on the desktop: its
 * Discord-like roles to create, edit, reorder and delete, and who has each of them.
 */
fun interface LatticeRolesEntryPoint : SimpleFeatureEntryPoint
