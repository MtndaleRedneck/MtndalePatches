package app.mtndalepatches.patches.github

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.w3c.dom.Element

private const val SETTINGS = "Lcom/github/android/settings/SettingsFragment;"
private const val PREF = "Landroidx/preference/Preference;"
private const val GROUP = "Landroidx/preference/PreferenceGroup;"
private const val SCREEN = "Landroidx/preference/PreferenceScreen;"
private const val CATEGORY = "Lcom/github/android/settings/preferences/StyledPreferenceCategory;"
private const val CONTEXT = "Landroid/content/Context;"
private const val INTENT = "Landroid/content/Intent;"
private const val BACKUP = "Lapp/mtndalepatches/extension/github/GitHubSettingsBackup;"
private const val INSTALL = "mtndaleAddSettingsBackup"

private object SettingsBackupBuilder : Fingerprint(definingClass = SETTINGS, name = "r3", parameters = emptyList(), returnType = "V")

private val backupActivity = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val app = doc.getElementsByTagName("application").item(0) as Element
            val activity = doc.createElement("activity")
            val android = "http://schemas.android.com/apk/res/android"
            activity.setAttributeNS(android, "android:name", "app.mtndalepatches.extension.github.GitHubSettingsBackup")
            activity.setAttributeNS(android, "android:exported", "false")
            activity.setAttributeNS(android, "android:label", "Import / export settings")
            activity.setAttributeNS(android, "android:theme", "@android:style/Theme.Material.Light.NoActionBar")
            app.appendChild(activity)
        }
    }
}

@Suppress("unused")
val githubSettingsBackup = patch(
    name = "Settings import and export",
    description = "Saves and restores patch settings.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    category("Patch settings")
    dependsOn(backupActivity)
    extendWith("extensions/github.mpe")
    execute {
        val preference = mutableClassDefBy(PREF)
        check(preference.methods.any { it.name == "z" && it.parameterTypes.singleOrNull()?.toString() == "Ljava/lang/CharSequence;" && it.returnType == "V" })
        val intent = preference.fields.single { it.name == "C" && it.type == INTENT }
        check(AccessFlags.PUBLIC.isSet(intent.accessFlags) && !AccessFlags.STATIC.isSet(intent.accessFlags))
        val preferenceClick = preference.methods.single { it.name == "s" && it.parameterTypes.singleOrNull() == "Landroid/view/View;" }
        val clickReferences = preferenceClick.implementation!!.instructions.mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
        check("$PREF->C:$INTENT" in clickReferences && "${CONTEXT}->startActivity($INTENT)V" in clickReferences)
        val builder = SettingsBackupBuilder.method
        val screenAttach = builder.implementation!!.instructions.withIndex().single { (_, ins) ->
            (ins as? ReferenceInstruction)?.reference.toString() == "Landroidx/preference/PreferenceFragmentCompat;->s3(${SCREEN})V"
        }
        val attachCall = screenAttach.value as Instruction35c
        check(attachCall.registerCount == 2 && attachCall.registerC == 14 && attachCall.registerD == 3)
        val helper = ImmutableMethod(
            SETTINGS, INSTALL, listOf(SETTINGS, SCREEN).map { ImmutableMethodParameter(it, null, null) }, "V",
            AccessFlags.STATIC.value or AccessFlags.PRIVATE.value, null, null, MutableMethodImplementation(7),
        ).toMutable()
        helper.addInstructions(0, """
            invoke-virtual {p0}, Lndi;->g3()$CONTEXT
            move-result-object v0
            new-instance v1, $CATEGORY
            invoke-direct {v1, v0}, $CATEGORY-><init>($CONTEXT)V
            const-string v2, "mtndale_backup_category"
            invoke-virtual {v1, v2}, $PREF->x(Ljava/lang/String;)V
            const-string v2, "Patch settings"
            invoke-virtual {v1, v2}, $PREF->A(Ljava/lang/String;)V
            invoke-virtual {v1}, $PREF->w()V
            invoke-virtual {p1, v1}, $GROUP->F($PREF)V
            new-instance v2, $PREF
            const/4 v3, 0x0
            invoke-direct {v2, v0, v3}, $PREF-><init>(${CONTEXT}Landroid/util/AttributeSet;)V
            const-string v3, "mtndale_settings_backup"
            invoke-virtual {v2, v3}, $PREF->x(Ljava/lang/String;)V
            const-string v3, "Import / export settings"
            invoke-virtual {v2, v3}, $PREF->A(Ljava/lang/String;)V
            const-string v3, "Save or restore patch settings"
            invoke-virtual {v2, v3}, $PREF->z(Ljava/lang/CharSequence;)V
            invoke-static {v0}, $BACKUP->entry($CONTEXT)$INTENT
            move-result-object v3
            iput-object v3, v2, $PREF->C:$INTENT
            invoke-virtual {v2}, $PREF->w()V
            invoke-virtual {v1, v2}, $GROUP->F($PREF)V
            return-void
        """.trimIndent())
        mutableClassDefBy(SETTINGS).methods.add(helper)
        builder.addInstructions(screenAttach.index, "invoke-static {v14, v3}, $SETTINGS->$INSTALL($SETTINGS$SCREEN)V")
    }
}
