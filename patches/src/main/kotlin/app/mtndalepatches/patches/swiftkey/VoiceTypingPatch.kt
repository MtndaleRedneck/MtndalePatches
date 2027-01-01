package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.rawResourcePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.smali.ExternalLabel
import app.mtndalepatches.patches.common.SWIFTKEY_VOICE_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.mtndalepatches.patches.common.fillNames
import app.mtndalepatches.patches.common.requireMatches
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.w3c.dom.Element

private const val VOICE = "$SWIFTKEY_RUNTIME/VoiceRoute;"
private const val NAMES = "$SWIFTKEY_RUNTIME/VoiceNames;"
private const val TIDY = "$SWIFTKEY_RUNTIME/tidy/TidyUp;"
private const val LATE = "$SWIFTKEY_RUNTIME/tidy/Dictation;"
private const val PILL = "$SWIFTKEY_RUNTIME/VoiceBar;"

// SwiftKey's own class names change from one release to the next, so these go by the Android speech APIs.

/** Where SwiftKey makes a recognizer, gives it a listener, and starts it. */
private object RecognizerStart : Fingerprint(
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "V",
    filters = listOf(
        methodCall(definingClass = "Landroid/speech/SpeechRecognizer;", name = "setRecognitionListener"),
        methodCall(definingClass = "Landroid/speech/SpeechRecognizer;", name = "startListening"),
    ),
)

/** Where SwiftKey throws its recognizer away. A tap on the mic ends a dictation here, with no results callback. */
private object StockRecognizerEnd : Fingerprint(
    classFingerprint = RecognizerStart,
    parameters = emptyList(),
    returnType = "V",
    filters = listOf(methodCall(definingClass = "Landroid/speech/SpeechRecognizer;", name = "destroy")),
)

/** SwiftKey's listener for one dictation. */
private object DictationListener : Fingerprint(
    name = "onReadyForSpeech",
    parameters = listOf("Landroid/os/Bundle;"),
    returnType = "V",
    custom = { _, classDef ->
        "Landroid/speech/RecognitionListener;" in classDef.interfaces &&
            classDef.methods.any { it.name == "onSegmentResults" }
    },
)

private fun listener(name: String, vararg parameters: String) = Fingerprint(
    classFingerprint = DictationListener,
    name = name,
    parameters = parameters.toList(),
    returnType = "V",
)

/** Keeps the app running while a Cloudflare sign-in waits for the browser. Not reachable by other apps. */
private val tidySignInService = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val app = doc.getElementsByTagName("application").item(0) as Element
            app.appendChild(doc.createElement("service").apply {
                setAttributeNS(android, "android:name", "app.mtndalepatches.extension.swiftkey.tidy.ConnectService")
                setAttributeNS(android, "android:exported", "false")
                setAttributeNS(android, "android:foregroundServiceType", "dataSync")
            })
            val manifest = doc.documentElement
            val held = doc.getElementsByTagName("uses-permission")
            val names = (0 until held.length).map { (held.item(it) as Element).getAttributeNS(android, "name") }
            listOf("INTERNET", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC")
                .map { "android.permission.$it" }.filterNot { it in names }.forEach { permission ->
                    manifest.insertBefore(doc.createElement("uses-permission").apply {
                        setAttributeNS(android, "android:name", permission)
                    }, app)
                }
        }
    }
}

/** Tidy up: notes where a dictation starts and ends, and where the suggestion bar is. */
private val tidyHooks = bytecodePatch {
    dependsOn(tidySignInService)
    execute {
        listener("onReadyForSpeech", "Landroid/os/Bundle;").method
            .addInstructions(0, "invoke-static/range {p0 .. p0}, $TIDY->listening(Ljava/lang/Object;)V")
        mapOf("onPartialResults" to "partial", "onSegmentResults" to "segment", "onResults" to "results")
            .forEach { (callback, hook) ->
                listener(callback, "Landroid/os/Bundle;").method.addInstructions(
                    0,
                    "invoke-static/range {p0 .. p1}, $TIDY->$hook(Ljava/lang/Object;Landroid/os/Bundle;)V",
                )
            }
        for (end in listOf(listener("onEndOfSegmentedSession"), listener("onResults", "Landroid/os/Bundle;"))) {
            end.method.addInstructions(0, "invoke-static/range {p0 .. p0}, $TIDY->heard(Ljava/lang/Object;)V")
        }
        StockRecognizerEnd.method.addInstructions(0, "invoke-static/range {p0 .. p0}, $TIDY->stopped(Ljava/lang/Object;)V")
        // Which holder each listener belongs to, so throwing away an older recognizer ends nothing.
        val starting = RecognizerStart.method
        val set = RecognizerStart.instructionMatches.first()
        val listenerRegister = set.getInstruction<FiveRegisterInstruction>().registerD
        starting.addInstructions(set.index, "invoke-static {p0, v$listenerRegister}, $TIDY->attached(Ljava/lang/Object;Ljava/lang/Object;)V")
        StockInputStart.method.addInstructions(
            0,
            "invoke-static/range {p0 .. p0}, $TIDY->inputStarted(Landroid/inputmethodservice/InputMethodService;)V",
        )
        StockInputEnd.method.addInstructions(0, "invoke-static {}, $TIDY->inputFinished()V")
        val bar = StockCandidateContainer.method
        bar.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
            .map { it.index }.asReversed()
            .also { check(it.isNotEmpty()) }
            .forEach { bar.addInstructions(it, "invoke-static/range {p0 .. p0}, $TIDY->suggestionBar(Landroid/view/View;)V") }
    }
}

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
    filters = listOf(callTo(SpeechComponent.method)),
    custom = { method, _ -> method.calls(SpeechComponent.method) },
)

/** Picks the voice route on a mic tap: own panel, Google's voice keyboard, a popup, or "no voice app". */
private object MicTapped : Fingerprint(
    // Two Compose lambdas ask the same question and return a value; only the tap handler returns nothing.
    returnType = "V",
    filters = listOf(callTo(OwnPanel.method)),
    custom = { method, _ -> method.calls(OwnPanel.method) },
)

/** Narrows a search to the callers of [target] through the patcher's index. */
private fun callTo(target: Method) =
    methodCall(definingClass = target.definingClass, name = target.name, returnType = target.returnType)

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

/** SwiftKey's own voice panel: back, language, status and microphone. */
private object VoicePanel : Fingerprint(
    name = "<init>",
    filters = listOf(resourceLiteral(ResourceType.LAYOUT, "multi_modal_voice_layout")),
)

/** Turns a recognizer's result bundle into SwiftKey's list of guesses, leaving out blank ones. */
private object Guesses : Fingerprint(
    parameters = listOf("Landroid/os/Bundle;"),
    returnType = "Ljava/util/List;",
    strings = listOf("results_recognition", "confidence_scores"),
)

/** Runs the engine's tasks one at a time. */
private object TaskRunner : Fingerprint(strings = listOf("Failed to load dynamic model:\n"))

private const val VOICE_PACKAGE = "app.mtndalepatches.extension.swiftkey.voice"

/** The speech service, in a process of its own, and the model download. Neither is reachable by other apps. */
private val voiceServices = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val app = doc.getElementsByTagName("application").item(0) as Element
            val manifest = doc.documentElement
            fun service(name: String) = doc.createElement("service").apply {
                setAttributeNS(android, "android:name", "$VOICE_PACKAGE.$name")
                setAttributeNS(android, "android:exported", "false")
                app.appendChild(this)
            }
            val recognizer = service("VoiceService")
            recognizer.setAttributeNS(android, "android:process", ":mtndalevoice")
            val filter = doc.createElement("intent-filter")
            filter.appendChild(doc.createElement("action").apply {
                setAttributeNS(android, "android:name", "android.speech.RecognitionService")
            })
            recognizer.appendChild(filter)
            service("DownloadService").setAttributeNS(android, "android:foregroundServiceType", "dataSync")
            // Lets the voice process read the mic sounds out of the installed Google speech service.
            val queries = manifest.getElementsByTagName("queries").item(0) as? Element
                ?: doc.createElement("queries").also { manifest.insertBefore(it, app) }
            queries.appendChild(doc.createElement("package").apply {
                setAttributeNS(android, "android:name", "com.google.android.tts")
            })
            val held = doc.getElementsByTagName("uses-permission")
            val names = (0 until held.length).map { (held.item(it) as Element).getAttributeNS(android, "name") }
            listOf(
                "RECORD_AUDIO", "INTERNET", "POST_NOTIFICATIONS", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC",
            ).map { "android.permission.$it" }.filterNot { it in names }.forEach { permission ->
                manifest.insertBefore(doc.createElement("uses-permission").apply {
                    setAttributeNS(android, "android:name", permission)
                }, app)
            }
        }
    }
}

/** The speech engine and the speech detector. The build is described in the resources' own README. */
private val voiceFiles = rawResourcePatch {
    execute {
        mapOf(
            "libsherpa-onnx-jni.so" to "lib/arm64-v8a/libsherpa-onnx-jni.so",
            "libonnxruntime_mtndale.so" to "lib/arm64-v8a/libonnxruntime_mtndale.so",
            "silero_vad.onnx" to "assets/mtndale_silero_vad.onnx",
            // Google's voice search tones, from the Android Open Source Project.
            "mic_on.ogg" to "assets/mtndale_mic_on.ogg",
            "mic_off.ogg" to "assets/mtndale_mic_off.ogg",
        ).forEach { (resource, target) ->
            val file = get(target)
            file.parentFile.mkdirs()
            object {}.javaClass.getResourceAsStream("/swiftkey-voice/$resource")!!.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
        }
    }
}

private val voiceMarker = featureMarker(SWIFTKEY_VOICE_CONFIG)
private val tidyMarker = featureMarker("app.mtndalepatches.enabled.swiftkey.tidy")

@Suppress("unused")
val swiftKeyOfflineVoice = patch(
    name = "Better voice typing",
    description = "Replaces SwiftKey's voice typing model with NVIDIA's Parakeet, running locally on your phone. Automatically cleans up the text and adds proper punctuation. English only.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        swiftKeyPatchSettings, voiceServices, voiceFiles, voiceMarker, swiftKeyKeyFeedback, swiftKeyThemeColor,
    )
    extendWith("extensions/swiftkey.mpe")

    execute {
        StockInputStart.method.addInstructions(
            0,
            "invoke-static/range {p0 .. p0}, $LATE->inputStarted(Landroid/inputmethodservice/InputMethodService;)V",
        )
        StockInputEnd.method.addInstructions(0, "invoke-static {}, $LATE->inputFinished()V")
        // The recognizer a stop from the pill asks to finish.
        val making = RecognizerStart.method
        val attaching = making.implementation!!.instructions.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "setRecognitionListener"
        }
        check(attaching >= 0)
        val (recognizer, heard) = making.getInstruction<FiveRegisterInstruction>(attaching)
            .let { it.registerC to it.registerD }
        making.addInstructions(
            attaching,
            "invoke-static {p0, v$recognizer, v$heard}, $LATE->starting(" +
                "Ljava/lang/Object;Landroid/speech/SpeechRecognizer;Ljava/lang/Object;)V",
        )
        // Words that were sent while dictation went on are not written again.
        listener("onReadyForSpeech", "Landroid/os/Bundle;").method
            .addInstructions(0, "invoke-static/range {p0 .. p1}, $LATE->listening(Ljava/lang/Object;Landroid/os/Bundle;)V")
        // What the voice row's pill shows follows SwiftKey's own listener.
        listener("onReadyForSpeech", "Landroid/os/Bundle;").method
            .addInstructions(0, "invoke-static {}, $PILL->listening()V")
        listener("onRmsChanged", "F").method
            .addInstructions(0, "invoke-static/range {p1 .. p1}, $PILL->level(F)V")
        listener("onError", "I").method.addInstructions(0, "invoke-static {}, $LATE->finished()V")
        listener("onEndOfSegmentedSession").method.addInstructions(0, "invoke-static {}, $LATE->finished()V")
        listener("onResults", "Landroid/os/Bundle;").method.addInstructions(0, "invoke-static {}, $LATE->finished()V")
        StockRecognizerEnd.method
            .addInstructions(0, "invoke-static/range {p0 .. p0}, $LATE->tornDown(Ljava/lang/Object;)V")
        for (callback in listOf("onPartialResults", "onSegmentResults")) {
            val written = listener(callback, "Landroid/os/Bundle;").method
            check(written.implementation!!.registerCount - written.parameterTypes.size - 1 >= 1) {
                "Voice typing: the app's code is not as expected (no spare register for $callback)"
            }
            written.addInstructionsWithLabels(
                0,
                """
                    invoke-static/range {p0 .. p1}, $LATE->allow(Ljava/lang/Object;Landroid/os/Bundle;)Z
                    move-result v0
                    if-nez v0, :write
                    return-void
                """.trimIndent(),
                ExternalLabel("write", written.getInstruction(0)),
            )
        }
        // The closing results always reach SwiftKey, emptied when their words must not be written.
        listener("onResults", "Landroid/os/Bundle;").method.addInstructions(
            0,
            "invoke-static/range {p0 .. p1}, $LATE->closing(Ljava/lang/Object;Landroid/os/Bundle;)V",
        )
        // Added last, so it runs first: a replaced recognizer's listener changes neither text nor what is shown.
        for ((callback, parameters) in listOf(
            "onReadyForSpeech" to listOf("Landroid/os/Bundle;"),
            "onBeginningOfSpeech" to emptyList(),
            "onEndOfSpeech" to emptyList(),
            "onPartialResults" to listOf("Landroid/os/Bundle;"),
            "onSegmentResults" to listOf("Landroid/os/Bundle;"),
            "onResults" to listOf("Landroid/os/Bundle;"),
            "onEndOfSegmentedSession" to emptyList(),
            "onError" to listOf("I"),
        )) {
            val heard = listener(callback, *parameters.toTypedArray()).method
            check(heard.implementation!!.registerCount - heard.parameterTypes.size - 1 >= 1) {
                "Voice typing: the app's code is not as expected (no spare register for $callback)"
            }
            heard.addInstructionsWithLabels(
                0,
                """
                    invoke-static/range {p0 .. p0}, $LATE->current(Ljava/lang/Object;)Z
                    move-result v0
                    if-nez v0, :heard
                    return-void
                """.trimIndent(),
                ExternalLabel("heard", heard.getInstruction(0)),
            )
        }
        val speech = SpeechComponent.method.definingClass
        val context = SpeechComponent.classDef.fields.toList()
            .filter { it.type == "Landroid/content/Context;" }
            .let { requireMatches(it, 1).single().name }
        // Both answers are replaced only while the switch is on; off runs SwiftKey's own code. Each needs a register
        // besides the owner to ask with.
        fun Method.spare() = implementation!!.registerCount - parameterTypes.size - 1
        val component = SpeechComponent.method
        check(component.spare() >= 1) {
            "Voice typing: the app's code is not as expected (component.spare() >= 1)"
        }
        component.addInstructionsWithLabels(
            0,
            """
                iget-object v0, p0, $speech->$context:Landroid/content/Context;
                invoke-static {v0}, $VOICE->on(Landroid/content/Context;)Z
                move-result v0
                if-eqz v0, :stock
                iget-object v0, p0, $speech->$context:Landroid/content/Context;
                invoke-static {v0}, $VOICE->component(Landroid/content/Context;)Landroid/content/ComponentName;
                move-result-object v0
                return-object v0
            """.trimIndent(),
            ExternalLabel("stock", component.getInstruction(0)),
        )
        // Switched on, always SwiftKey's own panel: its other answers lead to Google's voice keyboard or popup.
        val panel = OwnPanel.method
        check(panel.spare() >= 1) {
            "Voice typing: the app's code is not as expected (panel.spare() >= 1)"
        }
        panel.addInstructionsWithLabels(
            0,
            """
                iget-object v0, p0, $speech->$context:Landroid/content/Context;
                invoke-static {v0}, $VOICE->on(Landroid/content/Context;)Z
                move-result v0
                if-eqz v0, :stock
                const/4 v0, 0x1
                return v0
            """.trimIndent(),
            ExternalLabel("stock", panel.getInstruction(0)),
        )
        val panelBuilt = VoicePanel.method
        panelBuilt.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
            .map { it.index }.asReversed()
            .also { check(it.isNotEmpty()) }
            .forEach { panelBuilt.addInstructions(it, "invoke-static/range {p0 .. p0}, $VOICE->panel(Landroid/view/View;)V") }
        val tapped = MicTapped.method
        val code = tapped.implementation!!.instructions.toList()
        val asked = code.indices.single {
            val called = (code[it] as? ReferenceInstruction)?.reference as? MethodReference
            called?.definingClass == speech && called.name == OwnPanel.method.name && called.returnType == "Z"
        }
        val route = (code[asked] as Instruction35c).registerC
        val result = code[asked + 1]
        check(result.opcode == Opcode.MOVE_RESULT) {
            "Voice typing: the app's code is not as expected (result.opcode == Opcode.MOVE_RESULT)"
        }
        val answer = (result as OneRegisterInstruction).registerA
        // The added code reads the owner again after the answer is written, and only takes low registers.
        check(answer != route && answer < 16 && route < 16) {
            "Voice typing: the app's code is not as expected (answer != route && answer < 16 && route < 16)"
        }
        // Switched on without its model, stop here: the later branches can hand the microphone to Google.
        // Asking wrote over SwiftKey's own answer, so its question is asked again: off, that is the stock answer.
        val ask = (code[asked] as ReferenceInstruction).reference as MethodReference
        val question = "${code[asked].opcode.name} {v$route}, $ask"
        tapped.addInstructionsWithLabels(
            asked + 2,
            """
                iget-object v$answer, v$route, $speech->$context:Landroid/content/Context;
                invoke-static {v$answer}, $VOICE->ready(Landroid/content/Context;)Z
                move-result v$answer
                if-nez v$answer, :go
                iget-object v$answer, v$route, $speech->$context:Landroid/content/Context;
                invoke-static {v$answer}, $VOICE->setup(Landroid/content/Context;)V
                return-void
                :go
                $question
                move-result v$answer
            """.trimIndent(),
            ExternalLabel("installed", tapped.getInstruction(asked + 2)),
        )

        // The speech service has to be able to take back live words that turned out to be nothing. SwiftKey ignores a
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

        // The learned words are copied whenever SwiftKey writes its learned words; its own add-word task shows the way there.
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
            // The filters let the patcher's index pick the few methods worth reading.
            filters = listOf(
                fieldAccess(definingClass = card, type = "[Ljava/lang/Object;"),
                methodCall(name = "getString", returnType = "Ljava/lang/String;"),
            ),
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

@Suppress("unused")
val swiftKeyTidyUp = patch(
    name = "Tidy up",
    description = "Adds a Tidy up button that rewrites what you dictated, like Gboard's Rambler. Requires the Better voice typing patch.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyOfflineVoice, tidyHooks, tidyMarker)
}
