package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.notNullOf
import app.mtndalepatches.patches.common.indexOfFirstOf
import app.mtndalepatches.patches.common.lastOf
import app.mtndalepatches.patches.common.firstOf
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val COUNT = "mtndaleBuiltInCount"
private const val KIND = "mtndaleGalleryKind"
private const val LAST_TAB = "last_stickers_gallery_tab"
private const val GENERATION = "Sticker Generation"

// Nothing here names a scrambled class or member: targets are found by their text and by what they read, and the
// names the patched code needs are read from the matches.

/** Opens a rich content panel. */
internal object RichOverlayEntry : Fingerprint(
    returnType = "Z",
    filters = listOf(string("Rich content features can only be opened as RichContentFeature")),
)

/** Fills the row above the panel, including its one action button. */
private object RichOverlayActions : Fingerprint(
    classFingerprint = HubRow,
    returnType = "V",
    parameters = listOf("L"),
    strings = listOf("null cannot be cast to non-null type com.touchtype.keyboard.toolbar.hub.HubItemSearchData"),
)

/** The sticker gallery's tabs. */
private object GalleryTab : Fingerprint(
    name = "<clinit>",
    strings = listOf("More Packs", GENERATION, "Recents", "Dynamic Stickers"),
)

/** The request behind the writing assistant's button: the other kind of request that carries a toolbar item id. */
private object WritingRequest : Fingerprint(
    name = "toString",
    strings = listOf("WritingAssistanceHubFeature(selectedItemId="),
)

/** Selects the gallery's first tab. */
private object GallerySelection : Fingerprint(
    name = "run",
    returnType = "V",
    parameters = emptyList(),
    strings = listOf(LAST_TAB, GENERATION),
)

private val Instruction.field get() = (this as? ReferenceInstruction)?.reference as? FieldReference
private val Instruction.method get() = (this as? ReferenceInstruction)?.reference as? MethodReference

internal val swiftKeyGalleryVisibility = patch {
    execute {
        // The hub already excludes 41 from the ordinary tab rail. Leave its model intact and
        // prevent a Generation-only dispatch before it writes selected state or opens that panel.
        val asked = AskedTab.method.definingClass
        // The id is the first thing its constructor stores.
        val askedId = AskedTab.method.implementation!!.instructions.mapNotNull { it.field }
            .firstOf { it.definingClass == asked && it.type == "I" }
        val writing = WritingRequest.method.definingClass
        val writingId = WritingRequest.classDef.methods.single {
            it.returnType == "I" && it.parameterTypes.isEmpty() && it.name != "hashCode"
        }
        val overlay = RichOverlayEntry.method
        val overlayCode = overlay.implementation!!.instructions.toList()
        val initialize = overlayCode.indexOfFirstOf(36) { it.opcode == Opcode.IGET_OBJECT }
        // The request is kept in v2 from the start, and the registers used here are free.
        val kept = overlayCode[1] as TwoRegisterInstruction
        check(kept.registerA == 2 && kept.registerB == overlay.implementation!!.registerCount - 2) {
            "Sticker gallery visibility: the app's code is not as expected (kept.registerA == 2 && kept.registerB == overlay.implementation!!.registerCount - 2)"
        }
        overlay.addInstructionsWithLabels(initialize, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v1
            if-eqz v1, :stock_open
            instance-of v1, v2, $asked
            if-eqz v1, :hub_feature
            move-object v3, v2
            check-cast v3, $asked
            iget v1, v3, $askedId
            goto :is_generation
            :hub_feature
            instance-of v1, v2, $writing
            if-eqz v1, :stock_open
            move-object v3, v2
            check-cast v3, $writing
            invoke-virtual {v3}, $writing->${writingId.name}()I
            move-result v1
            :is_generation
            const/16 v3, 0x29
            if-ne v1, v3, :stock_open
            const/4 v1, 0x0
            return v1
        """.trimIndent(), ExternalLabel("stock_open", overlayCode[initialize]))

        // The action button alternates between Copilot and AI Creations only. Use its native GONE
        // branch and leave the back button, selectors, search box and other hub behavior unchanged.
        val actions = RichOverlayActions.method
        val actionCode = actions.implementation!!.instructions.toList()
        val state = HubRow.method.parameterTypes[1].toString()
        // "Does this tab have an action button?": the panel's state is read, then one of its flags.
        val asks = actionCode.indices.single { index ->
            actionCode[index].opcode == Opcode.IGET_BOOLEAN && actionCode[index].field?.definingClass == state &&
                actionCode[index - 1].field?.type == state &&
                actionCode.subList(index + 1, index + 3).any { it.opcode == Opcode.IF_EQZ }
        }
        val free = (actionCode[asks] as TwoRegisterInstruction).registerA
        // Where the button is hidden: GONE is set and the row carries on.
        val gone = actionCode.indices.single { index ->
            (actionCode[index] as? NarrowLiteralInstruction)?.narrowLiteral == 8 &&
                actionCode[index].opcode == Opcode.CONST_16 && actionCode[index + 1].method?.name == "setVisibility" &&
                actionCode[index + 2].opcode == Opcode.IGET_BOOLEAN
        }
        actions.addInstructionsWithLabels(asks - 1, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v$free
            if-nez v$free, :no_action_button
        """.trimIndent(), ExternalLabel("no_action_button", actionCode[gone]))

        val tabType = GalleryTab.method.definingClass
        val tabCode = GalleryTab.method.implementation!!.instructions.toList()
        fun tab(label: String): String {
            val named = tabCode.indexOfFirstOf {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == label
            }
            check(named >= 0) {
                "Sticker gallery visibility: the app's code is not as expected (named >= 0)"
            }
            // Exactly one tab is stored between this label and the next one.
            return tabCode.drop(named + 1).takeWhile { it.opcode != Opcode.CONST_STRING }
                .single { it.opcode == Opcode.SPUT_OBJECT }.field!!.toString()
        }
        val morePacks = tab("More Packs")
        val generation = tab(GENERATION)
        val recents = tab("Recents")
        val dynamic = tab("Dynamic Stickers")

        val selection = GallerySelection.method
        val pick = selection.implementation!!.instructions.toList()
        // The gallery's adapter is what finds a tab by its saved name.
        fun Instruction.findsTab() = method?.let {
            it.returnType == "I" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;")
        } == true
        val adapterType = pick.firstOf { it.findsTab() }.method!!.definingClass
        val adapter = mutableClassDefBy(adapterType)
        val initialCount = adapter.fields.single { it.type == "I" }.let { "$adapterType->${it.name}:I" }
        // Its items are the list the stock list adapter counts.
        val (differ, items) = classDefBy(adapter.superclass!!).methods.notNullOf { method ->
            val code = method.implementation?.instructions?.toList() ?: return@notNullOf null
            if (code.none { it.method?.name == "size" }) return@notNullOf null
            val size = code.indexOfFirstOf { it.method?.let { call -> call.name == "size" } == true }
            if (method.returnType != "I" || method.parameterTypes.isNotEmpty() || size < 2) return@notNullOf null
            val list = code[size - 1].field?.takeIf { it.type == "Ljava/util/List;" }
                ?: return@notNullOf null
            val holder = code[size - 2].field ?: return@notNullOf null
            holder to list
        }

        fun addAdapterMethod(name: String, args: List<String>, registers: Int, body: String) {
            adapter.methods.add(ImmutableMethod(
                adapterType, name, args.map { ImmutableMethodParameter(it, null, null) }, "I",
                AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null,
                MutableMethodImplementation(registers),
            ).toMutable().apply { addInstructions(0, body.trimIndent()) })
        }

        // A removed optional page changes positions, not types. Read the adapter's current list, not
        // the settings switch, so an existing pager remains internally consistent across a toggle.
        addAdapterMethod(KIND, listOf("I"), 5, """
            iget-object v0, p0, $differ
            iget-object v0, v0, $items
            if-ltz p1, :no_item
            invoke-interface {v0}, Ljava/util/List;->size()I
            move-result v1
            if-ge p1, v1, :no_item
            invoke-interface {v0, p1}, Ljava/util/List;->get(I)Ljava/lang/Object;
            move-result-object v0
            sget-object v1, $recents
            if-ne v0, v1, :dynamic
            const/4 v2, 0x0
            return v2
            :dynamic
            sget-object v1, $dynamic
            if-ne v0, v1, :packs
            const/4 v2, 0x1
            return v2
            :packs
            sget-object v1, $morePacks
            if-ne v0, v1, :generation
            const/4 v2, 0x2
            return v2
            :generation
            sget-object v1, $generation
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
            iget-object v0, p0, $differ
            iget-object v0, v0, $items
            sget-object v2, $recents
            invoke-interface {v0, v2}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
            move-result v2
            if-eqz v2, :initial_count
            const/4 v1, 0x2
            sget-object v2, $dynamic
            invoke-interface {v0, v2}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
            move-result v2
            add-int/2addr v1, v2
            sget-object v2, $generation
            invoke-interface {v0, v2}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
            move-result v2
            add-int/2addr v1, v2
            return v1
            :initial_count
            iget v1, p0, $initialCount
            return v1
        """)
        val viewType = adapter.methods.single {
            it.returnType == "I" && it.parameterTypes.map(CharSequence::toString) == listOf("I") && it.name != KIND
        }
        val originalType = viewType.implementation!!.instructions.first()
        check(originalType.opcode == Opcode.IGET_OBJECT && viewType.implementation!!.registerCount == 6) {
            "Sticker gallery visibility: the app's code is not as expected (originalType.opcode == Opcode.IGET_OBJECT && viewType.implementation!!.registerCount == 6)"
        }
        viewType.addInstructionsWithLabels(0, """
            invoke-virtual {p0, p1}, $adapterType->$KIND(I)I
            move-result v0
            if-ltz v0, :stock_type
            return v0
        """.trimIndent(), ExternalLabel("stock_type", originalType))

        val list = Fingerprint(
            returnType = "V",
            parameters = emptyList(),
            // The recents tab is one of the fields it reads, so only the classes that use that class are searched.
            filters = listOf(fieldAccess(definingClass = recents.substringBefore("->"))),
            custom = custom@{ method, _ ->
                // The tabs' own class also touches all four, when it creates them.
                if (method.name == "<clinit>") return@custom false
                val read = method.implementation?.instructions?.mapNotNull { it.field?.toString() }.orEmpty()
                read.containsAll(listOf(recents, dynamic, generation, morePacks))
            },
        ).method
        val stockList = list.implementation!!.instructions.toList()
        val adds = stockList.indices.single { stockList[it].field?.toString() == generation }
        // Some builds put null checks between the two tabs, so the next one is found rather than counted to.
        val nextTab = (adds + 1 until minOf(adds + 9, stockList.size)).firstOrNull { stockList[it].field?.toString() == morePacks }
        check(nextTab != null) { "Sticker gallery: the More packs tab no longer follows the Generation tab" }
        val item = (stockList[adds] as OneRegisterInstruction).registerA
        // The stock "no Dynamic Stickers" branch already targets this instruction. Replace it
        // in place so both stock branch paths pass through the new visibility check.
        list.replaceInstruction(adds, "invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z")
        list.addInstructionsWithLabels(adds + 1, """
            move-result v$item
            if-nez v$item, :more_packs
            sget-object v$item, $generation
        """.trimIndent(), ExternalLabel("more_packs", stockList[nextTab]))

        // An empty saved selection defaults to the native Generation page when present, or Recents.
        val find = pick.firstOf { it.findsTab() } as Instruction35c
        val named = pick.firstOf { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == GENERATION }
        val generationName = (named as OneRegisterInstruction).registerA
        val byName = pick.indices.lastOf(2) { pick[it].findsTab() }
        val found = (pick[byName + 1] as OneRegisterInstruction).registerA
        val defaults = pick.indices.firstOf(3) { pick[it].field?.definingClass == adapterType }
        val tabs = pick.indices.firstOf {
            it > byName && pick[it].opcode == Opcode.IGET_OBJECT &&
                pick[it].field?.definingClass == "Lcom/google/android/material/tabs/TabLayout;"
        }
        check(pick[byName + 1].opcode == Opcode.MOVE_RESULT && tabs == byName + 2) {
            "Sticker gallery visibility: the app's code is not as expected (pick[byName + 1].opcode == Opcode.MOVE_RESULT && tabs == byName + 2)"
        }
        selection.addInstructionsWithLabels(defaults, """
            invoke-virtual {v${find.registerC}, v$generationName}, ${find.method}
            move-result v$found
            goto :prepare_tabs
        """.trimIndent(), ExternalLabel("prepare_tabs", pick[tabs]))
        // Do not overwrite the user's last ordinary tab on an external Generation shortcut when hidden.
        val shortcut = pick.indices.single { (pick[it] as? NarrowLiteralInstruction)?.narrowLiteral == 0x29 }
        val spare = (pick[shortcut] as OneRegisterInstruction).registerA
        val save = shortcut + 2
        // The save is a few instructions long (some builds load the tab first) and ends before the preference is read.
        val read = (save + 1 until save + 5).firstOrNull { pick[it].opcode == Opcode.NEW_INSTANCE }
        check(
            pick[shortcut + 1].opcode == Opcode.IF_NE && read != null &&
                (save until read).any { pick[it].method?.name == "putString" },
        ) { "Sticker gallery: the save of the last tab for the Generation shortcut was not found" }
        selection.addInstructionsWithLabels(save, """
            invoke-static {}, $SWIFTKEY_RUNTIME/AiVisibility;->hideExtras()Z
            move-result v$spare
            if-nez v$spare, :read_preference
        """.trimIndent(), ExternalLabel("read_preference", pick[read]))

        val insert = Fingerprint(
            returnType = "V",
            parameters = listOf(tabType),
            filters = listOf(fieldAccess(definingClass = adapterType, type = "I")),
        ).method
        val selected = Fingerprint(
            returnType = "V",
            parameters = listOf("L"),
            strings = listOf(LAST_TAB),
            filters = listOf(fieldAccess(definingClass = adapterType, type = "I")),
        ).method
        for ((consumer, expectedCount) in listOf(selection to 2, insert to 1, selected to 1)) {
            val reads = consumer.implementation!!.instructions.withIndex().filter { (_, instruction) ->
                instruction.opcode == Opcode.IGET && instruction.field?.toString() == initialCount
            }
            check(reads.size == expectedCount) {
                "Sticker gallery visibility: the app's code is not as expected (reads.size == expectedCount)"
            }
            for ((index, instruction) in reads.asReversed()) {
                val r = instruction as TwoRegisterInstruction
                consumer.replaceInstruction(index, "invoke-virtual/range {v${r.registerB} .. v${r.registerB}}, $adapterType->$COUNT()I")
                consumer.addInstructions(index + 1, "move-result v${r.registerA}")
            }
        }
    }
}
