package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.Fingerprint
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
        // Its second parameter is SwiftKey's settings, which one class gives from the application alone.
        val options = feedback.parameterTypes[1].toString()
        val settings = Fingerprint(
            name = "<init>",
            parameters = listOf("Landroid/app/Application;"),
            custom = { _, type -> options in type.interfaces },
        ).method.definingClass
        fun dotted(type: String) = type.removePrefix("L").removeSuffix(";").replace('/', '.')
        mutableClassDefBy(RUNTIME).fillNames(
            mapOf(
                "buzzName" to buzz,
                "feedbackName" to dotted(feedback.definingClass),
                "feedbackSettingsName" to dotted(settings),
            ),
        )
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
