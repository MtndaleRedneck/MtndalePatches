package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_PANEL_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c

private const val SWITCHES = "$SWIFTKEY_RUNTIME/Switches;"

/** Builds the emoji panel's row of tabs: Emoji, GIF, stickers, camera. */
private object PanelTabs : Fingerprint(
    definingClass = "Lue0/j;",
    name = "<init>",
    parameters = listOf("Lob0/u3;", "Lh40/a;"),
    returnType = "V",
)

/** Every request to open the panel on a tab, from the toolbar, a key or a link, makes one of these. */
private object PanelRequest : Fingerprint(definingClass = "Lob0/o3;", name = "<init>", returnType = "V")

private val panelMarker = featureMarker(SWIFTKEY_PANEL_CONFIG)

@Suppress("unused")
val swiftKeyEmojiPanel = patch(
    description = "Adds switches that remove stickers and the camera from the emoji panel.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, panelMarker)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val tabs = PanelTabs.method
        val code = tabs.implementation!!.instructions
        val (add, call) = code.withIndex().single { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference.toString() ==
                "Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z"
        }
        // The loop skips the "all" tab just above; the instruction after the add returns to the loop head.
        check(code[add - 1].opcode == Opcode.IF_NE || code[add - 1].opcode == Opcode.GOTO)
        check(code[add + 1].opcode == Opcode.GOTO)
        val tab = (call as Instruction35c).registerD
        val spare = (code[add - 3] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA
        check(code[add - 3].opcode == Opcode.SGET_OBJECT && spare != tab)
        val list = call.registerC
        val loop = code[add + 1]
        // The "all" test above jumps straight to the add, so the add itself is replaced by the check.
        tabs.replaceInstruction(add, "invoke-static {v$tab}, $SWITCHES->tabHidden(Ljava/lang/Object;)Z")
        tabs.addInstructionsWithLabels(
            add + 1,
            """
                move-result v$spare
                if-nez v$spare, :skip
                invoke-virtual {v$list, v$tab}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
            """.trimIndent(),
            ExternalLabel("skip", loop),
        )

        PanelRequest.method.addInstructions(
            0,
            """
                invoke-static/range {p3 .. p3}, $SWITCHES->visibleTab(Ljava/lang/Enum;)Ljava/lang/Enum;
                move-result-object p3
                check-cast p3, Lob0/p4;
            """.trimIndent(),
        )
    }
}
