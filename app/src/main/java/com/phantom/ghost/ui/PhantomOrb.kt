package com.phantom.ghost.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Compatibility entry point for call sites that only need the legacy loading flag.
 * The stateful implementation lives beside the active assistant UI in PhantomScreens.kt.
 */
@Composable
fun PhantomOrb(modifier: Modifier = Modifier, loading: Boolean = false) {
    PhantomOrb(
        size = 92.dp,
        state = if (loading) AgentState.THINKING else AgentState.IDLE,
        loading = loading,
        modifier = modifier
    )
}
