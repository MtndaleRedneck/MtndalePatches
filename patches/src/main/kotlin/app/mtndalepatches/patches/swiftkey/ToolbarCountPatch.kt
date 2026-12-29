package app.mtndalepatches.patches.swiftkey

import com.android.tools.smali.dexlib2.AccessFlags
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.Fingerprint
import app.mtndalepatches.patches.common.indexOfFirstOf
import app.morphe.patcher.methodCall
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val TOOLBAR_COUNT = "$SWIFTKEY_RUNTIME/ToolbarCount;"

/** Handles one step of dragging a button on the reorder screen. */
private object ToolbarDrag : Fingerprint(
    parameters = listOf("I", "I", "I"),
    returnType = "V",
    strings = listOf("changed_ordering"),
)

/** Lays out the reorder screen. */
private object ToolbarReorderScreen : Fingerprint(
    name = "<init>",
    custom = { method, _ ->
        method.implementation?.instructions?.any {
            it.opcode == Opcode.NEW_INSTANCE &&
                ((it as ReferenceInstruction).reference as TypeReference).type.endsWith("/OverrideExploreByTouchGridLayoutManager;")
        } == true
    },
)

/** Lays the buttons out on the bar. */
private object ToolbarLayout : Fingerprint(
    definingClass = "Lcom/touchtype/keyboard/toolbar/Toolbar;",
    parameters = listOf("I", "Ljava/lang/Object;"),
    returnType = "V",
)

/** Says whether a dragged button may trade places, and does it. */
private object ToolbarDrop : Fingerprint(
    parameters = listOf("L", "L", "L"),
    returnType = "Z",
    strings = listOf("Cannot move header item"),
)

private fun Any.method() = (this as? ReferenceInstruction)?.reference as? MethodReference

val swiftKeyToolbarCount = patch(
    description = "The toolbar holds only the buttons left on it.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyKeyFeedback)
    extendWith("extensions/swiftkey.mpe")

    execute {
        // The bar's size is the one number here clamped between two others.
        val build = ToolbarBuild.method
        val clamp = build.implementation!!.instructions.withIndex().single { (_, instruction) ->
            instruction.method()?.let {
                it.returnType == "I" && it.parameterTypes.map(CharSequence::toString) == listOf("I", "I", "I")
            } == true
        }.index
        val count = (build.implementation!!.instructions[clamp + 1] as OneRegisterInstruction).registerA
        // The list of buttons is the one measured last before that, to cap the bar's size.
        val measure = build.implementation!!.instructions.take(clamp).last { it.method()?.let { m ->
            m.definingClass == "Ljava/util/ArrayList;" && m.name == "size"
        } == true }
        val items = (measure as Instruction35c).registerC
        check(items < 16 && count < 16 && items != count) {
            "Toolbar count: the app's code is not as expected (items < 16 && count < 16 && items != count)"
        }
        build.addInstructions(
            clamp + 2,
            """
                invoke-static {v$items, v$count}, $TOOLBAR_COUNT->shown(Ljava/util/List;I)I
                move-result v$count
            """.trimIndent(),
        )

        // SwiftKey lifts the divider out, moves the button and puts the divider back where it was.
        val drag = ToolbarDrag.method
        val code = drag.implementation!!.instructions.toList()
        val removals = code.withIndex().filter { it.value.method()?.let { m -> m.definingClass == "Ljava/util/List;" && m.name == "remove" } == true }
        val inserts = code.withIndex().filter { it.value.method()?.let { m -> m.definingClass == "Ljava/util/List;" && m.name == "add" } == true }
        check(removals.size == 2 && inserts.size == 2) {
            "Toolbar count: the app's code is not as expected (removals.size == 2 && inserts.size == 2)"
        }
        val lift = removals.first().value as Instruction35c
        val list = lift.registerC
        val divider = lift.registerD
        // The first parameters are the button's old and new places.
        val from = drag.implementation!!.registerCount - 3
        check(divider == from + 2 && list < 16 && divider < 16) {
            "Toolbar count: the app's code is not as expected (divider == from + 2 && list < 16 && divider < 16)"
        }
        val start = removals.first().index
        val end = inserts.last().index
        drag.removeInstructions(start, end - start + 1)
        drag.addInstructions(
            start,
            """
                invoke-static {v$list, v$from, v${from + 1}, v$divider}, $TOOLBAR_COUNT->move(Ljava/util/List;III)I
                move-result v$divider
            """.trimIndent(),
        )

        val screen = ToolbarReorderScreen.method
        val screenCode = screen.implementation!!.instructions.toList()
        val manager = screenCode.indexOfFirstOf {
            it.opcode == Opcode.NEW_INSTANCE &&
                ((it as ReferenceInstruction).reference as TypeReference).type.endsWith("/OverrideExploreByTouchGridLayoutManager;")
        }
        // The grid is cut into (columns x buttons on the bar) slices just before the layout manager is made.
        val multiply = manager - 1
        check(screenCode[multiply].opcode == Opcode.MUL_INT_2ADDR) {
            "Toolbar count: the app's code is not as expected (screenCode[multiply].opcode == Opcode.MUL_INT_2ADDR)"
        }
        val product = screenCode[multiply] as TwoRegisterInstruction
        val width = screenCode[multiply - 1] as TwoRegisterInstruction
        check(screenCode[multiply - 1].opcode == Opcode.IGET && width.registerA == product.registerA) {
            "Toolbar count: the app's code is not as expected (screenCode[multiply - 1].opcode == Opcode.IGET && width.registerA == product.registerA)"
        }
        val slices = product.registerA
        check(slices < 16) {
            "Toolbar count: the app's code is not as expected (slices < 16)"
        }
        screen.addInstructions(
            multiply + 1,
            """
                invoke-static {v$slices}, $TOOLBAR_COUNT->spans(I)I
                move-result v$slices
            """.trimIndent(),
        )
        // The columns are still alone in the register here.
        screen.addInstructions(
            multiply,
            "invoke-static {v$slices}, $TOOLBAR_COUNT->columns(I)V",
        )

        // The class that says how wide each cell is: made from the screen and the slice count.
        val widths = screen.implementation!!.instructions
            .filter { it.opcode == Opcode.NEW_INSTANCE }
            .map { ((it as ReferenceInstruction).reference as TypeReference).type }
            .mapNotNull { classDefByOrNull(it) }
            .single { type ->
                type.methods.any {
                    it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf(screen.definingClass, "I")
                }
            }
        val span = mutableClassDefBy(widths.type).methods
            .single { it.returnType == "I" && it.parameterTypes.map(CharSequence::toString) == listOf("I") }
        val spanCode = span.implementation!!.instructions.toList()
        val counted = spanCode.indexOfFirst { it.opcode == Opcode.MOVE_RESULT }
        val onBar = (spanCode[counted] as OneRegisterInstruction).registerA
        val position = span.implementation!!.registerCount - 1
        check(onBar < 16 && position < 16) {
            "Toolbar count: the app's code is not as expected (onBar < 16 && position < 16)"
        }
        span.addInstructions(
            counted + 1,
            """
                invoke-static {v$position, v$onBar}, $TOOLBAR_COUNT->span(II)I
                move-result v$onBar
                return v$onBar
            """.trimIndent(),
        )

        // With every button of the user's switched off, "..." is alone. SwiftKey does not draw a bar of one, and a
        // row of one cannot be spread, so it is drawn and put at the end of the bar.
        val layout = ToolbarLayout.method
        val before = layout.implementation!!.instructions.toList()
        val clear = before.indexOfFirstOf { it.method()?.name == "removeAllViews" }
        check(clear > 2 && before[clear - 3].opcode == Opcode.CONST_4 && before[clear - 2].opcode == Opcode.IF_GE) {
            "Toolbar count: the app's code is not as expected (clear > 2 && before[clear - 3].opcode == Opcode.CONST_4 && before[clear - 2].opcode == Opcode.IF_GE)"
        }
        val least = before[clear - 3] as OneRegisterInstruction
        check((least as NarrowLiteralInstruction).narrowLiteral == 2) {
            "Toolbar count: the app's code is not as expected ((least as NarrowLiteralInstruction).narrowLiteral == 2)"
        }
        layout.replaceInstruction(clear - 3, "const/4 v${least.registerA}, 0x1")
        // The number is used again further down.
        layout.addInstructions(clear + 1, "const/4 v${least.registerA}, 0x2")

        val code3 = layout.implementation!!.instructions.toList()
        val spread = code3.indexOfFirstOf {
            it.method()?.parameterTypes?.map(CharSequence::toString) == listOf("I", "I", "[I", "[F", "I")
        }
        val chain = code3[spread] as Instruction3rc
        val set = chain.startRegister
        check(chain.registerCount == 6 && chain.opcode == Opcode.INVOKE_VIRTUAL_RANGE) {
            "Toolbar count: the call that spreads the row changed"
        }
        val spreadRow = chain.method()!!
        val connect = code3.mapNotNull { it.method() }.filter {
            it.definingClass == spreadRow.definingClass &&
                it.parameterTypes.map(CharSequence::toString) == listOf("I", "I", "I", "I")
        }.distinctBy { it.toString() }.single()
        // The one-button case needs two registers of its own, so it lives in an added method that takes the same
        // arguments as the stock call, which it replaces.
        val takes = listOf(spreadRow.definingClass) + spreadRow.parameterTypes.map(CharSequence::toString)
        val owner = mutableClassDefBy(layout.definingClass)
        owner.addMethod(
            name = "patch_chain",
            returnType = "V",
            parameters = takes,
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            smali = """
                array-length v0, p3
                const/4 v1, 0x1
                if-ne v0, v1, :spread
                const/4 v1, 0x0
                aget v0, p3, v1
                const/4 v1, 0x7
                invoke-virtual {p0, v0, v1, p2, v1}, $connect
                return-void
                :spread
                invoke-virtual/range {p0 .. p5}, $spreadRow
                return-void
            """,
        )
        layout.replaceInstruction(
            spread,
            "invoke-static/range {v$set .. v${set + 5}}, ${layout.definingClass}->patch_chain(${takes.joinToString("")})V",
        )

        // SwiftKey never lets a button be dropped on the dividing line, so a bar with no button on it could not
        // be given one. When the line is first, a button may be dropped on it.
        val drop = ToolbarDrop.method
        val dropCode = drop.implementation!!.instructions.toList()
        val refusals = dropCode.withIndex().filter { it.value.opcode == Opcode.IF_EQ }
        check(refusals.size == 2) {
            "Toolbar count: the app's code is not as expected (refusals.size == 2)"
        }
        val line = (refusals.first().value as TwoRegisterInstruction).registerA
        val adapterPosition = dropCode.mapNotNull { it.method() }.filter {
            it.returnType == "I" && it.parameterTypes.isEmpty()
        }.distinctBy { it.toString() }.single()
        val second = refusals.last().index
        drop.addInstructionsWithLabels(
            second,
            "if-eqz v$line, :move",
            ExternalLabel("move", drop.getInstruction(second + 1)),
        )

        // Asked which way a button may go just before it is picked up.
        mutableClassDefBy(drop.definingClass).methods.single {
            it.returnType == "I" && it.parameterTypes.size == 2 &&
                it.parameterTypes.first().toString() == "Landroidx/recyclerview/widget/RecyclerView;"
        }.addInstructions(0, "invoke-static/range {p1 .. p1}, $TOOLBAR_COUNT->picking(Landroid/view/View;)V")

        // Android's list dragging then buzzes the picked button itself, in the method that asked.
        val callback = classDefBy(drop.definingClass).superclass!!
        val pickUp = Fingerprint(
            returnType = "V",
            filters = listOf(methodCall(name = "performHapticFeedback")),
            custom = { method, _ ->
                method.parameterTypes.size == 2 && method.parameterTypes[1].toString() == "I" &&
                    method.implementation?.instructions?.mapNotNull { it.method() }?.let { calls ->
                        calls.any { it.name == "performHapticFeedback" } && calls.any {
                            it.definingClass == callback && it.returnType == "I" && it.parameterTypes.size == 2
                        }
                    } == true
            },
        ).method
        val (at, buzz) = pickUp.implementation!!.instructions.withIndex()
            .single { it.value.method()?.name == "performHapticFeedback" }
        buzz as Instruction35c
        check(pickUp.implementation!!.instructions.toList()[at + 1].opcode != Opcode.MOVE_RESULT) {
            "Toolbar count: the app's code is not as expected (pickUp.implementation!!.instructions.toList()[at + 1].opcode != Opcode.MOVE_RESULT)"
        }
        pickUp.replaceInstruction(
            at,
            "invoke-static {v${buzz.registerC}, v${buzz.registerD}}, $TOOLBAR_COUNT->pickedUp(Landroid/view/View;I)V",
        )

        val allow = mutableClassDefBy(drop.definingClass).methods.single {
            it.name != drop.name && it.returnType == "Z" &&
                it.parameterTypes.map(CharSequence::toString) == drop.parameterTypes.map(CharSequence::toString)
        }
        // Only a button's holder is dragged; the line's holder is not of this class.
        val button = allow.implementation!!.instructions
            .filter { it.opcode == Opcode.INSTANCE_OF }
            .map { ((it as ReferenceInstruction).reference as TypeReference).type }
            .distinct().single()
        check(allow.implementation!!.registerCount - 4 >= 1) {
            "Toolbar count: the app's code is not as expected (allow.implementation!!.registerCount - 4 >= 1)"
        }
        allow.addInstructionsWithLabels(
            0,
            """
                invoke-virtual/range {p3 .. p3}, $adapterPosition
                move-result v0
                if-nez v0, :stock
                instance-of v0, p3, $button
                if-nez v0, :stock
                const/4 v0, 0x1
                return v0
            """.trimIndent(),
            ExternalLabel("stock", allow.getInstruction(0)),
        )
    }
}
