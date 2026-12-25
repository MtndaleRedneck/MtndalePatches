package app.mtndalepatches.patches.github

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.SupportedAbi

internal val GITHUB_ANDROID = Compatibility(
    name = "GitHub",
    packageName = "com.github.android",
    apkFileType = ApkFileType.XAPK,
    signatures = setOf("df08c9f2d809189d9d506497c15745a7395a41536efb433e3aee1aedbe11b261"),
    targets = listOf(AppTarget(
        version = "1.289.1",
        versionCodes = mapOf(SupportedAbi.ARM64_V8A to 961),
        isExperimental = true,
        minSdk = 32,
        description = "Experimental: ARM64 build 961 only. Installed split behavior is not yet verified.",
    )),
)
