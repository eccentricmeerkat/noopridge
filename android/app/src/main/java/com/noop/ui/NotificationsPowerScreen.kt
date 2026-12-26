package com.noop.ui

import androidx.compose.runtime.Composable

/** The Notifications route: the V2 board's list, with Wrist alerts and Power saving opening from it (RS-9). */
@Composable
fun NotificationsPowerScreen(vm: AppViewModel) {
    RidgeNotificationsHub(vm)
}
