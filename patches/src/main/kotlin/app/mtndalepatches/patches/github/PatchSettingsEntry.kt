package app.mtndalepatches.patches.github

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction22c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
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

private object SettingsBuilder : Fingerprint(definingClass = SETTINGS, name = "r3", parameters = emptyList(), returnType = "V")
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
        val preference = mutableClassDefBy(PREF)
        check(preference.methods.any { it.name == "A" && it.parameterTypes.singleOrNull()?.toString() == "Ljava/lang/String;" && it.returnType == "V" })
        val intent = preference.fields.single { it.name == "C" && it.type == INTENT }
        check(AccessFlags.PUBLIC.isSet(intent.accessFlags) && !AccessFlags.STATIC.isSet(intent.accessFlags))
        val icon = preference.fields.single { it.name == "A" && it.type == DRAWABLE }
        check(AccessFlags.PUBLIC.isSet(icon.accessFlags) && !AccessFlags.STATIC.isSet(icon.accessFlags))
        val layout = preference.fields.single { it.name == "V" && it.type == "I" }
        check(AccessFlags.PUBLIC.isSet(layout.accessFlags))
        val click = preference.methods.single { it.name == "s" && it.parameterTypes.singleOrNull() == "Landroid/view/View;" }
        val clickReferences = click.implementation!!.instructions.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
        check("$PREF->C:$INTENT" in clickReferences && "${CONTEXT}->startActivity($INTENT)V" in clickReferences)
        val start = ApplicationStart.method
        val boot = start.implementation!!.instructions
        val superCall = boot[1] as Instruction35c
        check(superCall.opcode == Opcode.INVOKE_SUPER && superCall.registerCount == 1 && superCall.registerC == 0)
        check(superCall.reference.toString() == "Leaj;->onCreate()V")
        start.addInstructions(2, "invoke-static {v0}, $LOCAL_OPTIONS->initialize($CONTEXT)V")

        val builder = SettingsBuilder.method
        val instructions = builder.implementation!!.instructions.toList()
        // The row goes in as soon as the empty screen exists, ahead of every stock row.
        val screenReady = instructions.withIndex().first { (_, ins) ->
            (ins as? ReferenceInstruction)?.reference.toString().startsWith("$PREF->k(")
        }
        val ready = screenReady.value as Instruction35c
        check(builder.implementation!!.registerCount == 15 && ready.registerC == 3)
        // Reuse the stock divider layout between sections.
        val dividerStore = instructions.withIndex().first { (_, ins) ->
            (ins as? ReferenceInstruction)?.reference.toString() == "$PREF->V:I"
        }
        val dividerRegister = (dividerStore.value as Instruction22c).registerA
        val divider = instructions[dividerStore.index - 1]
        check(divider.opcode == Opcode.CONST && (instructions[dividerStore.index - 1] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA == dividerRegister)
        val dividerLayout = (divider as NarrowLiteralInstruction).narrowLiteral
        val method = ImmutableMethod(
            SETTINGS, INSTALL, listOf(SETTINGS, SCREEN).map { ImmutableMethodParameter(it, null, null) }, "V",
            AccessFlags.STATIC.value or AccessFlags.PRIVATE.value, null, null, MutableMethodImplementation(7),
        ).toMutable()
        method.addInstructions(0, """
            invoke-virtual {p0}, Lndi;->g3()$CONTEXT
            move-result-object v0
            new-instance v1, $PREF
            const/4 v3, 0x0
            invoke-direct {v1, v0, v3}, $PREF-><init>(${CONTEXT}Landroid/util/AttributeSet;)V
            const-string v2, "mtndale_patches"
            invoke-virtual {v1, v2}, $PREF->x(Ljava/lang/String;)V
            const-string v2, "Mtndale Patches"
            invoke-virtual {v1, v2}, $PREF->A(Ljava/lang/String;)V
            invoke-static {v0}, $PATCH_SCREEN->entry($CONTEXT)$INTENT
            move-result-object v2
            iput-object v2, v1, $PREF->C:$INTENT
            invoke-virtual {v1}, $PREF->w()V
            invoke-static {v0}, $PATCH_SCREEN->icon($CONTEXT)$DRAWABLE
            move-result-object v2
            iput-object v2, v1, $PREF->A:$DRAWABLE
            invoke-virtual {p1, v1}, $GROUP->F($PREF)V
            new-instance v1, $CATEGORY
            invoke-direct {v1, v0, v3}, $CATEGORY-><init>(${CONTEXT}Landroid/util/AttributeSet;)V
            const v2, $dividerLayout
            iput v2, v1, $PREF->V:I
            invoke-virtual {p1, v1}, $GROUP->F($PREF)V
            return-void
        """.trimIndent())
        mutableClassDefBy(SETTINGS).methods.add(method)
        builder.addInstructions(screenReady.index + 1, "invoke-static {v14, v3}, $SETTINGS->$INSTALL($SETTINGS$SCREEN)V")
    }
}
