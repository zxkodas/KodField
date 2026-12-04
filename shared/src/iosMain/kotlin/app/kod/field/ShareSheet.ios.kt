@file:OptIn(ExperimentalForeignApi::class)

package app.kod.field

import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

/** Shows the system share sheet for the given items (NSURL, String...). */
internal fun presentShareSheet(items: List<Any>) {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
    var top: UIViewController = root
    while (true) top = top.presentedViewController ?: break
    val sheet = UIActivityViewController(activityItems = items, applicationActivities = null)
    sheet.popoverPresentationController?.sourceView = top.view
    top.presentViewController(sheet, animated = true, completion = null)
}
