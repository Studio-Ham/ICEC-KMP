package com.studioham.icec.navigation

/**
 * How the iOS 26 native host treats a back swipe on a screen. The app picks one per screen (UX-057). The Compose host
 * ignores it: Navigation 3 and the screen's own back handler decide there.
 */
enum class BackGesture {
    /** The screen's `NavigationBackHandler` takes the edge swipe. It asks, closes or blocks. No native pop. */
    Screen,

    /** The edge swipe pops natively. */
    Edge,

    /** The edge swipe and iOS 26's full-screen swipe both pop natively. */
    EdgeAndFullScreen,
}
