package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val SWITCHES = "$SWIFTKEY_RUNTIME/Switches;"

/** Picks the buttons the toolbar and its menu show. */
private object ToolbarItems : Fingerprint(
    parameters = listOf("Z"),
    strings = listOf("toolbar_default_order_override", "seen_ordering"),
)

/**
 * Lets the extension take buttons out of the toolbar. The emoji panel and the toolbar patches both need it, and
 * neither needs the other.
 */
internal val swiftKeyToolbarItems = patch {
    compatibleWith(SWIFTKEY)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val toolbar = ToolbarItems.method
        val toolbarCode = toolbar.implementation!!.instructions
        val stock = toolbarCode.withIndex().single { (_, instruction) ->
            instruction.opcode == Opcode.SGET_OBJECT &&
                ((instruction as ReferenceInstruction).reference as? FieldReference)?.type == "Ljava/util/List;"
        }.index
        // new ArrayList(stock ids), add one more, then keep a button only when the list holds it.
        // The copy is cast and built first, so the add is the third instruction after the read.
        val extra = stock + 3
        check((toolbarCode[extra] as ReferenceInstruction).reference.toString() ==
            "Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z")
        val allowed = (toolbarCode[extra] as Instruction35c).registerC
        toolbar.addInstructions(extra + 1, "invoke-static {v$allowed}, $SWITCHES->toolbarItems(Ljava/util/List;)V")
    }
}
