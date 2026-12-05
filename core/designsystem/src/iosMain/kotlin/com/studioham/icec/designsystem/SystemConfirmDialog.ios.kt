package com.studioham.icec.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleCancel
import platform.UIKit.UIAlertActionStyleDestructive
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIUserInterfaceStyle

@Composable
actual fun SystemConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val host = LocalUIViewController.current
    val confirm by rememberUpdatedState(onConfirm)
    val cancel by rememberUpdatedState(onCancel)
    DisposableEffect(host, title, message, confirmLabel, cancelLabel) {
        var answered = false
        val alert = UIAlertController.alertControllerWithTitle(title, message, UIAlertControllerStyleAlert)
        alert.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
        alert.addAction(
            UIAlertAction.actionWithTitle(cancelLabel, UIAlertActionStyleCancel) {
                answered = true
                cancel()
            },
        )
        alert.addAction(
            UIAlertAction.actionWithTitle(confirmLabel, UIAlertActionStyleDestructive) {
                answered = true
                confirm()
            },
        )
        host.presentViewController(alert, animated = true, completion = null)
        // The state closed the dialog some other way (a route exit, a disposal): take the alert down with it.
        onDispose { if (!answered) alert.dismissViewControllerAnimated(true, completion = null) }
    }
}
