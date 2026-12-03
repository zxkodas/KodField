package app.kod.field

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Entry point for the iOS app (the Xcode wrapper comes in M8). */
fun MainViewController(): UIViewController = ComposeUIViewController { App() }
