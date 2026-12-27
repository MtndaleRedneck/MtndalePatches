package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.PatchException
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
        // No instruction to search by, so only each class's interfaces are read before its methods.
        var found: String? = null
        classDefForEach { type ->
            if (found == null && options in type.interfaces && type.methods.any { method ->
                    method.name == "<init>" &&
                        method.parameterTypes.map(CharSequence::toString) == listOf("Landroid/app/Application;")
                }
            ) found = type.type
        }
        val settings = found ?: throw PatchException("SwiftKey's settings class not found")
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
