package app.mtndalepatches.patches.common

import app.mtndalepatches.patches.github.GITHUB_ANDROID
import app.mtndalepatches.patches.swiftkey.SWIFTKEY
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

private val crashProvider = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val app = doc.getElementsByTagName("application").item(0) as Element
            val provider = doc.createElement("provider")
            provider.setAttributeNS(android, "android:name", "app.mtndalepatches.extension.settings.CrashReporter")
            provider.setAttributeNS(android, "android:authorities", doc.documentElement.getAttribute("package") + ".mtndale.crash")
            provider.setAttributeNS(android, "android:exported", "false")
            app.appendChild(provider)
        }
    }
}

private const val NAME = "Crash reports"
private const val DESCRIPTION = "Shows the crash details after the app closes unexpectedly."

@Suppress("unused")
val githubCrashReports = patch(name = NAME, description = DESCRIPTION, default = true) {
    compatibleWith(GITHUB_ANDROID)
    category("Feedback and updates")
    dependsOn(crashProvider)
    extendWith("extensions/github.mpe")
}

@Suppress("unused")
val swiftKeyCrashReports = patch(name = NAME, description = DESCRIPTION, default = true) {
    compatibleWith(SWIFTKEY)
    category("Feedback and updates")
    dependsOn(crashProvider)
    extendWith("extensions/swiftkey.mpe")
}
