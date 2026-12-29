package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.SWIFTKEY_AI_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.fakh.patches.shared.methodsWith
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private object AppContext : Fingerprint(
    definingClass = "Lcom/touchtype/SwiftKeyApplication;",
    name = "attachBaseContext",
    parameters = listOf("Landroid/content/Context;"),
    returnType = "V",
)

// Nothing below names a scrambled class or member: targets are found by their text and the calls they make, the
// remote settings models by what their toString() says, and the names the patched code needs are read from the match.

private fun Method.calls(definingClass: String, name: String) = implementation?.instructions?.any {
    val call = (it as? ReferenceInstruction)?.reference as? MethodReference
    call?.definingClass == definingClass && call.name == name
} == true

/** Whether this phone may show Copilot: by country. */
private object CopilotVisibility : Fingerprint(
    parameters = emptyList(),
    returnType = "Z",
    filters = listOf(methodCall(definingClass = "Ljava/util/Locale;", name = "getCountry")),
    custom = { method, _ ->
        method.calls("Ljava/util/Locale;", "getCountry") && method.calls("Ljava/util/Set;", "contains")
    },
)

private object BingBarModel : Fingerprint(
    returnType = "Ljava/lang/Object;",
    strings = listOf("preference_bing_suggestions_bar_enabled", "pref_bing_recommender_last_autosuggestions_query"),
    custom = { method, _ -> method.parameterTypes.any { it.toString() == "Landroid/view/inputmethod/EditorInfo;" } },
)

private object HomeHiddenPreferences : Fingerprint(
    definingClass = "Lcom/touchtype/materialsettingsx/HomeScreenFragment;",
    parameters = emptyList(),
    returnType = "Ljava/util/List;",
    strings = listOf("rewardsUpsellConfigRepository"),
)

/** The state of the account page, whose toString() names its Rewards part. */
private object AccountPageState : Fingerprint(
    name = "toString",
    parameters = emptyList(),
    returnType = "Ljava/lang/String;",
    strings = listOf(", rewardsState="),
)

/**
 * The account page draws its Rewards card only while the Rewards state is the visible one: the one place that reads
 * that state and asks its type.
 */
private fun rewardsCardQuestion(): Pair<MutableMethod, Int> {
    val printed = AccountPageState.method.implementation!!.instructions.toList()
    val label = printed.indices.single {
        (((printed[it] as? ReferenceInstruction)?.reference) as? StringReference)?.string == ", rewardsState="
    }
    val state = (printed.drop(label).first { it.opcode == Opcode.IGET_OBJECT } as ReferenceInstruction).reference as FieldReference
    fun Method.questions(): List<Int> {
        val code = implementation?.instructions?.toList() ?: return emptyList()
        return (1 until code.size).filter {
            code[it].opcode == Opcode.INSTANCE_OF && code[it - 1].opcode == Opcode.IGET_OBJECT &&
                (code[it - 1] as ReferenceInstruction).reference == state
        }
    }
    val (classDef, method) = methodsWith(fieldAccess(definingClass = state.definingClass, name = state.name)) { method, _ ->
        method.questions().isNotEmpty()
    }.singleOrNull() ?: throw PatchException("Rewards card of the account page not found")
    val question = method.questions().single()
    return mutableClassDefBy(classDef.type).methods.first {
        it.name == method.name && it.parameterTypes == method.parameterTypes
    } to question
}

/** A remote settings model, known by the start of its toString(). */
private class ModelDescription(start: String) : Fingerprint(
    name = "toString",
    parameters = emptyList(),
    returnType = "Ljava/lang/String;",
    strings = listOf(start),
)

/** The model's "enabled" flag: the first one its toString() reads. */
private fun enabledFlag(start: String, flags: Int = 1): FieldReference =
    ModelDescription(start).method.implementation!!.instructions
        .firstOf(flags) { it.opcode == Opcode.IGET_BOOLEAN }
        .let { (it as ReferenceInstruction).reference as FieldReference }

private object RichInputSettingsVisibility : Fingerprint(
    definingClass = "Lcom/touchtype/materialsettingsx/richinputsettings/RichInputPreferencesFragment;",
    name = "onCreateView",
    parameters = listOf("Landroid/view/LayoutInflater;", "Landroid/view/ViewGroup;", "Landroid/os/Bundle;"),
    returnType = "Landroid/view/View;",
    filters = listOf(
        resourceLiteral(ResourceType.STRING, "pref_bing_suggestions_bar_enabled_key"),
        methodCall(parameters = emptyList(), returnType = "Z", opcode = Opcode.INVOKE_VIRTUAL),
        resourceLiteral(ResourceType.STRING, "pref_compact_mode_enabled"),
    ),
)

private val installedConfig = featureMarker(SWIFTKEY_AI_CONFIG)

@Suppress("unused")
val swiftKeyHideAiExtras = patch(
    description = "Hides Copilot, Bing, Rewards, Image Creator, Camera Remix, and AI stickers.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyGalleryVisibility, installedConfig)
    extendWith("extensions/swiftkey.mpe")

    execute {
        AppContext.method.addInstructions(0, """
            invoke-static/range {p1 .. p1}, $SWIFTKEY_RUNTIME/AiVisibility;->attach(Landroid/content/Context;)V
        """.trimIndent())

        fun gateRegister(reg: Int) = """
            invoke-static/range {v$reg .. v$reg}, $SWIFTKEY_RUNTIME/AiVisibility;->mayShow(Z)Z
            move-result v$reg
        """.trimIndent()

        val copilot = CopilotVisibility.method
        val returns = copilot.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN }
        check(returns.isNotEmpty()) {
            "Ai extras: the app's code is not as expected (returns.isNotEmpty())"
        }
        for ((index, instruction) in returns.asReversed()) {
            copilot.addInstructions(index, gateRegister((instruction as OneRegisterInstruction).registerA))
        }

        // A null model is the stock "don't show the optional Bing bar" result. This does not
        // change the Compact Mode preference, local prediction engine, or any account checks.
        val bingBar = BingBarModel.method
        val startBing = bingBar.implementation!!.instructions.first()
        check(startBing.opcode == Opcode.IGET_OBJECT) {
            "Ai extras: the app's code is not as expected (startBing.opcode == Opcode.IGET_OBJECT)"
        }
        bingBar.addInstructionsWithLabels(0, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v0
            if-eqz v0, :read_stock_bing_model
            const/4 v0, 0x0
            return-object v0
        """.trimIndent(), ExternalLabel("read_stock_bing_model", startBing))

        // Add a veto to the stock UI-only Rewards row check, not to the Rewards or account repository.
        val settingsHome = HomeHiddenPreferences.method
        val homeInstructions = settingsHome.implementation!!.instructions
        // "Is the Rewards row's setting the Disabled object?"
        val sentinel = homeInstructions.withIndex().single { (index, inst) ->
            val f = (inst as? ReferenceInstruction)?.reference as? FieldReference
            inst.opcode == Opcode.SGET_OBJECT && f?.name == "INSTANCE" &&
                homeInstructions.getOrNull(index + 3)?.opcode == Opcode.IF_EQZ
        }.index
        val equal = (homeInstructions[sentinel + 1] as ReferenceInstruction).reference as MethodReference
        check(
            equal.definingClass.startsWith("Lkotlin/jvm/internal/") && equal.returnType == "Z" &&
                equal.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Object;", "Ljava/lang/Object;"),
        )
        val hidden = homeInstructions[sentinel + 2] as OneRegisterInstruction
        check(hidden.opcode == Opcode.MOVE_RESULT && homeInstructions[sentinel + 3].opcode == Opcode.IF_EQZ) {
            "Ai extras: the app's code is not as expected (hidden.opcode == Opcode.MOVE_RESULT && homeInstructions[sentinel + 3].opcode == Opcode.IF_EQZ)"
        }
        val hiddenReg = hidden.registerA
        settingsHome.addInstructions(sentinel + 3, """
            invoke-static/range {v$hiddenReg .. v$hiddenReg}, $SWIFTKEY_RUNTIME/AiVisibility;->hideFromSettings(Z)Z
            move-result v$hiddenReg
        """.trimIndent())

        // Leave the account state and caller's login logic untouched: only the question whether to draw the Rewards
        // card gets "no".
        val (page, question) = rewardsCardQuestion()
        val shown = (page.implementation!!.instructions.toList()[question] as TwoRegisterInstruction).registerA
        page.addInstructions(question + 1, gateRegister(shown))

        // Hide the Bing feature switch, not the separate Compact Mode or history deletion options.
        val richSettings = RichInputSettingsVisibility.method
        val richCode = richSettings.implementation!!.instructions
        // The first "may it show" question after the Bing switch's key.
        val bingVisibility = RichInputSettingsVisibility.instructionMatches[1].index
        val bingShown = richCode[bingVisibility + 1] as OneRegisterInstruction
        check(bingShown.opcode == Opcode.MOVE_RESULT) {
            "Ai extras: the app's code is not as expected (bingShown.opcode == Opcode.MOVE_RESULT)"
        }
        richSettings.addInstructions(bingVisibility + 2, gateRegister(bingShown.registerA))

        // In the clipboard item's own UI binder, veto only text search and visual search. The
        // existing hidden branch clears the listener and leaves Paste, Pin, and Delete unchanged.
        val textSearch = enabledFlag("ClipboardTextSearch(enabled=")
        val imageSearch = enabledFlag("ClipboardImageSearch(enabled=")
        val clipboardActions = Fingerprint(
            name = "invoke",
            parameters = listOf("Ljava/lang/Object;"),
            returnType = "Ljava/lang/Object;",
            filters = listOf(fieldAccess(definingClass = textSearch.definingClass, type = "Z")),
            custom = { method, _ ->
                method.implementation!!.instructions.any {
                    ((it as? ReferenceInstruction)?.reference as? FieldReference)?.definingClass ==
                        imageSearch.definingClass
                }
            },
        ).method
        val clipboardCode = clipboardActions.implementation!!.instructions
        val flags = listOf(textSearch.toString(), imageSearch.toString())
        val searchToggles = clipboardCode.withIndex().filter { (_, instruction) ->
            instruction.opcode == Opcode.IGET_BOOLEAN &&
                (instruction as ReferenceInstruction).reference.toString() in flags
        }
        check(searchToggles.map { (it.value as ReferenceInstruction).reference.toString() } == flags) {
            "Ai extras: the app's code is not as expected (searchToggles.map { (it.value as ReferenceInstruction).reference.toString() } == flags)"
        }
        for ((index, instruction) in searchToggles.asReversed()) {
            val previous = (clipboardCode[index - 1] as ReferenceInstruction).reference as FieldReference
            val flag = (instruction as ReferenceInstruction).reference as FieldReference
            // The model holding the flag was just read from the growth settings.
            check(previous.type == flag.definingClass) {
                "Ai extras: the app's code is not as expected (previous.type == flag.definingClass)"
            }
            clipboardActions.addInstructions(index + 1, gateRegister((instruction as TwoRegisterInstruction).registerA))
        }

        // Change only the two UI reads. Keep the data models, serializers and stock account paths unchanged.
        val imageCreator = enabledFlag("BingImageCreatorParametersModel(enabled=", flags = 2)
        val cameraRemix = enabledFlag("CameraRemixModel(enabled=")
        val consumers = listOf(
            Fingerprint(
                name = "invoke",
                parameters = emptyList(),
                returnType = "Ljava/lang/Object;",
                filters = listOf(fieldAccess(definingClass = imageCreator.definingClass, name = imageCreator.name)),
            ).method to imageCreator,
            Fingerprint(
                parameters = listOf("Ljava/io/FileInputStream;"),
                returnType = "Z",
                filters = listOf(fieldAccess(definingClass = cameraRemix.definingClass, name = cameraRemix.name)),
            ).method to cameraRemix,
        )
        for ((consumer, flag) in consumers) {
            val read = consumer.implementation!!.instructions.withIndex().single { (_, instruction) ->
                instruction.opcode == Opcode.IGET_BOOLEAN &&
                    (instruction as ReferenceInstruction).reference.toString() == flag.toString()
            }
            consumer.addInstructions(read.index + 1, gateRegister((read.value as TwoRegisterInstruction).registerA))
        }
    }
}
