package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import org.w3c.dom.Element

private val settingsActivity = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val app = doc.getElementsByTagName("application").item(0) as Element
            val activity = doc.createElement("activity")
            val android = "http://schemas.android.com/apk/res/android"
            activity.setAttributeNS(android, "android:name", "app.mtndalepatches.extension.swiftkey.PatchSettingsActivity")
            activity.setAttributeNS(android, "android:exported", "false")
            activity.setAttributeNS(android, "android:label", "Mtndale Patches")
            activity.setAttributeNS(android, "android:theme", "@android:style/Theme.Material.Light.NoActionBar")
            app.appendChild(activity)
            val backup = doc.createElement("activity")
            backup.setAttributeNS(android, "android:name", "app.mtndalepatches.extension.swiftkey.SwiftKeySettingsBackup")
            backup.setAttributeNS(android, "android:exported", "false")
            backup.setAttributeNS(android, "android:label", "Import / export settings")
            backup.setAttributeNS(android, "android:theme", "@android:style/Theme.Material.Light.NoActionBar")
            app.appendChild(backup)
            val manifest = doc.documentElement
            val queries = manifest.getElementsByTagName("queries").item(0) as? Element
                ?: doc.createElement("queries").also { manifest.insertBefore(it, app) }
            val packages = queries.getElementsByTagName("package")
            if ((0 until packages.length).none {
                (packages.item(it) as Element).getAttributeNS(android, "name") == "app.morphe.manager"
            }) {
                queries.appendChild(doc.createElement("package").apply {
                    setAttributeNS(android, "android:name", "app.morphe.manager")
                })
            }
        }
    }
}

private object HomePreferences : Fingerprint(
    definingClass = "Lcom/touchtype/materialsettingsx/HomeScreenFragment;",
    // The fragment's one method with this signature, its onCreatePreferences under a scrambled name.
    parameters = listOf("Ljava/lang/String;", "Landroid/os/Bundle;"),
    returnType = "V",
)

private object StockSettingsMenu : Fingerprint(
    definingClass = "Lcom/touchtype/materialsettingsx/NavigationActivity;",
    name = "onCreateOptionsMenu",
    parameters = listOf("Landroid/view/Menu;"),
    returnType = "Z",
)

private object StockSettingsContext : Fingerprint(
    definingClass = "Landroidx/appcompat/app/AppCompatActivity;",
    name = "attachBaseContext",
    parameters = listOf("Landroid/content/Context;"),
    returnType = "V",
)

@Suppress("unused")
val swiftKeyPatchSettings = patch(
    description = "Adds Mtndale Patches to SwiftKey settings.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(settingsActivity)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val home = HomePreferences.method
        val last = home.implementation!!.instructions.withIndex().last()
        check(last.value.opcode == Opcode.RETURN_VOID)
        // The method's last loop jumps to this return. Replace the return itself, so that jump lands on
        // the call; inserting in front of it would leave the call where nothing reaches it.
        home.replaceInstruction(last.index, """
            invoke-static/range {p0 .. p0}, $SWIFTKEY_RUNTIME/SettingsHooks;->installSettingsEntry(Ljava/lang/Object;)V
        """.trimIndent())
        home.addInstructions(last.index + 1, "return-void")
        StockSettingsMenu.method.addInstructions(0, """
            invoke-static/range {p0 .. p1}, $SWIFTKEY_RUNTIME/SettingsHooks;->addThemeItem(Landroid/app/Activity;Landroid/view/Menu;)V
        """.trimIndent())
        StockSettingsContext.method.addInstructions(0, """
            invoke-static/range {p0 .. p1}, $SWIFTKEY_RUNTIME/SettingsHooks;->wrapSettingsContext(Landroid/app/Activity;Landroid/content/Context;)Landroid/content/Context;
            move-result-object p1
        """.trimIndent())
    }
}
