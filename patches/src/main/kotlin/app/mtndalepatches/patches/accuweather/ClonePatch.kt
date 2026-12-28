package app.mtndalepatches.patches.accuweather

import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.stringOption
import org.w3c.dom.Element

private const val STOCK = "com.accuweather.android"
private const val ANDROID = "http://schemas.android.com/apk/res/android"

@Suppress("unused")
val accuWeatherClone = resourcePatch(
    name = "Clone",
    description = "Installs as a second copy next to the original. Cannot sign into your AccuWeather account.",
    default = false,
) {
    compatibleWith(ACCUWEATHER)

    val suffix by stringOption(
        key = "cloneId",
        default = "clone",
        title = "Clone ID",
        description = "Leave as is for one clone. For another copy, use a new ID such as clone2.",
        required = true,
    ) { it != null && it.matches(Regex("[a-z][a-z0-9_]*")) }
    val label by stringOption(
        key = "cloneName",
        default = "AccuWeather Clone",
        title = "App name",
        description = "The name shown in the app list.",
        required = true,
    ) { !it.isNullOrBlank() }


    // Runs after every other patch, so screens and providers they add are renamed too.
    finalize {
        val clone = "$STOCK.${suffix!!}"
        document("AndroidManifest.xml").use { document ->
            document.documentElement.setAttribute("package", clone)
            fun all(tag: String) = document.getElementsByTagName(tag).let { list ->
                (0 until list.length).map { list.item(it) as Element }
            }
            // Android refuses to install two apps that claim the same provider or permission.
            fun renamed(name: String) =
                if (name == STOCK || name.startsWith("$STOCK.")) clone + name.removePrefix(STOCK) else "${clone}_$name"
            val declared = all("permission").map { it.getAttributeNS(ANDROID, "name") }.toSet()
            (all("permission") + all("uses-permission")).forEach {
                val name = it.getAttributeNS(ANDROID, "name")
                if (name in declared) it.setAttributeNS(ANDROID, "android:name", renamed(name))
            }
            all("provider").forEach { provider ->
                val authorities = provider.getAttributeNS(ANDROID, "authorities")
                if (authorities.isEmpty()) return@forEach
                check(!authorities.startsWith("@")) { "AccuWeather: a provider address moved into a resource" }
                provider.setAttributeNS(ANDROID, "android:authorities", authorities.split(';').joinToString(";", transform = ::renamed))
            }
            all("application").single().setAttributeNS(ANDROID, "android:label", label!!)
            (all("activity") + all("activity-alias")).filter { activity ->
                val categories = activity.getElementsByTagName("category")
                (0 until categories.length).any {
                    (categories.item(it) as Element).getAttributeNS(ANDROID, "name") == "android.intent.category.LAUNCHER"
                }
            }.forEach { it.setAttributeNS(ANDROID, "android:label", label!!) }
        }
    }
}
