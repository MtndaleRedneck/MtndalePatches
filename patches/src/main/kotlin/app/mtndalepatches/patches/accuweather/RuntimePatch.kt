package app.mtndalepatches.patches.accuweather

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import org.w3c.dom.Element

private const val EXTENSION = "app.mtndalepatches.extension.accuweather"
internal const val OPTIONS = "Lapp/mtndalepatches/extension/accuweather/Options;"

/** Runs [off] instead of the method while the switch [question] is on. */
internal fun MutableMethod.unlessOff(question: String, off: String) {
    requireLocals(1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $OPTIONS->$question()Z
            move-result v0
            if-eqz v0, :stock
            $off
        """,
        ExternalLabel("stock", getInstruction(0)),
    )
}

private val startupProvider = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { document ->
            val android = "http://schemas.android.com/apk/res/android"
            val provider = document.createElement("provider")
            provider.setAttributeNS(android, "android:name", "$EXTENSION.Startup")
            provider.setAttributeNS(android, "android:authorities", document.documentElement.getAttribute("package") + ".mtndale.start")
            provider.setAttributeNS(android, "android:exported", "false")
            // Before Firebase's own provider, which asks whether it may collect.
            provider.setAttributeNS(android, "android:initOrder", "10000")
            (document.getElementsByTagName("application").item(0) as Element).appendChild(provider)
        }
    }
}

/** The code behind the switches. Every patch with a switch depends on it. */
internal val accuWeatherRuntime = bytecodePatch {
    dependsOn(startupProvider, storedDex)
    extendWith("extensions/accuweather.mpe")
}
