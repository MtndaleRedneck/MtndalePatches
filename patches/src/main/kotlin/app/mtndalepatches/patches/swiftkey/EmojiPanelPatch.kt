package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.notNullOf
import app.mtndalepatches.patches.common.indexOfFirstOf
import app.mtndalepatches.patches.common.lastOf
import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.fillNames
import app.morphe.patcher.patch.mutableClassDefBy
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.ClassDef
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.classDefBy
import app.mtndalepatches.patches.common.SWIFTKEY_PANEL_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SWITCHES = "$SWIFTKEY_RUNTIME/Switches;"

// Nothing here names a scrambled class or member: each target is found by text, framework calls and shapes that
// survive an app update, and the names the patched code needs are read from the method that was found.

private const val EMOJI_LOCK = "$SWIFTKEY_RUNTIME/EmojiLock;"

/** The row of tabs above the panel (SwiftKey calls it the Hub): emoji, GIF, stickers, camera. */
internal object HubRow : Fingerprint(name = "<init>", strings = listOf("hubViewModel", "searchFieldViewModel"))

/**
 * The tab a request asks for, by its toolbar item id. The toolbar's Rich media button asks for the last tab used,
 * or stickers, and the row above the panel highlights whatever id is asked for here.
 */
internal object AskedTab : Fingerprint(
    name = "<init>",
    parameters = listOf("I", "I", "Ljava/lang/String;", "Ljava/lang/String;"),
    strings = listOf("initialQuery"),
)

/** Picks the buttons the toolbar and its menu show. */
private object ToolbarItems : Fingerprint(
    parameters = listOf("Z"),
    strings = listOf("toolbar_default_order_override", "seen_ordering"),
)

/** Every request to open the panel on a tab, from the toolbar, a key or a link, makes one of these. */
private object PanelRequest : Fingerprint(name = "<init>", returnType = "V", strings = listOf("initialFeature"))

/** Builds the emoji panel's pages: guesses, Recent, then the categories. */
private object EmojiPages : Fingerprint(
    returnType = "Ljava/util/ArrayList;",
    filters = listOf(methodCall(definingClass = "Ljava/util/concurrent/Executors;", name = "newSingleThreadExecutor")),
    custom = { method, _ -> method.parameterTypes.size == 5 },
)

/** Sets up the touch handling of one emoji button. */
private object EmojiButtonSetup : Fingerprint(strings = listOf("buttonView", "emojiVariantSelectorController"))

/** Holding an emoji opens the skin tone popup, placed from the button's centre. */
private object EmojiHeld : Fingerprint(
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(methodCall(definingClass = "Landroid/graphics/Rect;", name = "centerX")),
    custom = { method, _ ->
        val calls = method.implementation?.instructions?.mapNotNull {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.let { call -> call.definingClass to call.name }
        }.orEmpty().toSet()
        calls.containsAll(
            listOf(
                "Landroid/graphics/Rect;" to "centerX",
                "Landroid/graphics/Rect;" to "centerY",
                "Ljava/lang/Math;" to "ceil",
                "Landroid/content/res/Resources;" to "getDimensionPixelOffset",
            ),
        )
    },
)

/** Draws the skin tone popup. */
private object VariantPopup : Fingerprint(
    returnType = "V",
    parameters = listOf("I", "Ljava/lang/Object;"),
    filters = listOf(methodCall(definingClass = "Landroid/widget/GridView;", name = "setAdapter")),
)

private val Instruction.method get() = (this as? ReferenceInstruction)?.reference as? MethodReference
private val Instruction.field get() = (this as? ReferenceInstruction)?.reference as? FieldReference

private val panelMarker = featureMarker(SWIFTKEY_PANEL_CONFIG)

@Suppress("unused")
val swiftKeyEmojiPanel = patch(
    description = "Adds switches for one emoji tab with locked emoji, and to remove stickers and the camera from the emoji panel.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(swiftKeyPatchSettings, panelMarker, swiftKeyKeyFeedback)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val row = HubRow.method
        val rowCode = row.implementation!!.instructions
        // The second parameter is the panel's state: its list of tabs, and the tab that is selected.
        val state = row.parameterTypes[1].toString()
        val (read, list) = rowCode.withIndex().single { (_, instruction) ->
            instruction.field?.let { it.definingClass == state && it.type == "Ljava/util/List;" } == true
        }
        val selected = rowCode.notNullOf { instruction ->
            instruction.method?.takeIf {
                it.definingClass == state && it.parameterTypes.isEmpty() && it.returnType.startsWith("L")
            }
        }
        val tabId = rowCode.mapNotNull { it.method }.firstOf {
            it.definingClass == selected.returnType && it.parameterTypes.isEmpty() && it.returnType == "I"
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
                invoke-virtual {v$header}, $selected
                move-result-object v$spare
                invoke-virtual {v$spare}, $tabId
                move-result v$spare
            """.trimIndent(),
        )

        val toolbar = ToolbarItems.method
        val toolbarCode = toolbar.implementation!!.instructions
        val stock = toolbarCode.withIndex().single { (_, instruction) ->
            instruction.opcode == Opcode.SGET_OBJECT && instruction.field?.type == "Ljava/util/List;"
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
        // The first parameter is SwiftKey's interface for an emoji button.
        val emojiButton = setup.parameterTypes[0].toString()
        // The "may this button be held" check is built right after the button's holder.
        val holder = setupCode.indexOfFirstOf(2) { instruction ->
            instruction.method?.let {
                it.name == "<init>" && it.parameterTypes.firstOrNull()?.toString() == emojiButton
            } == true
        }
        check(holder >= 0)
        val (predicate, wrapped) = setupCode.withIndex().firstOf(2) { (index, instruction) ->
            index > holder && instruction.method?.let {
                it.name == "<init>" &&
                    it.parameterTypes.map(CharSequence::toString) ==
                    listOf("I", "Ljava/lang/Object;", "Ljava/lang/Object;")
            } == true
        }.let { it.index to it.value as Instruction35c }
        // The type it is used as: that of the parameter it is passed to.
        val predicateType = setupCode.drop(predicate + 1).notNullOf { instruction ->
            val call = instruction.method ?: return@notNullOf null
            val used = instruction as? Instruction35c ?: return@notNullOf null
            val registers = listOf(used.registerC, used.registerD, used.registerE, used.registerF, used.registerG)
                .take(used.registerCount)
            val at = registers.indexOf(wrapped.registerC) - if (instruction.opcode == Opcode.INVOKE_STATIC) 0 else 1
            if (at < 0) null else call.parameterTypes.getOrNull(at)?.toString()
        }
        setup.addInstructions(
            predicate + 1,
            """
                invoke-static {v${wrapped.registerC}, v${wrapped.registerF}}, $EMOJI_LOCK->hold(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v${wrapped.registerC}
                check-cast v${wrapped.registerC}, $predicateType
            """.trimIndent(),
        )
        // The first instructions of a method this large still have every local register free.
        setup.addInstructions(
            0,
            """
                move-object/from16 v0, p2
                move-object/from16 v1, p0
                invoke-static {v0, v1}, $EMOJI_LOCK->bind(Landroid/view/View;Ljava/lang/Object;)V
            """.trimIndent(),
        )

        val hold = EmojiHeld.method
        val holdCode = hold.implementation!!.instructions
        val variants = holdCode.withIndex().single { (_, instruction) ->
            instruction.method?.let {
                it.returnType == "Ljava/util/List;" &&
                    it.parameterTypes.map(CharSequence::toString) == listOf("I", "Ljava/lang/String;")
            } == true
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
            instruction.field?.type == emojiButton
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

        // The extension reaches into these by name; give it the names this SwiftKey uses.
        fun Method.types() = parameterTypes.map(CharSequence::toString)
        val creations = pages.implementation!!.instructions.toList()
        val created = creations.firstOf { instruction ->
            instruction.method?.let {
                it.name == "<init>" && it.parameterTypes.size == 6 &&
                    it.parameterTypes[2].toString() == "I" && it.parameterTypes[3].toString() == "I"
            } == true
        }.method!!
        val page = classDefBy(created.definingClass)
        val constructor = page.methods.single { it.name == "<init>" && it.types().size == 6 }
        val firstParameter = constructor.implementation!!.registerCount - 6
        val stored = constructor.implementation!!.instructions.mapNotNull { instruction ->
            val field = instruction.field ?: return@mapNotNull null
            (instruction as TwoRegisterInstruction).registerA - firstParameter to field.name
        // A parameter's register is reused later in the constructor, so its first store is the one that counts.
        }.asReversed().toMap()
        val pageFields = (0..5).joinToString(",") { stored.getValue(it) }

        // The list of emoji behind a page.
        val source = constructor.types()[0]
        val sourceMethods = classDefBy(source).methods
        fun only(returns: String, vararg takes: String) =
            sourceMethods.single { it.returnType == returns && it.types() == takes.toList() }.name
        val reloaders = sourceMethods.filter { it.returnType == "V" && it.types().isEmpty() }.map { it.name }
        check(reloaders.size == 2)
        // The panel's grid closes the list; the other of the pair loads it.
        val close = Fingerprint(
            definingClass = "Lcom/touchtype/keyboard/view/richcontent/emoji/EmojiRecyclerView;",
            custom = { method, _ ->
                method.implementation?.instructions?.any {
                    it.method?.let { call -> call.definingClass == source && call.returnType == "V" &&
                        call.parameterTypes.isEmpty() } == true
                } == true
            },
        ).method.implementation!!.instructions.mapNotNull { it.method }
            .single { it.definingClass == source && it.returnType == "V" && it.parameterTypes.isEmpty() }.name
        val open = reloaders.single { it != close }
        // The loader reads each emoji with the same method the grid shows; the other text getter is its detail.
        val item = Fingerprint(
            filters = listOf(methodCall(definingClass = source, name = open, parameters = listOf(), returnType = "V")),
        ).method.implementation!!.instructions.mapNotNull { it.method }
            .filter { it.definingClass == source && it.returnType == "Ljava/lang/String;" }
            .map { it.name }.distinct().single()
        // The combined list answers it by position.
        check(sourceMethods.count { it.name == item && it.types() == listOf("I") } == 1)
        val detail = sourceMethods.single {
            it.returnType == "Ljava/lang/String;" && it.types() == listOf("I") && it.name != item
        }.name

        val tone = classDefBy(pages.parameterTypes[0].toString()).methods.single {
            it.returnType == "Ljava/lang/String;" && it.types() == listOf("I", "Ljava/lang/String;")
        }.name

        val drawn = VariantPopup.method
        val drawnState = classDefBy(drawn.implementation!!.instructions.firstOf(5) { it.opcode == Opcode.CHECK_CAST }
            .let { ((it as ReferenceInstruction).reference as TypeReference).type })
        val stateVariants = drawnState.fields.single { it.type == "Ljava/util/List;" }.name
        val stateAction = drawnState.fields.single { it.type == "Ljava/lang/Runnable;" }.name
        val popupAction = classDefBy(drawn.definingClass).fields.single { it.type == "Ljava/lang/Runnable;" }.name

        // The Recent list: the source made just before the page for the tab named RECENTS.
        val tabs = classDefBy(constructor.types()[4]).methods.single { it.name == "<clinit>" }
            .implementation!!.instructions.toList()
        val named = tabs.indexOfFirstOf {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "RECENTS"
        }
        val recentsTab = tabs.drop(named).firstOf(13) { it.opcode == Opcode.SPUT_OBJECT }.field!!.toString()
        val asked = creations.indexOfFirstOf { it.field?.toString() == recentsTab }
        val make = creations.drop(asked).indexOfFirstOf { it.method?.toString() == created.toString() } + asked
        val sourceRegister = (creations[make] as RegisterRangeInstruction).startRegister + 1
        val made = creations.take(make).lastOf(3) {
            it.opcode == Opcode.NEW_INSTANCE && (it as OneRegisterInstruction).registerA == sourceRegister
        }
        val recents = classDefBy(((made as ReferenceInstruction).reference as TypeReference).type)
        check(source in recents.interfaces)
        // It announces changes through a store: an observable that can also hand out its current value.
        fun ClassDef.announcer() = superclass?.let { classDefByOrNull(it) }?.methods
            ?.singleOrNull { it.returnType == "V" && it.types() == listOf("I", "Ljava/lang/Object;") }
        val storeField = recents.fields.single { classDefByOrNull(it.type)?.announcer() != null }
        val store = classDefBy(storeField.type)
        val current = store.methods.single { it.returnType == "Ljava/lang/Object;" && it.parameterTypes.isEmpty() }
            .implementation!!.instructions.notNullOf { it.field }.name

        val names = mapOf(
            "pageFields" to pageFields, "openName" to open, "closeName" to close, "itemName" to item,
            "positionName" to only("I", "Ljava/lang/String;"), "detailName" to detail, "toneName" to tone,
            "stateVariantsName" to stateVariants, "stateActionName" to stateAction,
            "popupActionName" to popupAction, "recentsStoreName" to storeField.name,
            "storeChangedName" to store.announcer()!!.name, "storeStateName" to current,
        )
        mutableClassDefBy(EMOJI_LOCK).fillNames(names)

        val request = PanelRequest.method
        // The third parameter is the tab the request is for.
        val tab = request.parameterTypes[2].toString()
        request.addInstructions(
            0,
            """
                invoke-static/range {p3 .. p3}, $SWITCHES->visibleTab(Ljava/lang/Enum;)Ljava/lang/Enum;
                move-result-object p3
                check-cast p3, $tab
            """.trimIndent(),
        )
    }
}
