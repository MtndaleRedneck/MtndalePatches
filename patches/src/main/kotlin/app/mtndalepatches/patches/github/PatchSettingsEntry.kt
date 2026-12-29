package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.indexOfFirstOf
import app.mtndalepatches.patches.common.firstOf
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction22c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import app.morphe.patcher.patch.classDefBy
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.w3c.dom.Element

private const val SETTINGS = "Lcom/github/android/settings/SettingsFragment;"
private const val APP = "Lcom/github/android/GitHubApplication;"
private const val PREF = "Landroidx/preference/Preference;"
private const val GROUP = "Landroidx/preference/PreferenceGroup;"
private const val SCREEN = "Landroidx/preference/PreferenceScreen;"
private const val CATEGORY = "Landroidx/preference/PreferenceCategory;"
private const val CONTEXT = "Landroid/content/Context;"
private const val INTENT = "Landroid/content/Intent;"
private const val DRAWABLE = "Landroid/graphics/drawable/Drawable;"
private const val PATCH_SCREEN = "Lapp/mtndalepatches/extension/github/GitHubPatchSettings;"
private const val INSTALL = "mtndaleAddPatchSettings"
internal const val LOCAL_OPTIONS = "Lapp/mtndalepatches/extension/github/LocalOptions;"

/** Builds GitHub's Settings rows. Its name is scrambled, so it is found by the keys it gives them. */
private object SettingsBuilder : Fingerprint(
    definingClass = SETTINGS,
    parameters = emptyList(),
    returnType = "V",
    strings = listOf("settings_preferences", "key_notifications"),
)
private object ApplicationStart : Fingerprint(definingClass = APP, name = "onCreate", parameters = emptyList(), returnType = "V")

/** Declares a private screen of ours in GitHub's manifest. */
internal fun githubScreen(name: String, label: String) = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val app = doc.getElementsByTagName("application").item(0) as Element
            val activity = doc.createElement("activity")
            val android = "http://schemas.android.com/apk/res/android"
            activity.setAttributeNS(android, "android:name", "app.mtndalepatches.extension.github.$name")
            activity.setAttributeNS(android, "android:exported", "false")
            activity.setAttributeNS(android, "android:label", label)
            activity.setAttributeNS(android, "android:theme", "@android:style/Theme.Material.Light.NoActionBar")
            app.appendChild(activity)
        }
    }
}

private val managerVisibility = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val manifest = doc.documentElement
            val app = doc.getElementsByTagName("application").item(0)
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

/** One "Mtndale Patches" row at the top of GitHub Settings. Nothing else of ours goes on that page. */
internal val githubPatchSettings = patch {
    dependsOn(githubScreen("GitHubPatchSettings", "Mtndale Patches"), managerVisibility)
    extendWith("extensions/github.mpe")
    execute {
        // The preference library's members are renamed, so each is found by its type or by how GitHub uses it.
        val preference = mutableClassDefBy(PREF)
        val intent = preference.fields.single { it.type == INTENT }
        check(AccessFlags.PUBLIC.isSet(intent.accessFlags) && !AccessFlags.STATIC.isSet(intent.accessFlags)) {
            "Patch settings entry: the app's code is not as expected (AccessFlags.PUBLIC.isSet(intent.accessFlags) && !AccessFlags.STATIC.isSet(intent.accessFlags))"
        }
        val icon = preference.fields.single { it.type == DRAWABLE }
        check(AccessFlags.PUBLIC.isSet(icon.accessFlags) && !AccessFlags.STATIC.isSet(icon.accessFlags)) {
            "Patch settings entry: the app's code is not as expected (AccessFlags.PUBLIC.isSet(icon.accessFlags) && !AccessFlags.STATIC.isSet(icon.accessFlags))"
        }
        val click = preference.methods.single {
            !AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "V" &&
                it.parameterTypes.singleOrNull()?.toString() == "Landroid/view/View;"
        }
        val clickReferences = click.implementation!!.instructions.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
        check("$PREF->${intent.name}:$INTENT" in clickReferences && "${CONTEXT}->startActivity($INTENT)V" in clickReferences) {
            "Patch settings entry: the app's code is not as expected (\"\$PREF->\${intent.name}:\$INTENT\" in clickReferences && \"\${CONTEXT}->startActivity(\$INTENT)V\" in clickReferences)"
        }
        val start = ApplicationStart.method
        val superName = "${classDefBy(APP).superclass}->onCreate()V"
        val superCall = start.implementation!!.instructions.indexOfFirst {
            it.opcode == Opcode.INVOKE_SUPER && (it as ReferenceInstruction).reference.toString() == superName
        }
        check(superCall >= 0) { "Settings row: GitHubApplication.onCreate no longer calls $superName" }
        start.addInstructions(superCall + 1, "invoke-static/range {p0 .. p0}, $LOCAL_OPTIONS->initialize($CONTEXT)V")

        val builder = SettingsBuilder.method
        val instructions = builder.implementation!!.instructions.toList()
        val calls = instructions.map { (it as? ReferenceInstruction)?.reference as? MethodReference }
        fun MethodReference.takes(vararg types: String) = parameterTypes.map(CharSequence::toString) == types.toList()
        // The row goes in as soon as the empty screen exists, ahead of every stock row: that is when the screen is
        // handed its manager, the first call that takes anything but text or a flag.
        val screenReady = calls.indices.firstOrNull { index ->
            calls[index]?.let {
                it.definingClass == PREF && it.returnType == "V" && it.parameterTypes.size == 1 &&
                    it.parameterTypes.single().toString().let { type ->
                        type.startsWith("L") && type != "Ljava/lang/String;" && type != "Ljava/lang/CharSequence;"
                    }
            } == true
        }
        check(screenReady != null) { "Settings row: the call that hands the screen its manager was not found" }
        val context = calls.filterNotNull().firstOf { it.returnType == CONTEXT && it.takes() }
        // A row is keyed, then titled with a string resource, then told it changed.
        val keyed = instructions.indexOfFirstOf {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "key_notifications"
        }
        val setKey = calls.drop(keyed).filterNotNull().first()
        check(setKey.definingClass == PREF && setKey.takes("Ljava/lang/String;") && setKey.returnType == "V") {
            "Settings row: the call that keys a row was not found"
        }
        check(screenReady < keyed) { "Settings row: the screen gets its manager after the first row" }
        val titled = calls.indices.firstOrNull { index ->
            index > 0 && calls[index]?.let { it.definingClass == PREF && it.takes("Ljava/lang/String;") } == true &&
                instructions[index - 1].opcode == Opcode.MOVE_RESULT_OBJECT
        }
        check(titled != null) { "Settings row: no call titles a row with a string" }
        val setTitle = calls[titled]!!
        val changed = calls[titled + 1]!!
        check(setTitle.name != setKey.name && changed.definingClass == PREF && changed.takes() && changed.returnType == "V") {
            "Settings row: a row is no longer keyed, titled, then told it changed"
        }
        val add = calls.filterNotNull().firstOf { it.definingClass == GROUP && it.takes(PREF) && it.returnType == "V" }
        val screen = (instructions[screenReady] as FiveRegisterInstruction).registerC
        // Reuse the stock divider layout between sections.
        val dividerStore = instructions.withIndex().first { (_, ins) ->
            ins.opcode == Opcode.IPUT && (ins as ReferenceInstruction).reference.toString().startsWith("$PREF->")
        }
        val layoutReference = (dividerStore.value as ReferenceInstruction).reference as FieldReference
        val layout = preference.fields.single { it.name == layoutReference.name && it.type == "I" }
        check(AccessFlags.PUBLIC.isSet(layout.accessFlags)) {
            "Patch settings entry: the app's code is not as expected (AccessFlags.PUBLIC.isSet(layout.accessFlags))"
        }
        val dividerRegister = (dividerStore.value as Instruction22c).registerA
        val divider = instructions[dividerStore.index - 1]
        check(divider.opcode == Opcode.CONST && (instructions[dividerStore.index - 1] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA == dividerRegister) {
            "Patch settings entry: the app's code is not as expected (divider.opcode == Opcode.CONST && (instructions[dividerStore.index - 1] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA == dividerRegister)"
        }
        val dividerLayout = (divider as NarrowLiteralInstruction).narrowLiteral
        val method = ImmutableMethod(
            SETTINGS, INSTALL, listOf(SETTINGS, SCREEN).map { ImmutableMethodParameter(it, null, null) }, "V",
            AccessFlags.STATIC.value or AccessFlags.PRIVATE.value, null, null, MutableMethodImplementation(7),
        ).toMutable()
        method.addInstructions(0, """
            invoke-virtual {p0}, $context
            move-result-object v0
            new-instance v1, $PREF
            const/4 v3, 0x0
            invoke-direct {v1, v0, v3}, $PREF-><init>(${CONTEXT}Landroid/util/AttributeSet;)V
            const-string v2, "mtndale_patches"
            invoke-virtual {v1, v2}, $setKey
            const-string v2, "Mtndale Patches"
            invoke-virtual {v1, v2}, $setTitle
            invoke-static {v0}, $PATCH_SCREEN->entry($CONTEXT)$INTENT
            move-result-object v2
            iput-object v2, v1, $PREF->${intent.name}:$INTENT
            invoke-virtual {v1}, $changed
            invoke-static {v0}, $PATCH_SCREEN->icon($CONTEXT)$DRAWABLE
            move-result-object v2
            iput-object v2, v1, $PREF->${icon.name}:$DRAWABLE
            invoke-virtual {p1, v1}, $add
            new-instance v1, $CATEGORY
            invoke-direct {v1, v0, v3}, $CATEGORY-><init>(${CONTEXT}Landroid/util/AttributeSet;)V
            const v2, $dividerLayout
            iput v2, v1, $PREF->${layout.name}:I
            invoke-virtual {p1, v1}, $add
            return-void
        """.trimIndent())
        mutableClassDefBy(SETTINGS).methods.add(method)
        builder.addInstructions(screenReady + 1, "invoke-static {p0, v$screen}, $SETTINGS->$INSTALL($SETTINGS$SCREEN)V")
    }
}
