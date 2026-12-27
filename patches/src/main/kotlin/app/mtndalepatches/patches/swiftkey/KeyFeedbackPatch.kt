package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefBy
import app.mtndalepatches.patches.common.fillNames
import com.android.tools.smali.dexlib2.Opcode

private const val RUNTIME = "Lapp/mtndalepatches/extension/swiftkey/ClipboardShortcuts;"

/**
 * Our buttons vibrate through SwiftKey's own key feedback, so its vibration settings apply. Everything that vibrates
 * depends on this, whichever patches are chosen.
 */
internal val swiftKeyKeyFeedback = bytecodePatch {
    extendWith("extensions/swiftkey.mpe")

    execute {
        val feedback = keyFeedbackConstructor()
        val buzz = classDefBy(feedback.definingClass).methods.single {
            it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;")
        }.name
        mutableClassDefBy(RUNTIME).fillNames(mapOf("buzzName" to buzz))
        val built = feedback.implementation!!.instructions.withIndex().single { it.value.opcode == Opcode.RETURN_VOID }
        feedback.addInstructions(
            built.index,
            """
                iget-object v0, p0, ${keyFeedbackContext(feedback)}
                invoke-static {p0, v0}, $RUNTIME->keyFeedbackCreated(Ljava/lang/Object;Landroid/content/Context;)V
            """.trimIndent(),
        )
    }
}
