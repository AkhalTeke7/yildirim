package com.pricealert.dossier.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp

/** A menu option that participates in the shared V3 focus/spotlight treatment. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpotlightDropdownMenuItem(
    index: Int,
    spotlight: MutableState<Int>,
    text: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(hovered, focused) {
        if (hovered || focused) spotlight.value = index
        else if (spotlight.value == index) spotlight.value = -1
    }
    val emphasized = spotlight.value == index || spotlight.value == -1
    val alpha by animateFloatAsState(if (emphasized) 1f else 0.42f, label = "dropdown-spotlight-alpha")
    val blur by animateDpAsState(if (emphasized) 0.dp else 2.6.dp, label = "dropdown-spotlight-blur")
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = Modifier
            .hoverable(interactions)
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer { this.alpha = alpha }
            .blur(blur),
    )
}
