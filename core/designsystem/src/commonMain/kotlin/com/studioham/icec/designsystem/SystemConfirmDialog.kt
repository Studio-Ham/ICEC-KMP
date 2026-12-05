package com.studioham.icec.designsystem

import androidx.compose.runtime.Composable

/**
 * The system's own confirmation while this is in composition: on iOS 26+ a dark alert with a destructive [confirmLabel]
 * and a cancel [cancelLabel] (UX-057). Call it only when [isLiquidGlassAvailable]; elsewhere it shows nothing and the
 * caller draws its Compose dialog.
 */
@Composable
expect fun SystemConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
)
