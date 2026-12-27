package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_PANEL_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c

private const val SWITCHES = "$SWIFTKEY_RUNTIME/Switches;"

/** The row of tabs above the panel (SwiftKey calls it the Hub): emoji, GIF, stickers, camera. */
private object HubRow : Fingerprint(definingClass = "Lvd0/g;", name = "<init>")

/**
 * The tab a request asks for, by its toolbar item id. The toolbar's Rich media button asks for the last tab used,
 * or stickers, and the row above the panel highlights whatever id is asked for here.
 */
private object AskedTab : Fingerprint(
    definingClass = "Lbb0/p0;",
    name = "<init>",
    parameters = listOf("I", "I", "Ljava/lang/String;", "Ljava/lang/String;"),
)

/** Picks the buttons the toolbar and its menu show. */
private object ToolbarItems : Fingerprint(definingClass = "Lzd0/d1;", name = "o", parameters = listOf("Z"))

/** Every request to open the panel on a tab, from the toolbar, a key or a link, makes one of these. */
private object PanelRequest : Fingerprint(definingClass = "Lob0/o3;", name = "<init>", returnType = "V")

private const val EMOJI_LOCK = "$SWIFTKEY_RUNTIME/EmojiLock;"

/** Builds the emoji panel's pages: guesses, Recent, then the categories. */
private object EmojiPages : Fingerprint(definingClass = "Lwe0/t;", name = "a", returnType = "Ljava/util/ArrayList;")

/** Sets up the touch handling of one emoji button. */
private object EmojiButtonSetup : Fingerprint(definingClass = "Lqp0/i;", name = "l", returnType = "Lze0/d;")

/** Holding an emoji opens the skin tone popup. */
private object EmojiHeld : Fingerprint(definingClass = "Lze0/h;", name = "a", returnType = "V")

/** Draws the skin tone popup. */
private object VariantPopup : Fingerprint(definingClass = "Lwe0/k0;", name = "e", returnType = "V")

private val panelMarker = featureMarker(SWIFTKEY_PANEL_CONFIG)

@Suppress("unused")
val swiftKeyEmojiPanel = patch(
    description = "Adds switches for one emoji tab with locked emoji, and to remove stickers and the camera from the emoji panel.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, panelMarker)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val row = HubRow.method
        val rowCode = row.implementation!!.instructions
        val (read, list) = rowCode.withIndex().single { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference.toString() == "Lbb0/j0;->a:Ljava/util/List;"
        }
        val items = (list as TwoRegisterInstruction).registerA
        val header = list.registerB
        // The list the loop fills next is not created yet, so its register is free here.
        val next = rowCode[read + 2]
        check(next.opcode == Opcode.NEW_INSTANCE)
        val spare = (next as OneRegisterInstruction).registerA
        check(items == header && spare != items && items < 16 && spare < 16)
        row.addInstructions(
            read + 1,
            """
                invoke-static {v$items, v$spare}, $SWITCHES->hubItems(Ljava/util/List;I)Ljava/util/List;
                move-result-object v$items
            """.trimIndent(),
        )
        // The selected tab is never removed: the row cannot be drawn without it.
        row.addInstructions(
            read,
            """
                invoke-virtual {v$header}, Lbb0/j0;->a()Lbb0/i0;
                move-result-object v$spare
                invoke-virtual {v$spare}, Lbb0/i0;->W()I
                move-result v$spare
            """.trimIndent(),
        )

        val toolbar = ToolbarItems.method
        val toolbarCode = toolbar.implementation!!.instructions
        val stock = toolbarCode.withIndex().single { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference.toString() == "Lzd0/e;->b:Ljava/util/List;"
        }.index
        // new ArrayList(stock ids), add one more, then keep a button only when the list holds it.
        // The copy is cast and built first, so the add is the third instruction after the read.
        val extra = stock + 3
        check((toolbarCode[extra] as ReferenceInstruction).reference.toString() ==
            "Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z")
        val allowed = (toolbarCode[extra] as Instruction35c).registerC
        toolbar.addInstructions(extra + 1, "invoke-static {v$allowed}, $SWITCHES->toolbarItems(Ljava/util/List;)V")

        AskedTab.method.addInstructions(
            0,
            """
                invoke-static/range {p1 .. p1}, $SWITCHES->visibleFeature(I)I
                move-result p1
            """.trimIndent(),
        )

        val pages = EmojiPages.method
        val end = pages.implementation!!.instructions.withIndex()
            .single { (_, instruction) -> instruction.opcode == Opcode.RETURN_OBJECT }
        val pageList = (end.value as OneRegisterInstruction).registerA
        pages.addInstructions(end.index, "invoke-static/range {v$pageList .. v$pageList}, $EMOJI_LOCK->pages(Ljava/util/List;)V")
        pages.addInstructions(0, "invoke-static/range {p1 .. p1}, $EMOJI_LOCK->tones(Ljava/lang/Object;)V")

        val setup = EmojiButtonSetup.method
        val setupCode = setup.implementation!!.instructions
        val predicate = setupCode.withIndex().single { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference.toString() ==
                "Li2/m;-><init>(ILjava/lang/Object;Ljava/lang/Object;)V"
        }
        val wrapped = predicate.value as Instruction35c
        setup.addInstructions(
            predicate.index + 1,
            """
                invoke-static {v${wrapped.registerC}, v${wrapped.registerF}}, $EMOJI_LOCK->hold(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v${wrapped.registerC}
                check-cast v${wrapped.registerC}, Lnm0/d;
            """.trimIndent(),
        )
        // The first instructions of a method this large still have every local register free.
        setup.addInstructions(
            0,
            """
                move-object/from16 v0, p2
                move-object/from16 v1, p0
                move-object/from16 v2, p10
                invoke-static {v0, v1, v2}, $EMOJI_LOCK->bind(Landroid/view/View;Ljava/lang/Object;Ljava/lang/Object;)V
            """.trimIndent(),
        )

        val hold = EmojiHeld.method
        val holdCode = hold.implementation!!.instructions
        val variants = holdCode.withIndex().single { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference.toString() ==
                "Li2/o;->r(ILjava/lang/String;)Ljava/util/List;"
        }.index + 1
        val found = (holdCode[variants] as OneRegisterInstruction).registerA
        hold.addInstructions(
            variants + 1,
            """
                invoke-static/range {v$found .. v$found}, $EMOJI_LOCK->variants(Ljava/util/List;)Ljava/util/List;
                move-result-object v$found
            """.trimIndent(),
        )
        val button = holdCode.withIndex().first { (_, instruction) ->
            (instruction as? ReferenceInstruction)?.reference.toString() == "Lze0/j;->a:Lwe0/d0;"
        }
        val held = (button.value as TwoRegisterInstruction).registerA
        hold.addInstructions(button.index + 1, "invoke-static/range {v$held .. v$held}, $EMOJI_LOCK->held(Ljava/lang/Object;)V")

        val popup = VariantPopup.method
        popup.implementation!!.instructions.withIndex()
            .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_VOID }
            .map { it.index }.asReversed().forEach { index ->
                popup.replaceInstruction(index, "invoke-static {p0}, $EMOJI_LOCK->popup(Landroid/view/View;)V")
                popup.addInstructions(index + 1, "return-void")
            }

        popup.addInstructions(0, "invoke-static {p2}, $EMOJI_LOCK->popupState(Ljava/lang/Object;)V")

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
