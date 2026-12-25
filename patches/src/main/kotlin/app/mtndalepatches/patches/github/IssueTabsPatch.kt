package app.mtndalepatches.patches.github

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private object StockIssueTemplate : Fingerprint(
    definingClass = "Lcom/github/android/templates/IssueTemplatesActivity;",
    name = "r0",
    parameters = listOf("Le1m;", "Ljava/lang/String;"),
    returnType = "V",
)

@Suppress("unused")
val githubIssueTabs = patch(
    name = "Open GitHub issue forms in app",
    description = "Opens GitHub-hosted issue forms in a browser tab over GitHub, with the stock chooser as fallback.",
    default = false,
) {
    compatibleWith(GITHUB_ANDROID)
    category("Issues and pull requests")
    extendWith("extensions/github.mpe")
    execute {
        val method = StockIssueTemplate.method
        val code = method.implementation!!.instructions
        val chooser = code.withIndex().single { (_, instruction) ->
            val called = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            instruction.opcode == Opcode.INVOKE_STATIC && called?.definingClass == "Lvni;" && called.name == "D"
        }
        val invoke = chooser.value as Instruction35c
        check(invoke.registerC == 0 && invoke.registerD == 1 && invoke.registerE == 5 && invoke.registerCount == 3)
        val next = code[chooser.index + 1]
        val nextMethod = (next as ReferenceInstruction).reference as MethodReference
        check(nextMethod.definingClass == "Landroid/app/Activity;" && nextMethod.name == "finish")
        method.addInstructionsWithLabels(chooser.index, """
            invoke-static {v0, v1}, Lapp/mtndalepatches/extension/github/IssueTabs;->tryOpen(Landroid/app/Activity;Landroid/net/Uri;)Z
            move-result v2
            if-nez v2, :finish_activity
        """.trimIndent(), ExternalLabel("finish_activity", next))
    }
}
