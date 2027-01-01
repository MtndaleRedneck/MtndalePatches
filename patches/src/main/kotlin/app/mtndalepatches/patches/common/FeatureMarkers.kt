package app.mtndalepatches.patches.common

import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

internal const val SWIFTKEY_CLIPBOARD_CONFIG = "app.mtndalepatches.enabled.swiftkey.clipboard"
internal const val SWIFTKEY_AI_CONFIG = "app.mtndalepatches.enabled.swiftkey.ai"
internal const val SWIFTKEY_PASSWORD_CONFIG = "app.mtndalepatches.enabled.swiftkey.password"
internal const val SWIFTKEY_TELEMETRY_CONFIG = "app.mtndalepatches.enabled.swiftkey.telemetry"
internal const val SWIFTKEY_PANEL_CONFIG = "app.mtndalepatches.enabled.swiftkey.panel"
internal const val SWIFTKEY_GLASS_CONFIG = "app.mtndalepatches.enabled.swiftkey.glass"
internal const val SWIFTKEY_SAVE_WORD_CONFIG = "app.mtndalepatches.enabled.swiftkey.saveword"
internal const val SWIFTKEY_UNDO_REDO_CONFIG = "app.mtndalepatches.enabled.swiftkey.undoredo"
internal const val SWIFTKEY_VOICE_CONFIG = "app.mtndalepatches.enabled.swiftkey.voice"
internal const val GITHUB_HOME_CONFIG = "app.mtndalepatches.enabled.github.home"
internal const val GITHUB_ZOOM_CONFIG = "app.mtndalepatches.enabled.github.zoom"
internal const val GITHUB_DIM_CONFIG = "app.mtndalepatches.enabled.github.dim"

internal const val GITHUB_HAPTICS_CONFIG = "app.mtndalepatches.enabled.github.haptics"

internal const val GITHUB_BACKUP_CONFIG = "app.mtndalepatches.enabled.github.backup"

/** Fixed non-permission marker; only the patch that owns a switch can add its marker. */
internal fun featureMarker(marker: String) = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val app = doc.getElementsByTagName("application").item(0) as Element
            val entries = app.getElementsByTagName("meta-data")
            check((0 until entries.length).none { (entries.item(it) as Element).getAttributeNS(android, "name") == marker }) {
                "Feature markers: the app's code is not as expected ((0 until entries.length).none { (entries.item(it) as Element).getAttributeNS(android, \"name\") == marker })"
            }
            app.appendChild(doc.createElement("meta-data").apply {
                setAttributeNS(android, "android:name", marker)
                setAttributeNS(android, "android:value", "true")
            })
        }
    }
}
