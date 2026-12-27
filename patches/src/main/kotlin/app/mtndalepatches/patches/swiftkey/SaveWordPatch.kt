package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.fillNames
import app.mtndalepatches.patches.common.SWIFTKEY_SAVE_WORD_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.classDefBy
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

/** SwiftKey's own task that adds a word to what it has learned. */
private object AddWordTask : Fingerprint(strings = listOf("User model must be writable when calling addToUserModel"))

/** SwiftKey's own task that removes a word, which also notes it for the user's synced words. */
private object RemoveWordTask : Fingerprint(strings = listOf("User model must be writable when calling removeTerm"))

private val Instruction.field get() = (this as? ReferenceInstruction)?.reference as? FieldReference
private val Instruction.method get() = (this as? ReferenceInstruction)?.reference as? MethodReference
private val Instruction.type get() = ((this as? ReferenceInstruction)?.reference as? TypeReference)?.type
private fun String.dotted() = removePrefix("L").removeSuffix(";").replace('/', '.')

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

        // The extension saves a word the way SwiftKey does; give it the names along that path.
        val add = AddWordTask.method
        val addCode = add.implementation!!.instructions.toList()
        val contextType = add.parameterTypes.single().toString()

        // The task asks the holder's preferences whether a consent change is waiting, then waits for the engine.
        val asked = addCode.indexOfFirst { it.method?.returnType == "Z" }
        val consent = addCode[asked].method!!
        val preferencesRead = addCode.take(asked).last { it.field != null }.field!!
        val holderType = preferencesRead.definingClass
        val ready = addCode.drop(asked + 1).first { it.method?.returnType == "Z" }.method!!
        val engineType = ready.definingClass
        val engine = addCode.first { it.field?.definingClass == contextType && it.field?.type == engineType }.field!!
        val trainer = addCode.indexOfFirst { it.method?.name == "getTrainer" }
        val session = addCode.take(trainer).last { it.field?.definingClass == engineType }.field!!
        val write = classDefBy(contextType).methods.single { method ->
            method.returnType == "V" && method.parameterTypes.isEmpty() && method.implementation?.instructions?.any {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "Couldn't write user model"
            } == true
        }

        // Where SwiftKey queues that task: it checks Incognito and consent, wraps the task and hands it to the service.
        val send = Fingerprint(
            custom = { method, _ ->
                val code = method.implementation?.instructions?.toList().orEmpty()
                method.definingClass != add.definingClass && code.any { it.type == add.definingClass } &&
                    code.any { it.method?.toString() == consent.toString() }
            },
        ).method
        val sendCode = send.implementation!!.instructions.toList()
        // The holder keeps its members untyped, so each is known by what it is cast to after being read.
        fun held(wanted: (String) -> Boolean): Pair<String, String> {
            val index = sendCode.indices.first { index ->
                sendCode[index].field?.definingClass == holderType &&
                    sendCode[index + 1].opcode == Opcode.CHECK_CAST && wanted(sendCode[index + 1].type!!)
            }
            return sendCode[index].field!!.name to sendCode[index + 1].type!!
        }
        fun isIncognito(type: String) = classDefByOrNull(type)?.methods?.any { method ->
            method.name == "<clinit>" && method.implementation!!.instructions.any {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "INCOGNITO_OFF"
            }
        } == true
        val state = sendCode.firstNotNullOf { instruction -> instruction.field?.takeIf { isIncognito(it.type) && it.definingClass != it.type } }
        val mode = held { it == state.definingClass }.first
        val made = sendCode.indexOfFirst { it.type == add.definingClass }
        val wrapper = sendCode.drop(made + 1).first { instruction ->
            instruction.opcode == Opcode.NEW_INSTANCE &&
                classDefByOrNull(instruction.type!!)?.fields?.toList()?.size == 1
        }.type!!
        val wrapperField = classDefBy(wrapper).fields.single()
        val submit = sendCode.drop(made + 1).mapNotNull { it.method }.first { call ->
            call.parameterTypes.size == 1 && call.parameterTypes[0].toString() in classDefBy(wrapper).interfaces
        }
        val service = held { it == submit.definingClass }.first

        // Removing a word writes the list of removals in a folder reached through the engine's model handler.
        val remove = RemoveWordTask.method.implementation!!.instructions.toList()
        val directory = remove.indexOfFirst { it.method?.returnType == "Ljava/io/File;" }
        val (handler, store, folders) = remove.take(directory).mapNotNull { it.field }.takeLast(3)
        check(handler.definingClass == engineType && store.definingClass == handler.type &&
            folders.definingClass == store.type)

        val controller = popup.parameterTypes[4].toString()
        mutableClassDefBy(SAVE_WORD).fillNames(
            mapOf(
                "holderFieldName" to classDefBy(controller).fields.single { it.type == holderType }.name,
                "modeFieldName" to mode,
                "stateFieldName" to state.name,
                "preferencesFieldName" to preferencesRead.name,
                "consentName" to consent.name,
                "serviceFieldName" to service,
                "taskClassName" to wrapperField.type.dotted(),
                "wrapperClassName" to wrapper.dotted(),
                "wrapperFieldName" to wrapperField.name,
                "queuedClassName" to submit.parameterTypes[0].toString().dotted(),
                "submitName" to submit.name,
                "engineFieldName" to engine.name,
                "readyName" to ready.name,
                "sessionFieldName" to session.name,
                "writeName" to write.name,
                "handlerFieldName" to handler.name,
                "storeFieldName" to store.name,
                "foldersFieldName" to folders.name,
                "directoryName" to remove[directory].method!!.name,
            ),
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
