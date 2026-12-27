package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_VOICE_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.mtndalepatches.patches.common.fillNames
import app.morphe.patcher.patch.mutableClassDefBy
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import app.mtndalepatches.patches.common.requireMatches
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private const val VOICE = "$SWIFTKEY_RUNTIME/VoiceRoute;"
private const val NAMES = "$SWIFTKEY_RUNTIME/VoiceNames;"
private const val LISTEN = "Landroid/speech/SpeechRecognizer;->startListening(Landroid/content/Intent;)V"

/** Which speech service SwiftKey records with. */
private object SpeechComponent : Fingerprint(
    parameters = listOf("Landroid/content/pm/PackageManager;"),
    returnType = "Landroid/content/ComponentName;",
    strings = listOf("android.speech.RecognitionService"),
)

/** Whether SwiftKey's own voice panel is used: it asks whether there is a speech service. */
private object OwnPanel : Fingerprint(
    classFingerprint = SpeechComponent,
    parameters = emptyList(),
    returnType = "Z",
    custom = { method, _ -> method.calls(SpeechComponent.method) },
)

/** Picks the voice route on a mic tap: own panel, Google's voice keyboard, a popup, or "no voice app". */
private object MicTapped : Fingerprint(
    // Two Compose lambdas ask the same question and return a value; only the tap handler returns nothing.
    returnType = "V",
    custom = { method, _ -> method.calls(OwnPanel.method) },
)

private fun Method.calls(target: Method) =
    implementation?.instructions?.any {
        val called = (it as? ReferenceInstruction)?.reference as? MethodReference
        called != null && called.definingClass == target.definingClass && called.name == target.name &&
            called.returnType == target.returnType
    } == true

/** Builds SwiftKey's voice consent card, whose text says the audio goes to Google. */
private object ConsentCard : Fingerprint(
    filters = listOf(resourceLiteral(ResourceType.STRING, "google_multimodal_message")),
)

/** Where [this] formats the message of a [card], if it does. */
private fun Method.rendersCard(card: String): Int? {
    val code = implementation?.instructions?.toList() ?: return null
    return code.indices.singleOrNull { index ->
        (code[index] as? ReferenceInstruction)?.reference?.toString()?.endsWith(
            "->getString(I[Ljava/lang/Object;)Ljava/lang/String;",
        ) == true && code.subList(maxOf(0, index - 8), index).any {
            val field = (it as? ReferenceInstruction)?.reference as? FieldReference
            field?.definingClass == card && field.type == "[Ljava/lang/Object;"
        }
    }
}

/** Turns a recognizer's result bundle into SwiftKey's list of guesses, leaving out blank ones. */
private object Guesses : Fingerprint(
    parameters = listOf("Landroid/os/Bundle;"),
    returnType = "Ljava/util/List;",
    strings = listOf("results_recognition", "confidence_scores"),
)

/** The one place SwiftKey starts listening. */
private object StartListening : Fingerprint(
    custom = { method, _ ->
        method.implementation?.instructions?.any { (it as? ReferenceInstruction)?.reference?.toString() == LISTEN } == true
    },
)

/** Runs the engine's tasks one at a time. */
private object TaskRunner : Fingerprint(strings = listOf("Failed to load dynamic model:\n"))

private val helperVisible = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val app = doc.getElementsByTagName("application").item(0) as Element
            val manifest = doc.documentElement
            val queries = manifest.getElementsByTagName("queries").item(0) as? Element
                ?: doc.createElement("queries").also { manifest.insertBefore(it, app) }
            queries.appendChild(doc.createElement("package").apply {
                setAttributeNS(android, "android:name", "app.mtndale.voice")
            })
        }
    }
}

private val voiceMarker = featureMarker(SWIFTKEY_VOICE_CONFIG)

@Suppress("unused")
val swiftKeyOfflineVoice = patch(
    name = "Offline voice typing",
    description = "Sends the microphone to the Mtndale Voice helper app, which types on the phone. No Google voice.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, helperVisible, voiceMarker, swiftKeyKeyFeedback)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val speech = SpeechComponent.method.definingClass
        val context = SpeechComponent.classDef.fields.toList()
            .filter { it.type == "Landroid/content/Context;" }
            .let { requireMatches(it, 1).single().name }
        SpeechComponent.method.addInstructions(
            0,
            """
                invoke-static {p1}, $VOICE->component(Landroid/content/pm/PackageManager;)Landroid/content/ComponentName;
                move-result-object v0
                return-object v0
            """.trimIndent(),
        )
        // Always SwiftKey's own panel: its other answers lead to Google's voice keyboard or popup.
        OwnPanel.method.addInstructions(0, "const/4 v0, 0x1\nreturn v0")
        val tapped = MicTapped.method
        val code = tapped.implementation!!.instructions.toList()
        val asked = code.indices.single {
            val called = (code[it] as? ReferenceInstruction)?.reference as? MethodReference
            called?.definingClass == speech && called.name == OwnPanel.method.name && called.returnType == "Z"
        }
        val route = (code[asked] as Instruction35c).registerC
        val result = code[asked + 1]
        check(result.opcode == Opcode.MOVE_RESULT)
        val answer = (result as OneRegisterInstruction).registerA
        // The added code reads the owner again after the answer is written, and only takes low registers.
        check(answer != route && answer < 16 && route < 16)
        // Without a helper that can type, stop here: the later branches can hand the microphone to Google.
        tapped.addInstructionsWithLabels(
            asked + 2,
            """
                iget-object v$answer, v$route, $speech->$context:Landroid/content/Context;
                invoke-static {v$answer}, $VOICE->ready(Landroid/content/Context;)Z
                move-result v$answer
                if-nez v$answer, :installed
                iget-object v$answer, v$route, $speech->$context:Landroid/content/Context;
                invoke-static {v$answer}, $VOICE->setup(Landroid/content/Context;)V
                return-void
            """.trimIndent(),
            ExternalLabel("installed", tapped.getInstruction(asked + 2)),
        )

        // The helper has to be able to take back live words that turned out to be nothing. SwiftKey ignores a
        // blank guess, so a bundle marked for that gives one empty guess instead.
        val guesses = Guesses.matchAll().map { it.method }.distinct().let {
            check(it.size == 1) { "Expected one result reader, found ${it.size}" }
            it.single()
        }
        val guess = guesses.implementation!!.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference as? MethodReference
        }.single {
            it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;", "Ljava/lang/Float;")
        }.definingClass
        guesses.addInstructionsWithLabels(
            0,
            """
                const-string v0, "app.mtndale.clear"
                invoke-virtual {p0, v0}, Landroid/os/BaseBundle;->getBoolean(Ljava/lang/String;)Z
                move-result v0
                if-eqz v0, :words
                new-instance v0, Ljava/util/ArrayList;
                invoke-direct {v0}, Ljava/util/ArrayList;-><init>()V
                new-instance v1, $guess
                const-string v2, ""
                const/4 v3, 0x0
                invoke-direct {v1, v2, v3}, $guess-><init>(Ljava/lang/String;Ljava/lang/Float;)V
                invoke-virtual {v0, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
                return-object v0
            """.trimIndent(),
            ExternalLabel("words", guesses.getInstruction(0)),
        )

        // Each dictation takes the names SwiftKey has learned along.
        val listen = StartListening.matchAll().map { it.method }.distinct().let {
            check(it.size == 1) { "Expected one place that starts listening, found ${it.size}" }
            it.single()
        }
        val start = listen.implementation!!.instructions.toList()
        val at = start.indices.single { (start[it] as? ReferenceInstruction)?.reference?.toString() == LISTEN }
        val intent = (start[at] as Instruction35c).registerD
        listen.addInstructions(at, "invoke-static {v$intent}, $NAMES->add(Landroid/content/Intent;)V")

        // They are copied whenever SwiftKey writes its learned words; its own add-word task shows the way there.
        val add = AddWordTask.method
        val addCode = add.implementation!!.instructions.toList()
        fun field(index: Int) = (addCode[index] as? ReferenceInstruction)?.reference as? FieldReference
        fun called(index: Int) = (addCode[index] as? ReferenceInstruction)?.reference as? MethodReference
        val contextType = add.parameterTypes.single().toString()
        // The task asks whether a consent change is waiting, then whether the engine is ready.
        val answers = addCode.indices.filter { called(it)?.returnType == "Z" }
        val ready = called(answers[1])!!
        val engine = addCode.indices.firstNotNullOf { field(it)?.takeIf { f ->
            f.definingClass == contextType && f.type == ready.definingClass
        } }
        val trainer = addCode.indices.first { called(it)?.name == "getTrainer" }
        val session = (trainer downTo 0).firstNotNullOf { field(it)?.takeIf { f -> f.definingClass == ready.definingClass } }
        val write = mutableClassDefBy(contextType).methods.single { method ->
            method.returnType == "V" && method.parameterTypes.isEmpty() && method.implementation?.instructions?.any {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "Couldn't write user model"
            } == true
        }
        mutableClassDefBy(NAMES).fillNames(
            mapOf("engineFieldName" to engine.name, "readyName" to ready.name, "sessionFieldName" to session.name),
        )
        write.addInstructions(0, "invoke-static/range {p0 .. p0}, $NAMES->learned(Ljava/lang/Object;)V")
        // A write can be long in coming, so they are also copied as the engine works through its tasks.
        val runner = TaskRunner.method.definingClass
        val owner = mutableClassDefBy(runner).fields.single { it.type == contextType }.name
        val each = mutableClassDefBy(runner).methods.single { method ->
            method.parameterTypes.size == 1 && method.implementation?.instructions?.any {
                val call = (it as? ReferenceInstruction)?.reference as? MethodReference
                call?.parameterTypes?.map(CharSequence::toString) == listOf(contextType) && call.returnType == "V"
            } == true
        }
        each.addInstructions(
            0,
            """
                iget-object v0, p0, $runner->$owner:$contextType
                invoke-static {v0}, $NAMES->soon(Ljava/lang/Object;)V
            """.trimIndent(),
        )

        // The card is a plain record; swap the call that turns its message id into text.
        val built = ConsentCard.method.implementation!!.instructions.toList()
        val card = built.drop(ConsentCard.instructionMatches.first().index)
            .firstNotNullOf { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { call -> call.name == "<init>" } }
            .definingClass
        val renderer = Fingerprint(
            custom = { method, _ -> method.rendersCard(card) != null },
        ).matchAll().map { it.method }.distinct().let {
            check(it.size == 1) { "Expected one consent card renderer, found ${it.size}" }
            it.single()
        }
        val text = renderer.rendersCard(card)!!
        val call = renderer.implementation!!.instructions.toList()[text] as Instruction35c
        renderer.replaceInstruction(
            text,
            "invoke-static {v${call.registerC}, v${call.registerD}, v${call.registerE}}, " +
                "$VOICE->cardText(Landroid/content/Context;I[Ljava/lang/Object;)Ljava/lang/String;",
        )
    }
}
