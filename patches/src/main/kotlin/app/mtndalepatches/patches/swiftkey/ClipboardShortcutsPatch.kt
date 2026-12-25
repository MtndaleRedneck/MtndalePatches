package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.SWIFTKEY_CLIPBOARD_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private val dedicatedCandidateClipboardSlot = resourcePatch {
    execute {
        // Keep the stock end-view holder and its action intact. Give Clipboard an
        // independent sibling at the end of the prediction row; it collapses when hidden.
        document("res/layout/candidate_container_layout.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val root = doc.documentElement
            check(root.tagName == "merge")
            val frames = root.getElementsByTagName("FrameLayout").let { nodes ->
                (0 until nodes.length).map { nodes.item(it) as Element }
            }
            fun Element.readId() = getAttributeNS(android, "id").substringAfter('/')
            val stockEnd = frames.single { it.readId() == "end_view_container" }
            val predictions = frames.single { it.readId() == "tap_view_container" }
            val endConstraint = "layout_constraintEnd_toStartOf"
            // Preserve the decoder's actual package namespace and prefix for stock attributes.
            val endAttribute = predictions.attributes.let { attributes ->
                (0 until attributes.length).map { attributes.item(it) }.single { it.localName == endConstraint }
            }
            val app = requireNotNull(endAttribute.namespaceURI)
            val prefix = requireNotNull(endAttribute.prefix)
            val predictionsEnd = endAttribute.nodeValue
            check(predictionsEnd.substringAfter('/') == "end_view_container")
            val slot = doc.createElement("FrameLayout")
            val id = "mtndale_clipboard_slot"
            check(frames.none { it.readId() == id })
            slot.setAttributeNS(android, "android:id", "@+id/$id")
            slot.setAttributeNS(android, "android:tag", id)
            slot.setAttributeNS(android, "android:visibility", "gone")
            for (name in listOf("layout_width", "layout_height")) {
                slot.setAttributeNS(android, "android:$name", stockEnd.getAttributeNS(android, name).also { check(it.isNotEmpty()) })
            }
            for (name in listOf("layout_constraintBottom_toBottomOf", "layout_constraintTop_toTopOf")) {
                slot.setAttributeNS(app, "$prefix:$name", stockEnd.getAttributeNS(app, name).also { check(it.isNotEmpty()) })
            }
            slot.setAttributeNS(app, "$prefix:$endConstraint", predictionsEnd)
            predictions.setAttributeNS(app, "$prefix:$endConstraint", "@id/$id")
            root.insertBefore(slot, stockEnd)
        }
    }
}

private object StockToolbar : Fingerprint(
    definingClass = "Lzd0/b1;",
    name = "<init>",
    returnType = "V",
)

private object StockKeyActionFactory : Fingerprint(
    definingClass = "Loc0/u0;",
    name = "p",
    parameters = listOf("Loc0/m1;", "Lnm0/d;"),
    returnType = "Lqc0/a;",
)

private object StockCandidateContainer : Fingerprint(
    definingClass = "Lxb0/e;",
    name = "n",
    parameters = emptyList(),
    returnType = "V",
)

private object StockInputStart : Fingerprint(
    definingClass = "Lcom/touchtype/KeyboardService;",
    name = "onStartInputView",
    parameters = listOf("Landroid/view/inputmethod/EditorInfo;", "Z"),
    returnType = "V",
)

private object StockInputEnd : Fingerprint(
    definingClass = "Lcom/touchtype/KeyboardService;",
    name = "onFinishInputView",
    parameters = listOf("Z"),
    returnType = "V",
)

private val installedConfig = featureMarker(SWIFTKEY_CLIPBOARD_CONFIG)

@Suppress("unused")
val swiftKeyClipboardShortcuts = patch(
    name = "Clipboard shortcuts",
    description = "Adds shortcuts to SwiftKey's stock clipboard without changing tap or private-field behavior.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    category("Clipboard shortcuts")
    dependsOn(dedicatedCandidateClipboardSlot, installedConfig)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val toolbar = StockToolbar.method
        check(toolbar.parameters.take(2).map { it.type } == listOf("Lcom/touchtype/KeyboardService;", "Lob0/u3;"))
        val ctor = toolbar.implementation!!
        val instructions = ctor.instructions
        val toolbarEnd = instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.single().index
        check(ctor.registerCount == 31 && toolbar.parameters.size == 29)
        val lastStore = instructions[toolbarEnd - 1] as TwoRegisterInstruction
        check(lastStore.opcode == Opcode.IPUT_OBJECT && lastStore.registerA == 2 && lastStore.registerB == 1)
        // Stock reuses both original argument registers before returning. Reload the initialized
        // fields from p0 into dead registers instead of passing p1/p2 with invalid verifier types.
        toolbar.addInstructions(toolbarEnd, """
            iget-object v0, p0, Lzd0/b1;->a:Lcom/touchtype/KeyboardService;
            iget-object v2, p0, Lzd0/b1;->b:Lob0/u3;
            invoke-static {v0, v2}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->attach(Landroid/inputmethodservice/InputMethodService;Ljava/lang/Object;)V
        """.trimIndent())

        val factory = StockKeyActionFactory.method
        val stockInvoke = factory.implementation!!.instructions.withIndex().single { (_, insn) ->
            insn.opcode == Opcode.INVOKE_INTERFACE && (insn as? ReferenceInstruction)?.reference.let {
                it is MethodReference && it.definingClass == "Lnm0/d;" && it.name == "invoke"
            }
        }
        val builder = (stockInvoke.value as Instruction35c).registerD
        // Insert before the callback. The stock callback then registers tap and rendering unchanged.
        factory.addInstructions(stockInvoke.index, """
            invoke-static {p1, v$builder}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->registerFromDelegate(Ljava/lang/Object;Ljava/lang/Object;)V
        """.trimIndent())

        val container = StockCandidateContainer.method
        val returns = container.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
        check(returns.isNotEmpty())
        for ((index, _) in returns.asReversed()) {
            container.addInstructions(index, """
                invoke-static/range {p0 .. p0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->mountCandidateShortcut(Landroid/view/View;)V
            """.trimIndent())
        }
        val onStart = StockInputStart.method
        val end = onStart.implementation!!.instructions.withIndex().single { it.value.opcode == Opcode.RETURN_VOID }
        onStart.addInstructions(end.index, """
            invoke-static/range {p0 .. p0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->inputViewStarted(Landroid/inputmethodservice/InputMethodService;)V
        """.trimIndent())
        StockInputEnd.method.addInstructions(0, """
            invoke-static/range {p0 .. p0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->inputViewFinished(Landroid/inputmethodservice/InputMethodService;)V
        """.trimIndent())
    }
}
