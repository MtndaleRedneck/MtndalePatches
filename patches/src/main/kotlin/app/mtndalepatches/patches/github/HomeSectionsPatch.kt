package app.mtndalepatches.patches.github

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private object HomeRows : Fingerprint(
    definingClass = "Lulh;",
    name = "h",
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
)

private val Instruction.reference get() = (this as? ReferenceInstruction)?.reference

@Suppress("unused")
val githubHideHomeSections = patch(
    name = "Hide Home Favorites and Shortcuts",
    description = "Hides Favorites and Shortcuts on Home without removing saved items or changing other Home rows.",
    default = false,
) {
    compatibleWith(GITHUB_ANDROID)
    category("Navigation")
    execute {
        val method = HomeRows.method
        val code = method.implementation!!.instructions
        fun marker(value: String) = code.withIndex().single { (_, instruction) ->
            instruction.opcode in setOf(Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO) &&
                (instruction.reference as? StringReference)?.string == value
        }.index
        fun checkDivider(index: Int) {
            check(code[index - 1].opcode == Opcode.NEW_INSTANCE)
            check((code[index - 1].reference as? TypeReference)?.type == "Lnrl;")
            val init = code[index + 1].reference as? MethodReference
            check(code[index + 1].opcode == Opcode.INVOKE_DIRECT && init?.definingClass == "Lnrl;" && init.name == "<init>")
        }

        val favorites = marker("divider:favorites")
        val shortcuts = marker("divider:shortcuts")
        val recent = marker("divider:recent")
        check(favorites < shortcuts && shortcuts < recent)
        listOf(favorites, shortcuts, recent).forEach(::checkDivider)
        val next = code[recent - 4]
        val collection = next.reference as? MethodReference
        check(next.opcode == Opcode.INVOKE_INTERFACE && collection?.definingClass == "Ljava/util/Collection;" &&
            collection.name == "isEmpty" && collection.returnType == "Z")
        check(code[recent - 3].opcode == Opcode.MOVE_RESULT && code[recent - 2].opcode == Opcode.IF_NEZ)
        // Skip only the two UI append blocks. The saved data and unrelated Home rows remain stock.
        method.addInstructionsWithLabels(favorites - 1, "goto/16 :continue_with_recent_items", ExternalLabel("continue_with_recent_items", next))
    }
}
