package com.studioham.icec.designsystem

/**
 * True where the system offers a back button or gesture that users expect to always work (Android). iOS has only the
 * edge swipe, which a screen may ignore when an accidental swipe would lose work (UX-059).
 */
expect val hasSystemBack: Boolean
