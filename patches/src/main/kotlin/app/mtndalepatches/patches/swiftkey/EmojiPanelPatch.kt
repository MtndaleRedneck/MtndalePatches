package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.mtndalepatches.patches.common.notNullOf
import app.mtndalepatches.patches.common.indexOfFirstOf
import app.mtndalepatches.patches.common.lastOf
import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.implement
import com.android.tools.smali.dexlib2.AccessFlags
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
    dependsOn(swiftKeyPatchSettings, panelMarker, swiftKeyKeyFeedback, swiftKeyThemeColor)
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
        check(next.opcode == Opcode.NEW_INSTANCE) {
            "Emoji panel: the app's code is not as expected (next.opcode == Opcode.NEW_INSTANCE)"
        }
        val spare = (next as OneRegisterInstruction).registerA
        check(items == header && spare != items && items < 16 && spare < 16) {
            "Emoji panel: the app's code is not as expected (items == header && spare != items && items < 16 && spare < 16)"
        }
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
        check(holder >= 0) {
            "Emoji panel: the app's code is not as expected (holder >= 0)"
        }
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
        // Some builds keep the button in an untyped field and cast it, so it is found by the first call made on it.
        val button = holdCode.indexOfFirst { it.method?.definingClass == emojiButton }
        check(button >= 0) { "Emoji panel: the held button is never used" }
        val pressed = hold.getInstruction(button)
        val held = (pressed as? Instruction35c)?.registerC ?: (pressed as RegisterRangeInstruction).startRegister
        hold.addInstructions(button, "invoke-static/range {v$held .. v$held}, $EMOJI_LOCK->held(Ljava/lang/Object;)V")

        val popup = VariantPopup.method
        popup.implementation!!.instructions.withIndex()
            .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_VOID }
            .map { it.index }.asReversed().forEach { index ->
                popup.replaceInstruction(index, "invoke-static {p0}, $EMOJI_LOCK->popup(Landroid/view/View;)V")
                popup.addInstructions(index + 1, "return-void")
            }

        popup.addInstructions(0, "invoke-static {p2}, $EMOJI_LOCK->popupState(Ljava/lang/Object;)V")

        // The members the combined tab needs, found by what they do.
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
        val pageFields = constructor.types().indices.map {
            "${created.definingClass}->${stored.getValue(it)}:${constructor.types()[it]}"
        }

        // The list of emoji behind a page.
        val source = constructor.types()[0]
        val sourceMethods = classDefBy(source).methods
        fun only(returns: String, vararg takes: String) =
            sourceMethods.single { it.returnType == returns && it.types() == takes.toList() }.name
        val reloaders = sourceMethods.filter { it.returnType == "V" && it.types().isEmpty() }.map { it.name }
        check(reloaders.size == 2) {
            "Emoji panel: the app's code is not as expected (reloaders.size == 2)"
        }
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
        check(sourceMethods.count { it.name == item && it.types() == listOf("I") } == 1) {
            "Emoji panel: the app's code is not as expected (sourceMethods.count { it.name == item && it.types() == listOf(\"I\") } == 1)"
        }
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
        check(source in recents.interfaces) {
            "Emoji panel: the app's code is not as expected (source in recents.interfaces)"
        }
        // It announces changes through a store: an observable that can also hand out its current value.
        fun ClassDef.announcer() = superclass?.let { classDefByOrNull(it) }?.methods
            ?.singleOrNull { it.returnType == "V" && it.types() == listOf("I", "Ljava/lang/Object;") }
        val storeField = recents.fields.singleOrNull { classDefByOrNull(it.type)?.announcer() != null }
        check(storeField != null) { "Emoji panel: the Recent list no longer announces changes through a store of its own" }
        val store = classDefBy(storeField.type)
        val current = store.methods.single { it.returnType == "Ljava/lang/Object;" && it.parameterTypes.isEmpty() }
            .implementation!!.instructions.notNullOf { it.field }.name

        // Two classes of the extension call these directly, so no scrambled name is looked up while the app runs.
        fun public(type: String) = classDefBy(type).also { check(AccessFlags.PUBLIC.isSet(it.accessFlags)) { type } }
        fun invoke(type: String) =
            if (AccessFlags.INTERFACE.isSet(public(type).accessFlags)) "invoke-interface" else "invoke-virtual"
        val tabType = constructor.types()[4]
        val toneType = pages.parameterTypes[0].toString()
        val position = only("I", "Ljava/lang/String;")
        val announce = store.announcer()!!.name
        val currentType = store.fields.single { it.name == current }.type
        for (type in listOf(source, tabType, page.type, recents.type, store.type, drawnState.type, drawn.definingClass,
            toneType)) public(type)
        val bridge = "$EMOJI_LOCK".removeSuffix(";")
        val view = "Landroid/view/View;"
        val string = "Ljava/lang/String;"
        val any = "Ljava/lang/Object;"
        val runnable = "Ljava/lang/Runnable;"
        mutableClassDefBy("$bridge\$Calls;").apply {
            implement("$bridge\$SwiftKey;")
            addMethod("mtndaleSource", listOf(any), any, 1, """
                check-cast p1, ${page.type}
                iget-object v0, p1, ${pageFields[0]}
                return-object v0
            """)
            addMethod("mtndaleTab", listOf(any), string, 1, """
                check-cast p1, ${page.type}
                iget-object v0, p1, ${pageFields[4]}
                invoke-virtual {v0}, Ljava/lang/Enum;->name()$string
                move-result-object v0
                return-object v0
            """)
            addMethod("mtndaleWith", listOf(any, any, any), any, 7, """
                check-cast p1, ${page.type}
                check-cast p2, $source
                check-cast p3, ${page.type}
                new-instance v0, ${page.type}
                move-object v1, p2
                iget-object v2, p3, ${pageFields[1]}
                iget v3, p1, ${pageFields[2]}
                iget v4, p1, ${pageFields[3]}
                iget-object v5, p1, ${pageFields[4]}
                iget-object v6, p1, ${pageFields[5]}
                invoke-direct/range {v0 .. v6}, ${page.type}-><init>(${constructor.types().joinToString("")})V
                return-object v0
            """)
            fun ask(name: String, takesPosition: Boolean, method: String, returns: String) = addMethod(
                name, if (takesPosition) listOf(any, "I") else listOf(any), returns, 1,
                buildString {
                    appendLine("check-cast p1, $source")
                    appendLine("${invoke(source)} {p1${if (takesPosition) ", p2" else ""}}, " +
                        "$source->$method(${if (takesPosition) "I" else ""})$returns")
                    if (returns == "V") appendLine("return-void") else {
                        val kind = if (returns == "I") "" else "-object"
                        appendLine("move-result$kind v0")
                        appendLine("return$kind v0")
                    }
                },
            )
            ask("mtndaleOpen", false, open, "V")
            ask("mtndaleClose", false, close, "V")
            ask("mtndaleItem", true, item, string)
            ask("mtndaleDetail", true, detail, string)
            ask("mtndaleCount", false, "getCount", "I")
            addMethod("mtndaleTone", listOf(any, string), string, 1, """
                check-cast p1, $toneType
                const/4 v0, 0x1
                ${invoke(toneType)} {p1, v0, p2}, $toneType->$tone(I$string)$string
                move-result-object v0
                return-object v0
            """)
            addMethod("mtndaleChanged", listOf(any), "V", 3, """
                check-cast p1, ${recents.type}
                iget-object v0, p1, ${recents.type}->${storeField.name}:${store.type}
                iget-object v1, v0, ${store.type}->$current:$currentType
                const/4 v2, 0x1
                invoke-virtual {v0, v2, v1}, ${store.type}->$announce(I$any)V
                return-void
            """)
            fun stateField(name: String, field: String, type: String) = addMethod(name, listOf(any), any, 1, """
                check-cast p1, ${drawnState.type}
                iget-object v0, p1, ${drawnState.type}->$field:$type
                return-object v0
            """)
            stateField("mtndaleVariants", stateVariants, "Ljava/util/List;")
            stateField("mtndaleAction", stateAction, runnable)
            addMethod("mtndaleSetAction", listOf(view, runnable), "V", 0, """
                check-cast p1, ${drawn.definingClass}
                iput-object p2, p1, ${drawn.definingClass}->$popupAction:$runnable
                return-void
            """)
        }
        // The combined list becomes SwiftKey's own kind: every method of its list interface, by delegation.
        val emojiList = public(source)
        check(AccessFlags.INTERFACE.isSet(emojiList.accessFlags) && emojiList.interfaces.isEmpty()) {
            "Emoji panel: the app's code is not as expected (AccessFlags.INTERFACE.isSet(emojiList.accessFlags) && emojiList.interfaces.isEmpty())"
        }
        val combined = "$bridge\$Combined;"
        val own = mapOf(
            "$open()V" to "mtndaleOpen", "$close()V" to "mtndaleClose", "$item(I)$string" to "mtndaleItem",
            "$position($string)I" to "mtndalePosition", "$detail(I)$string" to "mtndaleDetail",
            "getCount()I" to "mtndaleCount",
        )
        mutableClassDefBy(combined).apply {
            implement(source)
            val added = emojiList.methods.filter { !AccessFlags.STATIC.isSet(it.accessFlags) }.map { method ->
                val takes = method.types()
                val returns = method.returnType
                check(takes.size <= 1 && takes.none { it == "J" || it == "D" } && returns != "J" && returns != "D") {
                    "Emoji panel: the app's code is not as expected (takes.size <= 1 && takes.none { it == \"J\" || it == \"D\" } && returns != \"J\" && returns != \"D\")"
                }
                val signature = "${method.name}(${takes.joinToString("")})$returns"
                val argument = if (takes.isEmpty()) "" else ", p1"
                val kind = when { returns == "V" -> null; returns.startsWith("L") || returns.startsWith("[") -> "-object"
                    else -> "" }
                val body = buildString {
                    val target = own[signature]
                    if (target != null) {
                        appendLine("invoke-virtual {p0$argument}, $combined->$target(${takes.joinToString("")})$returns")
                    } else {
                        // Anything else is answered by the Recent list itself.
                        appendLine("iget-object v0, p0, $combined->recents:$any")
                        appendLine("check-cast v0, $source")
                        appendLine("invoke-interface {v0$argument}, $source->$signature")
                    }
                    if (kind == null) appendLine("return-void") else {
                        appendLine("move-result$kind v0")
                        appendLine("return$kind v0")
                    }
                }
                addMethod(method.name, takes, returns, 1, body)
                signature
            }
            check(added.containsAll(own.keys)) { "SwiftKey's emoji list changed: $added" }
        }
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
