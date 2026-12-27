package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

internal val SWIFTKEY = Compatibility(
    name = "Microsoft SwiftKey Keyboard",
    packageName = "com.touchtype.swiftkey",
    apkFileType = ApkFileType.APK,
    appIconColor = 0x0078D4,
    signatures = setOf("0ad0088dfb347a8a515f2d13b17a561d5c3f9773438a207241bae7483c99b76f"),
    // One tested universal APK, with the same code for all ABIs in the catalog.
    targets = listOf(AppTarget("9.13.21.4", 1236598848, minSdk = 26)),
)

internal const val SWIFTKEY_RUNTIME = "Lapp/mtndalepatches/extension/swiftkey"
