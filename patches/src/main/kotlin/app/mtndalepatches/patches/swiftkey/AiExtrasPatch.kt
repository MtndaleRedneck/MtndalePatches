package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_AI_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction

private object AppContext : Fingerprint(
    definingClass = "Lcom/touchtype/SwiftKeyApplication;",
    name = "attachBaseContext",
    parameters = listOf("Landroid/content/Context;"),
    returnType = "V",
)

private object CopilotVisibility : Fingerprint(
    definingClass = "Lu20/a;",
    name = "b",
    parameters = emptyList(),
    returnType = "Z",
)

private object ImageCreatorConsumer : Fingerprint(
    definingClass = "Lbb0/a0;",
    name = "invoke",
    parameters = emptyList(),
    returnType = "Ljava/lang/Object;",
)

private object CameraRemixConsumer : Fingerprint(
    definingClass = "Lb80/a;",
    name = "a",
)

private object BingBarModel : Fingerprint(
    definingClass = "Led0/v;",
    name = "a",
    parameters = listOf("Led0/v;", "Landroid/view/inputmethod/EditorInfo;", "Lem0/c;"),
    returnType = "Ljava/lang/Object;",
)

private object HomeHiddenPreferences : Fingerprint(
    definingClass = "Lcom/touchtype/materialsettingsx/HomeScreenFragment;",
    name = "B",
    parameters = emptyList(),
    returnType = "Ljava/util/List;",
)

private object RewardsAccountCard : Fingerprint(
    definingClass = "Lyf0/m;",
    name = "g",
    parameters = listOf("I", "Lj3/t;", "Lnm0/a;", "Lv2/q;"),
    returnType = "V",
)

private object ClipboardItemMenu : Fingerprint(
    definingClass = "Lmb0/s;",
    name = "invoke",
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
)

private object RichInputSettingsVisibility : Fingerprint(
    definingClass = "Lcom/touchtype/materialsettingsx/richinputsettings/RichInputPreferencesFragment;",
    name = "onCreateView",
    parameters = listOf("Landroid/view/LayoutInflater;", "Landroid/view/ViewGroup;", "Landroid/os/Bundle;"),
    returnType = "Landroid/view/View;",
)

private val installedConfig = featureMarker(SWIFTKEY_AI_CONFIG)

@Suppress("unused")
val swiftKeyHideAiExtras = patch(
    name = "Hide AI extras",
    description = "Hides optional Copilot, Bing, Rewards, Image Creator, Camera Remix, and AI sticker surfaces without replacing the prediction engine.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    category("AI and privacy")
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
        check(returns.isNotEmpty())
        for ((index, instruction) in returns.asReversed()) {
            copilot.addInstructions(index, gateRegister((instruction as OneRegisterInstruction).registerA))
        }

        // A null model is the stock "don't show the optional Bing bar" result. This does not
        // change the Compact Mode preference, local prediction engine, or any account checks.
        val bingBar = BingBarModel.method
        val startBing = bingBar.implementation!!.instructions.first()
        check(startBing.opcode == Opcode.IGET_OBJECT)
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
        val sentinel = homeInstructions.withIndex().single { (_, inst) ->
            val f = (inst as? ReferenceInstruction)?.reference as? FieldReference
            inst.opcode == Opcode.SGET_OBJECT && f?.definingClass == "Ld90/e;" && f.name == "INSTANCE"
        }.index
        val equal = (homeInstructions[sentinel + 1] as ReferenceInstruction).reference as MethodReference
        check(equal.definingClass == "Lkotlin/jvm/internal/o;" && equal.name == "b" && equal.returnType == "Z")
        val hidden = homeInstructions[sentinel + 2] as OneRegisterInstruction
        check(hidden.opcode == Opcode.MOVE_RESULT && homeInstructions[sentinel + 3].opcode == Opcode.IF_EQZ)
        val hiddenReg = hidden.registerA
        settingsHome.addInstructions(sentinel + 3, """
            invoke-static/range {v$hiddenReg .. v$hiddenReg}, $SWIFTKEY_RUNTIME/AiVisibility;->hideFromSettings(Z)Z
            move-result v$hiddenReg
        """.trimIndent())

        // Leave the account state and caller's login logic untouched. Balance the native Compose
        // restart group when emitting no Rewards card, rather than jumping into its skip branch.
        val card = RewardsAccountCard.method
        val cardCode = card.implementation!!.instructions
        fun callIs(index: Int, expected: String) =
            ((cardCode[index] as? ReferenceInstruction)?.reference as? MethodReference)?.toString() == expected
        check(card.implementation!!.registerCount == 14)
        check(callIs(3, "Lv2/q;->Z(I)Lv2/q;") && callIs(4, "Lv2/q;->h(Ljava/lang/Object;)Z"))
        check(callIs(68, "Lv2/q;->R()V") && callIs(70, "Lv2/q;->r()Lv2/x1;"))
        check(cardCode[69].opcode == Opcode.MOVE_OBJECT && cardCode[77].opcode == Opcode.RETURN_VOID)
        card.addInstructionsWithLabels(4, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v0
            if-nez v0, :finish_rewards_group
        """.trimIndent(), ExternalLabel("finish_rewards_group", cardCode[69]))

        // Hide the Bing feature switch, not the separate Compact Mode or history deletion options.
        val richSettings = RichInputSettingsVisibility.method
        val richCode = richSettings.implementation!!.instructions
        val visibilityChecks = richCode.withIndex().filter { (_, inst) ->
            val call = (inst as? ReferenceInstruction)?.reference as? MethodReference
            inst.opcode == Opcode.INVOKE_VIRTUAL && call?.definingClass == "La60/c;" && call.name == "a" && call.returnType == "Z"
        }
        check(visibilityChecks.size == 4)
        val bingSwitchId = richCode.withIndex().first { (_, inst) ->
            (inst as? NarrowLiteralInstruction)?.narrowLiteral == 0x7f140856
        }.index
        val compactId = richCode.withIndex().first { (_, inst) ->
            (inst as? NarrowLiteralInstruction)?.narrowLiteral == 0x7f140868
        }.index
        val bingVisibility = visibilityChecks.first().index
        check(bingVisibility in (bingSwitchId + 1) until compactId)
        val bingShown = richCode[bingVisibility + 1] as OneRegisterInstruction
        check(bingShown.opcode == Opcode.MOVE_RESULT)
        richSettings.addInstructions(bingVisibility + 2, gateRegister(bingShown.registerA))

        // In the clipboard item's own UI binder, veto only text search and visual search. The
        // existing hidden branch clears the listener and leaves Paste, Pin, and Delete unchanged.
        val clipboardActions = ClipboardItemMenu.method
        val clipboardCode = clipboardActions.implementation!!.instructions
        val searchToggles = clipboardCode.withIndex().filter { (_, instruction) ->
            val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            instruction.opcode == Opcode.IGET_BOOLEAN && field?.name == "a" &&
                field.definingClass in setOf("Lc80/g;", "Lc80/d;")
        }
        check(searchToggles.map { ((it.value as ReferenceInstruction).reference as FieldReference).definingClass } ==
            listOf("Lc80/g;", "Lc80/d;"))
        for ((index, instruction) in searchToggles.asReversed()) {
            val previous = (clipboardCode[index - 1] as ReferenceInstruction).reference as FieldReference
            check(previous.definingClass == "Lc80/u;" && previous.name in setOf("b", "c"))
            clipboardActions.addInstructions(index + 1, gateRegister((instruction as TwoRegisterInstruction).registerA))
        }

        // Change only the two UI reads. Keep the data models, serializers and stock account paths unchanged.
        for ((consumer, owner) in listOf(ImageCreatorConsumer.method to "Ld80/c;", CameraRemixConsumer.method to "Lf80/c;")) {
            val read = consumer.implementation!!.instructions.withIndex().single { (_, instruction) ->
                val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
                instruction.opcode == Opcode.IGET_BOOLEAN && field?.definingClass == owner && field.name == "a"
            }
            consumer.addInstructions(read.index + 1, gateRegister((read.value as TwoRegisterInstruction).registerA))
        }
    }
}
