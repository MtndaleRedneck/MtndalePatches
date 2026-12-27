package app.mtndalepatches.patches.github

import app.morphe.patcher.Fingerprint
import app.mtndalepatches.patches.common.GITHUB_HOME_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private object HomeRows : Fingerprint(
    // Builds the Home list; its divider ids are the only stable thing about it.
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
    strings = listOf("divider:recent", "divider:favorites"),
)

private object HomeViewCreated : Fingerprint(
    definingClass = "Lcom/github/android/home/HomeFragment;",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
    returnType = "V",
)

private const val HOME_LAYOUT = "Lapp/mtndalepatches/extension/github/HomeLayout;"

private val Instruction.reference get() = (this as? ReferenceInstruction)?.reference

private val installedSwitch = featureMarker(GITHUB_HOME_CONFIG)

// The name stays as released so Morphe Manager keeps the saved choice.
@Suppress("unused")
val githubHideHomeSections = patch(
    description = "Adds Home page layout: reorder and hide Home sections, and leave out empty ones.",
    default = true,
) {
    compatibleWith(GITHUB_ANDROID)
    dependsOn(githubPatchSettings, installedSwitch)
    execute {
        val method = HomeRows.method
        val code = method.implementation!!.instructions.toList()
        val recent = code.withIndex().single { (_, instruction) ->
            instruction.opcode in setOf(Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO) &&
                (instruction.reference as? StringReference)?.string == "divider:recent"
        }.index
        // The list the Recent divider is added to is the finished Home list.
        val add = (recent until code.size).first {
            val called = code[it].reference as? MethodReference
            called?.definingClass == "Ljava/util/ArrayList;" && called.name == "add"
        }
        val list = (code[add] as FiveRegisterInstruction).registerC
        // It is handed to the result register right before the return.
        val handOver = (add until code.size - 1).first {
            code[it].opcode in setOf(Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16) &&
                (code[it] as TwoRegisterInstruction).registerB == list &&
                code[it + 1].opcode == Opcode.RETURN_OBJECT
        }
        val result = (code[handOver] as TwoRegisterInstruction).registerA
        check((code[handOver + 1] as OneRegisterInstruction).registerA == result)
        method.replaceInstruction(handOver,
            "invoke-static/range { v$list .. v$list }, $HOME_LAYOUT->apply(Ljava/util/List;)Ljava/util/List;")
        method.addInstructions(handOver + 1, """
            move-result-object v$list
            move-object/from16 v$result, v$list
        """.trimIndent())
        HomeViewCreated.method.addInstructions(0,
            "invoke-static/range { p0 .. p1 }, $HOME_LAYOUT->attach(Ljava/lang/Object;Landroid/view/View;)V")
    }
}
