package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefBy
import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.implement
import com.android.tools.smali.dexlib2.AccessFlags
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
        val view = "Landroid/view/View;"
        val application = "Landroid/app/Application;"
        val owner = classDefBy(feedback.definingClass)
        val buzz = owner.methods.single {
            it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf(view)
        }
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
        // The extension calls both through its own interfaces, so no scrambled name is looked up while the app runs.
        val context = "Landroid/content/Context;"
        val made = classDefBy(settings)
        val create = made.methods.single {
            it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf(application)
        }
        check(feedback.parameterTypes.map(CharSequence::toString) == listOf(context, options)) {
            "Key feedback: the app's code is not as expected (feedback.parameterTypes.map(CharSequence::toString) == listOf(context, options))"
        }
        for (flags in listOf(owner.accessFlags, buzz.accessFlags, feedback.accessFlags, made.accessFlags,
            create.accessFlags)) check(AccessFlags.PUBLIC.isSet(flags)) { "SwiftKey's key feedback is not public" }
        val bridge = RUNTIME.removeSuffix(";")
        mutableClassDefBy(feedback.definingClass).apply {
            implement("$bridge\$Feedback;")
            addMethod("mtndaleBuzz", listOf(view), "V", 0, """
                invoke-virtual {p0, p1}, ${feedback.definingClass}->${buzz.name}($view)V
                return-void
            """)
        }
        mutableClassDefBy("$bridge\$Maker;").apply {
            implement("$bridge\$FeedbackMaker;")
            addMethod("mtndaleKeyFeedback", listOf(application), "Ljava/lang/Object;", 2, """
                new-instance v0, ${feedback.definingClass}
                new-instance v1, $settings
                invoke-direct {v1, p1}, $settings-><init>($application)V
                invoke-direct {v0, p1, v1}, ${feedback.definingClass}-><init>($context$options)V
                return-object v0
            """)
        }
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
