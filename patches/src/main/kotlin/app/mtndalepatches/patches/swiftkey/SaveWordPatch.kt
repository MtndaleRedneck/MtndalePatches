package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_SAVE_WORD_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SAVE_WORD = "$SWIFTKEY_RUNTIME/SaveWord;"

/** Holding a suggestion builds the "Remove prediction?" popup here. */
internal object RemovePopup : Fingerprint(
    strings = listOf("Source Model: ", "Probability: %.8f"),
    filters = listOf(methodCall(parameters = listOf("Landroid/app/Dialog;", "Landroid/os/IBinder;"))),
)

/**
 * SwiftKey's key press feedback, for buttons to vibrate as keys do: the class the popup above is handed to buzz
 * with, its third parameter.
 */
internal fun keyFeedbackConstructor(): MutableMethod {
    val feedback = RemovePopup.method.parameterTypes[2].toString()
    return mutableClassDefBy(feedback).methods.single {
        it.name == "<init>" && it.parameterTypes.firstOrNull()?.toString() == "Landroid/content/Context;"
    }
}

/** The field the constructor keeps its context in. */
internal fun keyFeedbackContext(constructor: Method) = constructor.implementation!!.instructions
    .mapNotNull { (it as? ReferenceInstruction)?.reference as? FieldReference }
    .first { it.definingClass == constructor.definingClass && it.type == "Landroid/content/Context;" }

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
        fun calls(vararg parameters: String) = code.withIndex().filter { (_, instruction) ->
            ((instruction as? ReferenceInstruction)?.reference as? MethodReference)
                ?.parameterTypes?.map(CharSequence::toString) == parameters.toList()
        }
        // The stock popup is the last one in the method; an earlier one is for SwiftKey's own debugging.
        // Its builder is told the OK button first, then the cancel button.
        val (ok, no) = calls("Ljava/lang/String;", "Landroid/content/DialogInterface\$OnClickListener;")
        val shown = calls("Landroid/app/Dialog;", "Landroid/os/IBinder;").last()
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

        val feedback = keyFeedbackConstructor()
        val built = feedback.implementation!!.instructions.withIndex().single { it.value.opcode == Opcode.RETURN_VOID }
        feedback.addInstructions(
            built.index,
            """
                iget-object v0, p0, ${keyFeedbackContext(feedback)}
                invoke-static {p0, v0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->keyFeedbackCreated(Ljava/lang/Object;Landroid/content/Context;)V
            """.trimIndent(),
        )
    }
}
