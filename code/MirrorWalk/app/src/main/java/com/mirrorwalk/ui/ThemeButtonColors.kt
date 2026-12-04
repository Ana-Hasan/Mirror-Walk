package com.mirrorwalk.ui

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/** Keeps text-only and outlined controls readable on light surfaces while filled actions stay neon. */
@Composable
fun mirrorTextButtonColors() = ButtonDefaults.textButtonColors(
    contentColor = MaterialTheme.colorScheme.secondary
)

@Composable
fun mirrorOutlinedButtonColors() = ButtonDefaults.outlinedButtonColors(
    contentColor = MaterialTheme.colorScheme.secondary
)
