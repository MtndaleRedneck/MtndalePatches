package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.implement
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import org.w3c.dom.Element

private const val PREFERENCE = "Landroidx/preference/Preference;"
private const val SCREEN = "Landroidx/preference/PreferenceScreen;"
private const val BRIDGES = "$SWIFTKEY_RUNTIME/SettingsBridges"
private const val OBJECT = "Ljava/lang/Object;"
private const val CHARS = "Ljava/lang/CharSequence;"
private const val DRAWABLE = "Landroid/graphics/drawable/Drawable;"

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
    dependsOn(settingsActivity, swiftKeyKeyFeedback)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val home = HomePreferences.method
        val last = home.implementation!!.instructions.withIndex().last()
        check(last.value.opcode == Opcode.RETURN_VOID) {
            "Settings: the app's code is not as expected (last.value.opcode == Opcode.RETURN_VOID)"
        }
        // The method's last loop jumps to this return. Replace the return itself, so that jump lands on
        // the call; inserting in front of it would leave the call where nothing reaches it.
        home.replaceInstruction(last.index, """
            invoke-static/range {p0 .. p0}, $SWIFTKEY_RUNTIME/SettingsHooks;->installSettingsEntry(Ljava/lang/Object;)V
        """.trimIndent())
        home.addInstructions(last.index + 1, "return-void")
        // The extension builds the settings row itself; give it the names this SwiftKey's preference library uses.
        fun Method.types() = parameterTypes.map(CharSequence::toString)
        fun Method.fields() = implementation!!.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference as? FieldReference
        }
        val preference = classDefBy(PREFERENCE)
        val group = classDefBy("Landroidx/preference/PreferenceGroup;")
        // The click listener: the interface that is only told which preference was tapped.
        val listener = preference.fields.single { field ->
            classDefByOrNull(field.type)?.methods?.toList()?.singleOrNull()
                ?.let { it.returnType == "V" && it.types() == listOf(PREFERENCE) } == true
        }
        // The manager holds the screen, and the settings fragment's library parent holds the manager.
        val manager = preference.fields.single { field ->
            classDefByOrNull(field.type)?.fields?.any { it.type == SCREEN } == true
        }.type
        val screen = classDefBy(manager).fields.single { it.type == SCREEN }.name
        val host = generateSequence(classDefBy(home.definingClass)) { classDefByOrNull(it.superclass!!) }
            .first { type -> type.fields.any { it.type == manager } }
        val find = group.methods.single { it.returnType == PREFERENCE && it.types() == listOf("Ljava/lang/CharSequence;") }
        val add = group.methods.single { it.returnType == "V" && it.types() == listOf(PREFERENCE) }
        // Looking a preference up compares its key; sorting compares the order, then the title.
        val key = find.fields().firstOf { it.definingClass == PREFERENCE && it.type == "Ljava/lang/String;" }.name
        val sorting = preference.methods.single { it.name == "compareTo" }.fields()
        val order = sorting.firstOf { it.type == "I" }.name
        val title = sorting.firstOf { it.type == "Ljava/lang/CharSequence;" }.name
        val setTitle = preference.methods.single { method ->
            method.returnType == "V" && method.types() == listOf("Ljava/lang/CharSequence;") &&
                method.implementation!!.instructions.any {
                    it.opcode == Opcode.IPUT_OBJECT &&
                        ((it as ReferenceInstruction).reference as FieldReference).name == title
                }
        }
        // SwiftKey's own classes take the extension's interfaces, each method using the member found above.
        val hostManager = host.fields.single { it.type == manager }.name
        mutableClassDefBy(host.type).apply {
            implement("$BRIDGES\$Host;")
            addMethod("mtndaleScreen", emptyList(), OBJECT, 1, """
                iget-object v0, p0, ${host.type}->$hostManager:$manager
                if-eqz v0, :none
                iget-object v0, v0, $manager->$screen:$SCREEN
                :none
                return-object v0
            """)
        }
        mutableClassDefBy(group.type).apply {
            implement("$BRIDGES\$Group;")
            addMethod("mtndaleFind", listOf(CHARS), OBJECT, 1, """
                invoke-virtual {p0, p1}, ${group.type}->${find.name}($CHARS)$PREFERENCE
                move-result-object v0
                return-object v0
            """)
            addMethod("mtndaleAdd", listOf(OBJECT), "V", 0, """
                check-cast p1, $PREFERENCE
                invoke-virtual {p0, p1}, ${group.type}->${add.name}($PREFERENCE)V
                return-void
            """)
        }
        val iconField = preference.fields.single { it.type == DRAWABLE }.name
        mutableClassDefBy(PREFERENCE).apply {
            implement("$BRIDGES\$Row;")
            fun setter(method: String, takes: String, put: String, field: String, type: String) = addMethod(
                method, listOf(takes), "V", 0, """
                    $put p1, p0, $PREFERENCE->$field:$type
                    return-void
                """,
            )
            setter("mtndaleKey", "Ljava/lang/String;", "iput-object", key, "Ljava/lang/String;")
            setter("mtndaleOrder", "I", "iput", order, "I")
            setter("mtndaleIcon", DRAWABLE, "iput-object", iconField, DRAWABLE)
            addMethod("mtndaleTitle", listOf(CHARS), "V", 0, """
                invoke-virtual {p0, p1}, $PREFERENCE->${setTitle.name}($CHARS)V
                return-void
            """)
            addMethod("mtndaleOnClick", listOf(OBJECT), "V", 0, """
                check-cast p1, ${listener.type}
                iput-object p1, p0, $PREFERENCE->${listener.name}:${listener.type}
                return-void
            """)
        }
        // The extension's click object becomes SwiftKey's own kind of listener.
        val clicked = classDefBy(listener.type).methods.single().name
        mutableClassDefBy("$BRIDGES\$Click;").apply {
            implement(listener.type)
            addMethod(clicked, listOf(PREFERENCE), "V", 0, """
                invoke-virtual {p0}, $type->mtndaleClicked()V
                return-void
            """)
        }

        StockSettingsMenu.method.addInstructions(0, """
            invoke-static/range {p0 .. p1}, $SWIFTKEY_RUNTIME/SettingsHooks;->addThemeItem(Landroid/app/Activity;Landroid/view/Menu;)V
        """.trimIndent())
        StockSettingsContext.method.addInstructions(0, """
            invoke-static/range {p0 .. p1}, $SWIFTKEY_RUNTIME/SettingsHooks;->wrapSettingsContext(Landroid/app/Activity;Landroid/content/Context;)Landroid/content/Context;
            move-result-object p1
        """.trimIndent())
    }
}
