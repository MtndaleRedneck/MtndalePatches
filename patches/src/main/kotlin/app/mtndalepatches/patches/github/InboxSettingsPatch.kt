package app.mtndalepatches.patches.github

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val SETTINGS = "Lcom/github/android/settings/SettingsFragment;"
private const val APP = "Lcom/github/android/GitHubApplication;"
private const val PREF = "Landroidx/preference/Preference;"
private const val GROUP = "Landroidx/preference/PreferenceGroup;"
private const val SCREEN = "Landroidx/preference/PreferenceScreen;"
private const val CATEGORY = "Lcom/github/android/settings/preferences/StyledPreferenceCategory;"
private const val SWITCH = "Landroidx/preference/SwitchPreferenceCompat;"
private const val CONTEXT = "Landroid/content/Context;"
private const val INSTALL = "mtndaleAddInboxOptions"
internal const val LOCAL_OPTIONS = "Lapp/mtndalepatches/extension/github/LocalOptions;"

private object SettingsBuilder : Fingerprint(definingClass = SETTINGS, name = "r3", parameters = emptyList(), returnType = "V")
private object ApplicationStart : Fingerprint(definingClass = APP, name = "onCreate", parameters = emptyList(), returnType = "V")

internal val githubInboxSettings = patch {
    extendWith("extensions/github.mpe")
    execute {
        check(mutableClassDefBy(PREF).methods.any { it.name == "z" && it.parameterTypes.singleOrNull()?.toString() == "Ljava/lang/CharSequence;" && it.returnType == "V" })
        val start = ApplicationStart.method
        val boot = start.implementation!!.instructions
        val superCall = boot[1] as Instruction35c
        check(superCall.opcode == Opcode.INVOKE_SUPER && superCall.registerCount == 1 && superCall.registerC == 0)
        check(superCall.reference.toString() == "Leaj;->onCreate()V")
        start.addInstructions(2, "invoke-static {v0}, $LOCAL_OPTIONS->initialize($CONTEXT)V")

        val builder = SettingsBuilder.method
        val screenAttach = builder.implementation!!.instructions.withIndex().single { (_, ins) ->
            (ins as? ReferenceInstruction)?.reference.toString() == "Landroidx/preference/PreferenceFragmentCompat;->s3(${SCREEN})V"
        }
        val attachCall = screenAttach.value as Instruction35c
        check(attachCall.registerCount == 2 && attachCall.registerC == 14 && attachCall.registerD == 3)
        val method = ImmutableMethod(
            SETTINGS, INSTALL, listOf(SETTINGS, SCREEN).map { ImmutableMethodParameter(it, null, null) }, "V",
            AccessFlags.STATIC.value or AccessFlags.PRIVATE.value, null, null, MutableMethodImplementation(7),
        ).toMutable()
        method.addInstructions(0, """
            invoke-virtual {p0}, Lndi;->g3()$CONTEXT
            move-result-object v0
            new-instance v1, $CATEGORY
            invoke-direct {v1, v0}, $CATEGORY-><init>($CONTEXT)V
            const-string v2, "mtndale_inbox_options"
            invoke-virtual {v1, v2}, $PREF->x(Ljava/lang/String;)V
            const-string v2, "Inbox and notifications"
            invoke-virtual {v1, v2}, $PREF->A(Ljava/lang/String;)V
            invoke-virtual {v1}, $PREF->w()V
            invoke-virtual {p1, v1}, $GROUP->F($PREF)V
            new-instance v2, $SWITCH
            const/4 v3, 0x0
            invoke-direct {v2, v0, v3}, $SWITCH-><init>(${CONTEXT}Landroid/util/AttributeSet;)V
            const-string v3, "mtndale_dim_read_notifications"
            invoke-virtual {v2, v3}, $PREF->x(Ljava/lang/String;)V
            const-string v3, "Dim read notifications"
            invoke-virtual {v2, v3}, $PREF->A(Ljava/lang/String;)V
            const-string v3, "Fade read notifications."
            invoke-virtual {v2, v3}, $PREF->z(Ljava/lang/CharSequence;)V
            sget-object v3, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
            iput-object v3, v2, $PREF->K:Ljava/lang/Object;
            invoke-virtual {v2}, $PREF->w()V
            invoke-virtual {v1, v2}, $GROUP->F($PREF)V
            return-void
        """.trimIndent())
        mutableClassDefBy(SETTINGS).methods.add(method)
        builder.addInstructions(screenAttach.index, "invoke-static {v14, v3}, $SETTINGS->$INSTALL($SETTINGS$SCREEN)V")
    }
}
