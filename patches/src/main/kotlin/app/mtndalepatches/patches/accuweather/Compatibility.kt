package app.mtndalepatches.patches.accuweather

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

internal val ACCUWEATHER = Compatibility(
    name = "AccuWeather",
    packageName = "com.accuweather.android",
    apkFileType = ApkFileType.APKS,
    appIconColor = 0xF05514,
    signatures = setOf("46120af63fcc75ca5844d181a87c66e284cb0e1d6b7f7fa56d3254720ba68e02"),
    // Hooks are matched by behavior, so newer versions may be tried; these are the ones tested.
    targets = listOf(
        AppTarget("21.2.3-1-rc", 210203001, minSdk = 29),
        AppTarget(version = null, isExperimental = true),
    ),
)
