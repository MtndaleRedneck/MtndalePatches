package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_SAVE_WORD_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SAVE_WORD = "$SWIFTKEY_RUNTIME/SaveWord;"

/** Holding a suggestion builds the "Remove prediction?" popup here. */
private object RemovePopup : Fingerprint(definingClass = "Lxb0/w0;", name = "a", returnType = "Lj/k;")

/** SwiftKey's key press feedback, for the popup's buttons to vibrate as keys do. */
private object Feedback : Fingerprint(
    definingClass = "Lob0/c;",
    name = "<init>",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Lob0/n1;"),
)

private val saveWordMarker = featureMarker(SWIFTKEY_SAVE_WORD_CONFIG)

@Suppress("unused")
val swiftKeySaveWord = patch(
    description = "Adds a switch to save a word by holding it in the suggestion bar.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, saveWordMarker)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val popup = RemovePopup.method
        val code = popup.implementation!!.instructions.toList()
        fun calls(owner: String, name: String) = code.withIndex().filter { (_, instruction) ->
            ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.let {
                it.definingClass == owner && it.name == name
            } == true
        }
        // The stock popup is the last one in the method; an earlier one is for SwiftKey's own debugging.
        val ok = calls("Lwp/b;", "u").single()
        val no = calls("Lwp/b;", "r").single()
        val shown = calls("Lm50/n;", "w").last()
        check(shown.index > no.index && no.index > ok.index)

        // Later instructions first, so the earlier places stay where they are.
        val dialog = (shown.value as Instruction35c).registerC
        popup.addInstructions(shown.index + 1, "invoke-static {v$dialog}, $SAVE_WORD->opened(Landroid/app/Dialog;)V")
        val cancelListener = (no.value as Instruction35c).registerE
        popup.addInstructions(no.index, "invoke-static {v$cancelListener}, $SAVE_WORD->cancelAction(Ljava/lang/Object;)V")
        val removeListener = (ok.value as Instruction35c).registerE
        popup.addInstructions(ok.index, "invoke-static {v$removeListener}, $SAVE_WORD->removeAction(Ljava/lang/Object;)V")
        popup.addInstructions(
            0,
            "invoke-static {p1, p3, p4}, $SAVE_WORD->opening(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/Object;)V",
        )

        val feedback = Feedback.method
        val built = feedback.implementation!!.instructions.withIndex().single { it.value.opcode == Opcode.RETURN_VOID }
        feedback.addInstructions(
            built.index,
            """
                iget-object v0, p0, Lob0/c;->a:Landroid/content/Context;
                invoke-static {p0, v0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->keyFeedbackCreated(Ljava/lang/Object;Landroid/content/Context;)V
            """.trimIndent(),
        )
    }
}
