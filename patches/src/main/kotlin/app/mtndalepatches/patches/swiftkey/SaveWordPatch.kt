package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.notNullOf
import app.mtndalepatches.patches.common.indexOfFirstOf
import app.mtndalepatches.patches.common.lastOf
import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.implement
import app.mtndalepatches.patches.common.SWIFTKEY_SAVE_WORD_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags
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
    .firstOf { it.definingClass == constructor.definingClass && it.type == "Landroid/content/Context;" }

/** SwiftKey's own task that adds a word to what it has learned. */
internal object AddWordTask : Fingerprint(strings = listOf("User model must be writable when calling addToUserModel"))

/** SwiftKey's own task that removes a word, which also notes it for the user's synced words. */
private object RemoveWordTask : Fingerprint(strings = listOf("User model must be writable when calling removeTerm"))

private val Instruction.field get() = (this as? ReferenceInstruction)?.reference as? FieldReference
private val Instruction.method get() = (this as? ReferenceInstruction)?.reference as? MethodReference
private val Instruction.type get() = ((this as? ReferenceInstruction)?.reference as? TypeReference)?.type

private val saveWordMarker = featureMarker(SWIFTKEY_SAVE_WORD_CONFIG)

@Suppress("unused")
val swiftKeySaveWord = patch(
    description = "Adds a switch to save a word by holding it in the suggestion bar.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, saveWordMarker, swiftKeyKeyFeedback)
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
        check(shown.index > no.index && no.index > ok.index) {
            "Save word: the app's code is not as expected (shown.index > no.index && no.index > ok.index)"
        }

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
        val asked = addCode.indexOfFirstOf(2) { it.method?.returnType == "Z" }
        val consent = addCode[asked].method!!
        val preferencesRead = addCode.take(asked).lastOf(3) { it.field != null }.field!!
        val holderType = preferencesRead.definingClass
        val ready = addCode.drop(asked + 1).firstOf { it.method?.returnType == "Z" }.method!!
        val engineType = ready.definingClass
        val engine = addCode.firstOf { it.field?.definingClass == contextType && it.field?.type == engineType }.field!!
        val trainer = addCode.indexOfFirstOf { it.method?.name == "getTrainer" }
        val session = addCode.take(trainer).lastOf { it.field?.definingClass == engineType }.field!!
        val write = classDefBy(contextType).methods.single { method ->
            method.returnType == "V" && method.parameterTypes.isEmpty() && method.implementation?.instructions?.any {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "Couldn't write user model"
            } == true
        }

        // Where SwiftKey queues that task: it checks Incognito and consent, wraps the task and hands it to the service.
        val send = Fingerprint(
            filters = listOf(methodCall(definingClass = consent.definingClass, name = consent.name)),
            custom = { method, _ ->
                val code = method.implementation?.instructions?.toList().orEmpty()
                method.definingClass != add.definingClass && code.any { it.type == add.definingClass } &&
                    code.any { it.method?.toString() == consent.toString() }
            },
        ).method
        val sendCode = send.implementation!!.instructions.toList()
        // The holder keeps its members untyped, so each is known by what it is cast to after being read.
        fun held(wanted: (String) -> Boolean): Pair<String, String> {
            val index = sendCode.indices.firstOf { index ->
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
        val state = sendCode.notNullOf { instruction -> instruction.field?.takeIf { isIncognito(it.type) && it.definingClass != it.type } }
        val mode = held { it == state.definingClass }.first
        val made = sendCode.indexOfFirstOf { it.type == add.definingClass }
        val wrapper = sendCode.drop(made + 1).firstOf(3) { instruction ->
            instruction.opcode == Opcode.NEW_INSTANCE &&
                classDefByOrNull(instruction.type!!)?.fields?.toList()?.size == 1
        }.type!!
        val wrapperField = classDefBy(wrapper).fields.single()
        val submit = sendCode.drop(made + 1).mapNotNull { it.method }.firstOf { call ->
            call.parameterTypes.size == 1 && call.parameterTypes[0].toString() in classDefBy(wrapper).interfaces
        }
        val service = held { it == submit.definingClass }.first

        // Removing a word writes the list of removals in a folder reached through the engine's model handler.
        val remove = RemoveWordTask.method.implementation!!.instructions.toList()
        val directory = remove.indexOfFirstOf { it.method?.returnType == "Ljava/io/File;" }
        val (handler, store, folders) = remove.take(directory).mapNotNull { it.field }.takeLast(3)
        check(handler.definingClass == engineType && store.definingClass == handler.type &&
            folders.definingClass == store.type)

        // SwiftKey's own classes take the extension's interfaces, each method using the members found above.
        val bridge = SAVE_WORD.removeSuffix(";")
        fun public(type: String) = classDefBy(type).also { check(AccessFlags.PUBLIC.isSet(it.accessFlags)) { type } }
        fun invoke(type: String) =
            if (AccessFlags.INTERFACE.isSet(public(type).accessFlags)) "invoke-interface" else "invoke-virtual"
        fun MethodReference.smali() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"
        fun FieldReference.smali() = "$definingClass->$name:$type"
        fun bridged(type: String, role: String) = mutableClassDefBy(type).also { it.implement("$bridge\$$role;") }

        val controller = popup.parameterTypes[4].toString()
        val holderField = classDefBy(controller).fields.single { it.type == holderType }
        bridged(controller, "Controller").addMethod("mtndaleHolder", emptyList(), "Ljava/lang/Object;", 1, """
            iget-object v0, p0, ${holderField.smali()}
            return-object v0
        """)

        val holder = classDefBy(holderType)
        fun member(name: String) = holder.fields.single { it.name == name }.smali()
        check(AccessFlags.PUBLIC.isSet(public(wrapper).accessFlags)) {
            "Save word: the app's code is not as expected (AccessFlags.PUBLIC.isSet(public(wrapper).accessFlags))"
        }
        val queued = submit.parameterTypes[0].toString()
        bridged(holderType, "Learner").apply {
            addMethod("mtndaleIncognitoState", emptyList(), "Ljava/lang/Object;", 1, """
                iget-object v0, p0, ${member(mode)}
                check-cast v0, ${state.definingClass}
                iget-object v0, v0, ${state.smali()}
                return-object v0
            """)
            addMethod("mtndaleConsentPending", emptyList(), "Z", 1, """
                iget-object v0, p0, ${member(preferencesRead.name)}
                check-cast v0, ${consent.definingClass}
                ${invoke(consent.definingClass)} {v0}, ${consent.smali()}
                move-result v0
                return v0
            """)
            addMethod("mtndaleWrapperClass", emptyList(), "Ljava/lang/Class;", 1, """
                const-class v0, $wrapper
                return-object v0
            """)
            addMethod("mtndaleSubmit", listOf("Ljava/lang/Object;"), "V", 1, """
                iget-object v0, p0, ${member(service)}
                check-cast v0, ${submit.definingClass}
                check-cast p1, $queued
                ${invoke(submit.definingClass)} {v0, p1}, ${submit.smali()}
                return-void
            """)
        }

        val taskType = wrapperField.type
        bridged(wrapper, "Wrapper").addMethod("mtndaleTask", listOf("Ljava/lang/Object;"), "V", 0, """
            check-cast p1, $taskType
            iput-object p1, p0, ${wrapperField.smali()}
            return-void
        """)
        // The extension's task becomes SwiftKey's own kind.
        val task = public(taskType)
        check(AccessFlags.INTERFACE.isSet(task.accessFlags) && task.interfaces.isEmpty()) {
            "Save word: the app's code is not as expected (AccessFlags.INTERFACE.isSet(task.accessFlags) && task.interfaces.isEmpty())"
        }
        val run = task.methods.single()
        check(run.returnType == "V" && run.parameterTypes.map(CharSequence::toString) == listOf(contextType)) {
            "Save word: the app's code is not as expected (run.returnType == \"V\" && run.parameterTypes.map(CharSequence::toString) == listOf(contextType))"
        }
        mutableClassDefBy("$bridge\$Task;").apply {
            implement(taskType)
            addMethod(run.name, listOf(contextType), "V", 0, """
                invoke-virtual {p0, p1}, $type->mtndaleRun(Ljava/lang/Object;)V
                return-void
            """)
        }

        bridged(contextType, "Running").apply {
            addMethod("mtndaleEngine", emptyList(), "Ljava/lang/Object;", 1, """
                iget-object v0, p0, ${engine.smali()}
                return-object v0
            """)
            addMethod("mtndaleWrite", emptyList(), "V", 0, """
                invoke-virtual {p0}, $contextType->${write.name}()V
                return-void
            """)
        }
        val directoryMethod = remove[directory].method!!
        bridged(engineType, "Engine").apply {
            addMethod("mtndaleReady", emptyList(), "Z", 1, """
                ${invoke(engineType)} {p0}, ${ready.smali()}
                move-result v0
                return v0
            """)
            addMethod("mtndaleSession", emptyList(), "Ljava/lang/Object;", 1, """
                iget-object v0, p0, ${session.smali()}
                return-object v0
            """)
            addMethod("mtndaleDirectory", emptyList(), "Ljava/io/File;", 1, """
                iget-object v0, p0, ${handler.smali()}
                iget-object v0, v0, ${store.smali()}
                iget-object v0, v0, ${folders.smali()}
                ${invoke(directoryMethod.definingClass)} {v0}, ${directoryMethod.smali()}
                move-result-object v0
                return-object v0
            """)
        }
    }
}
