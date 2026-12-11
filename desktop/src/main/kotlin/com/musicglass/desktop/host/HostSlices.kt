package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy

/**
 * State split (11 December 2026, docs/desktop/state-split-plan-2026-12-11.md): the part of the host state one region
 * shows. The region reads the returned [State], so it reruns only when [select]'s result changes (by `equals`), not on
 * every change to any of the snapshot's fields.
 */
@Composable
internal fun <T> rememberSlice(state: State<HostSnapshot>, vararg keys: Any?, select: (HostSnapshot) -> T): State<T> =
    remember(state, *keys) { derivedStateOf(structuralEqualityPolicy()) { select(state.value) } }

/** What the workspace's frame decides its layout from. */
internal data class WorkspaceFrame(
    val windowMode: WindowMode,
    val navigationEntry: NavEntry,
    val currentRoute: WorkspaceRoute,
    val playerOpen: Boolean,
    val navigationKeys: Set<String>,
    val initialized: Boolean,
    val signedIn: Boolean,
)

internal fun workspaceFrame(s: HostSnapshot) = WorkspaceFrame(s.windowMode, s.navigationEntry, s.currentRoute, s.playerOpen,
    s.navigationKeys, s.initialized, s.accountState is AccountState.SignedIn)
