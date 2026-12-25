package app.mtndalepatches.patches.github

import app.mtndalepatches.patches.common.GITHUB_DIM_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val ROW_OWNER = "Lgka;"
private const val INBOX_ITEM = "Li0p;"
private const val MODIFIER = "Leko;"
private object InboxRow : Fingerprint(
    definingClass = ROW_OWNER,
    name = "k",
    parameters = listOf(MODIFIER, INBOX_ITEM, "Z", "Z", "Lsii;", "I"),
    returnType = "V",
)

private val installedConfig = featureMarker(GITHUB_DIM_CONFIG)

@Suppress("unused")
val githubDimReadNotifications = patch(
    name = "Dim read notifications",
    description = "Adds a native Inbox setting to fade read rows slightly. The switch starts off; unread and selection stay at stock contrast.",
    default = false,
) {
    compatibleWith(GITHUB_ANDROID)
    category("Inbox and notifications")
    dependsOn(githubInboxSettings, installedConfig)
    execute {
        val row = InboxRow.method
        val instructions = row.implementation!!.instructions
        check(row.implementation!!.registerCount == 20)
        val padding = instructions.withIndex().single { (_, instruction) ->
            val callee = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            instruction.opcode == Opcode.INVOKE_STATIC && callee?.toString() == "Lvn90;->h0(Leko;F)Leko;"
        }.index
        val target = instructions[padding + 1] as OneRegisterInstruction
        check(padding == 86 && target.opcode == Opcode.MOVE_RESULT_OBJECT && target.registerA == 1)
        val name = "mtndaleReadModifier"
        val params = listOf(MODIFIER, INBOX_ITEM, "Z", "Z")
        val helper = ImmutableMethod(
            ROW_OWNER, name, params.map { ImmutableMethodParameter(it, null, null) }, MODIFIER,
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
            MutableMethodImplementation(5),
        ).toMutable()
        helper.addInstructions(0, "return-object p0")
        helper.addInstructionsWithLabels(0, """
            if-nez p2, :stock
            if-nez p3, :stock
            iget-boolean v0, p1, $INBOX_ITEM->d:Z
            if-nez v0, :stock
            invoke-static {}, $LOCAL_OPTIONS->dimReadNotifications()Z
            move-result v0
            if-eqz v0, :stock
            const v0, 0x3f5eb852
            invoke-static {p0, v0}, Lvn90;->D(Leko;F)Leko;
            move-result-object p0
        """.trimIndent(), ExternalLabel("stock", helper.implementation!!.instructions.first()))
        mutableClassDefBy(ROW_OWNER).methods.add(helper)
        row.addInstructions(padding + 2, """
            invoke-static {v1, p1, v3, v4}, $ROW_OWNER->$name($MODIFIER${INBOX_ITEM}ZZ)$MODIFIER
            move-result-object v1
        """.trimIndent())
    }
}
