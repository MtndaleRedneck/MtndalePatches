package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val ADAPTER = "Lkf0/h0;"
private const val TAB = "Lkf0/a;"
private const val COUNT = "mtndaleBuiltInCount"
private const val KIND = "mtndaleGalleryKind"

private object RichOverlayEntry : Fingerprint(
    definingClass = "Landroidx/lifecycle/g2;",
    name = "d",
    parameters = listOf("Lmo0/d;", "Lqz/l6;"),
    returnType = "Z",
)
private object RichOverlayActions : Fingerprint(
    definingClass = "Lvd0/g;",
    name = "d",
    parameters = listOf("Landroidx/lifecycle/r0;"),
    returnType = "V",
)
private object GalleryList : Fingerprint(definingClass = "Lkf0/e0;", name = "b", parameters = emptyList(), returnType = "V")
private object GalleryType : Fingerprint(definingClass = ADAPTER, name = "m", parameters = listOf("I"), returnType = "I")
private object GallerySelection : Fingerprint(definingClass = "Lkf0/m0;", name = "run", parameters = emptyList(), returnType = "V")
private object GalleryPackInsert : Fingerprint(definingClass = "Lkf0/n;", name = "b", parameters = listOf(TAB), returnType = "V")
private object GallerySelectedListener : Fingerprint(definingClass = "Lkf0/o0;", name = "c", parameters = listOf("Llq/j;"), returnType = "V")

internal val swiftKeyGalleryVisibility = patch {
    execute {
        // The hub already excludes 41 from the ordinary tab rail. Leave its model intact and
        // prevent a Generation-only dispatch before it writes selected state or opens that panel.
        val overlay = RichOverlayEntry.method
        val overlayCode = overlay.implementation!!.instructions
        val initialize = ((overlayCode[7] as ReferenceInstruction).reference as FieldReference).toString()
        check(initialize == "Landroidx/lifecycle/g2;->b:Ljava/lang/Object;" && overlay.implementation!!.registerCount == 44)
        overlay.addInstructionsWithLabels(7, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v1
            if-eqz v1, :stock_open
            instance-of v1, v2, Lbb0/p0;
            if-eqz v1, :hub_feature
            move-object v3, v2
            check-cast v3, Lbb0/p0;
            iget v1, v3, Lbb0/p0;->e:I
            goto :is_generation
            :hub_feature
            instance-of v1, v2, Lbb0/b1;
            if-eqz v1, :stock_open
            move-object v3, v2
            check-cast v3, Lbb0/b1;
            invoke-virtual {v3}, Lbb0/b1;->W()I
            move-result v1
            :is_generation
            const/16 v3, 0x29
            if-ne v1, v3, :stock_open
            const/4 v1, 0x0
            return v1
        """.trimIndent(), ExternalLabel("stock_open", overlayCode[7]))

        // The action button alternates between Copilot and AI Creations only. Use its native GONE
        // branch and leave the back button, selectors, search box and other hub behavior unchanged.
        val actions = RichOverlayActions.method
        val actionCode = actions.implementation!!.instructions
        check(actions.implementation!!.registerCount == 21)
        check(((actionCode[35] as ReferenceInstruction).reference as FieldReference).toString() == "Lvd0/g;->a:Lbb0/j0;")
        check(actionCode[79].opcode == Opcode.CONST_16 && actionCode[81].opcode == Opcode.IGET_BOOLEAN)
        actions.addInstructionsWithLabels(35, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v5
            if-nez v5, :no_action_button
        """.trimIndent(), ExternalLabel("no_action_button", actionCode[79]))

        val adapter = mutableClassDefBy(ADAPTER)
        fun addAdapterMethod(name: String, args: List<String>, registers: Int, body: String) {
            adapter.methods.add(ImmutableMethod(
                ADAPTER, name, args.map { ImmutableMethodParameter(it, null, null) }, "I",
                AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
                MutableMethodImplementation(registers),
            ).toMutable().apply { addInstructions(0, body.trimIndent()) })
        }

        // A removed optional page changes positions, not types. Read the adapter's current list, not
        // the settings switch, so an existing pager remains internally consistent across a toggle.
        addAdapterMethod(KIND, listOf("I"), 5, """
            iget-object v0, p0, Lra/e1;->d:Lra/i;
            iget-object v0, v0, Lra/i;->f:Ljava/util/List;
            if-ltz p1, :no_item
            invoke-interface {v0}, Ljava/util/List;->size()I
            move-result v1
            if-ge p1, v1, :no_item
            invoke-interface {v0, p1}, Ljava/util/List;->get(I)Ljava/lang/Object;
            move-result-object v0
            sget-object v1, $TAB->o:$TAB
            if-ne v0, v1, :dynamic
            const/4 v2, 0x0
            return v2
            :dynamic
            sget-object v1, $TAB->p:$TAB
            if-ne v0, v1, :packs
            const/4 v2, 0x1
            return v2
            :packs
            sget-object v1, $TAB->m:$TAB
            if-ne v0, v1, :generation
            const/4 v2, 0x2
            return v2
            :generation
            sget-object v1, $TAB->n:$TAB
            if-ne v0, v1, :downloaded
            const/4 v2, 0x3
            return v2
            :downloaded
            const/4 v2, 0x4
            return v2
            :no_item
            const/4 v2, -0x1
            return v2
        """)
        addAdapterMethod(COUNT, emptyList(), 4, """
            iget-object v0, p0, Lra/e1;->d:Lra/i;
            iget-object v0, v0, Lra/i;->f:Ljava/util/List;
            sget-object v2, $TAB->o:$TAB
            invoke-interface {v0, v2}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
            move-result v2
            if-eqz v2, :initial_count
            const/4 v1, 0x2
            sget-object v2, $TAB->p:$TAB
            invoke-interface {v0, v2}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
            move-result v2
            add-int/2addr v1, v2
            sget-object v2, $TAB->n:$TAB
            invoke-interface {v0, v2}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
            move-result v2
            add-int/2addr v1, v2
            return v1
            :initial_count
            iget v1, p0, $ADAPTER->z:I
            return v1
        """)
        val viewType = GalleryType.method
        val originalType = viewType.implementation!!.instructions.first()
        check(originalType.opcode == Opcode.IGET_OBJECT && viewType.implementation!!.registerCount == 6)
        viewType.addInstructionsWithLabels(0, """
            invoke-virtual {p0, p1}, $ADAPTER->$KIND(I)I
            move-result v0
            if-ltz v0, :stock_type
            return v0
        """.trimIndent(), ExternalLabel("stock_type", originalType))

        val list = GalleryList.method
        val stockList = list.implementation!!.instructions
        fun fieldAt(index: Int, code: List<*>) = ((code[index] as? ReferenceInstruction)?.reference as? FieldReference)?.toString()
        check(fieldAt(18, stockList) == "$TAB->n:$TAB" && fieldAt(20, stockList) == "$TAB->m:$TAB")
        // The stock "no Dynamic Stickers" branch already targets instruction 18. Replace that
        // instruction in place so both stock branch paths pass through the new visibility check.
        list.replaceInstruction(18, "invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z")
        list.addInstructionsWithLabels(19, """
            move-result v2
            if-nez v2, :more_packs
            sget-object v2, $TAB->n:$TAB
        """.trimIndent(), ExternalLabel("more_packs", stockList[20]))

        val selection = GallerySelection.method
        val pick = selection.implementation!!.instructions
        check(pick[17].opcode == Opcode.INVOKE_VIRTUAL && pick[18].opcode == Opcode.NEW_INSTANCE)
        check(pick[34].opcode == Opcode.IGET_OBJECT && pick[46].opcode == Opcode.INVOKE_VIRTUAL && pick[48].opcode == Opcode.IGET_OBJECT)
        // An empty saved selection defaults to the native Generation page when present, or Recents.
        selection.addInstructionsWithLabels(34, """
            invoke-virtual {v7, v11}, $ADAPTER->I(Ljava/lang/String;)I
            move-result v3
            goto :prepare_tabs
        """.trimIndent(), ExternalLabel("prepare_tabs", pick[48]))
        // Do not overwrite the user's last ordinary tab on an external Generation shortcut when hidden.
        selection.addInstructionsWithLabels(17, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v9
            if-nez v9, :read_preference
        """.trimIndent(), ExternalLabel("read_preference", pick[18]))

        for ((consumer, expectedCount) in listOf(selection to 2, GalleryPackInsert.method to 1, GallerySelectedListener.method to 1)) {
            val reads = consumer.implementation!!.instructions.withIndex().filter { (_, instruction) ->
                instruction.opcode == Opcode.IGET && ((instruction as? ReferenceInstruction)?.reference as? FieldReference)?.toString() == "$ADAPTER->z:I"
            }
            check(reads.size == expectedCount)
            for ((index, instruction) in reads.asReversed()) {
                val r = instruction as TwoRegisterInstruction
                consumer.replaceInstruction(index, "invoke-virtual/range {v${r.registerB} .. v${r.registerB}}, $ADAPTER->$COUNT()I")
                consumer.addInstructions(index + 1, "move-result v${r.registerA}")
            }
        }
    }
}
