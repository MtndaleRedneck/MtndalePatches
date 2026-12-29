package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.requireMatches
import app.mtndalepatches.patches.common.notNullOf
import app.mtndalepatches.patches.common.indexOfFirstOf
import app.mtndalepatches.patches.common.lastOf
import app.mtndalepatches.patches.common.firstOf
import app.mtndalepatches.patches.common.addMethod
import app.mtndalepatches.patches.common.implement
import app.mtndalepatches.patches.common.SWIFTKEY_CLIPBOARD_CONFIG
import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.string
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.Method
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private val dedicatedCandidateClipboardSlot = resourcePatch {
    execute {
        // Keep the stock holders, their actions, and the predictions' width intact. Clipboard gets
        // its own frame laid over the right end of the prediction row.
        document("res/layout/candidate_container_layout.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val root = doc.documentElement
            check(root.tagName == "merge") {
                "Clipboard shortcuts: the app's code is not as expected (root.tagName == \"merge\")"
            }
            val frames = root.getElementsByTagName("FrameLayout").let { nodes ->
                (0 until nodes.length).map { nodes.item(it) as Element }
            }
            fun Element.readId() = getAttributeNS(android, "id").substringAfter('/')
            val stockEnd = frames.single { it.readId() == "end_view_container" }
            val predictions = frames.single { it.readId() == "tap_view_container" }
            val switchEnd = frames.single { it.readId() == "layout_switch_container" }
            // Preserve the decoder's actual package namespace and prefix for stock attributes.
            val endAttribute = switchEnd.attributes.let { attributes ->
                (0 until attributes.length).map { attributes.item(it) }.single { it.localName == "layout_constraintEnd_toEndOf" }
            }
            val app = requireNotNull(endAttribute.namespaceURI)
            val prefix = requireNotNull(endAttribute.prefix)
            check(predictions.getAttributeNS(app, "layout_constraintEnd_toStartOf").substringAfter('/') == "end_view_container") {
                "Clipboard shortcuts: the app's code is not as expected (predictions.getAttributeNS(app, \"layout_constraintEnd_toStartOf\").substringAfter('/') == \"end_view_container\")"
            }
            val slot = doc.createElement("FrameLayout")
            val id = "mtndale_clipboard_slot"
            check(frames.none { it.readId() == id }) {
                "Clipboard shortcuts: the app's code is not as expected (frames.none { it.readId() == id })"
            }
            slot.setAttributeNS(android, "android:id", "@+id/$id")
            slot.setAttributeNS(android, "android:tag", id)
            slot.setAttributeNS(android, "android:visibility", "gone")
            for (name in listOf("layout_width", "layout_height")) {
                slot.setAttributeNS(android, "android:$name", stockEnd.getAttributeNS(android, name).also { check(it.isNotEmpty()) })
            }
            for (name in listOf("layout_constraintBottom_toBottomOf", "layout_constraintTop_toTopOf")) {
                slot.setAttributeNS(app, "$prefix:$name", stockEnd.getAttributeNS(app, name).also { check(it.isNotEmpty()) })
            }
            slot.setAttributeNS(app, "$prefix:layout_constraintEnd_toEndOf", endAttribute.nodeValue)
            // Outside the stock chain, over the empty space at the right end: nothing else moves.
            root.appendChild(slot)
        }
    }
}

/**
 * Android 16 hides an app's keyboard on Back without asking it, unless the app keeps the older Back handling. SwiftKey
 * targets that release, so it says so here, and Back reaches onKeyDown again.
 */
private val keyboardReceivesBack = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val application = doc.getElementsByTagName("application").item(0) as Element
            application.setAttribute("android:enableOnBackInvokedCallback", "false")
        }
    }
}

// SwiftKey's own classes are found by their text, layouts and shapes, never by their scrambled names, and the
// names the patched code needs are read from what was found.

/** The toolbar's controller. */
private object ToolbarController : Fingerprint(strings = listOf("No Hub item for toolbar item type "))

private object StockToolbar : Fingerprint(
    classFingerprint = ToolbarController,
    name = "<init>",
    returnType = "V",
)

/** Holds the builders of the keyboard's keys. */
private object KeyBuilders : Fingerprint(strings = listOf("IME Go key requires a bottom icon"))

/** Makes a key from its content, gestures and spoken label; the emoji key passes through here. */
private object StockKeyBuilder : Fingerprint(
    classFingerprint = KeyBuilders,
    custom = { method, _ ->
        method.parameterTypes.size == 6 && method.returnType.startsWith("L") &&
            method.implementation?.instructions?.count { it.opcode == Opcode.NEW_INSTANCE } == 2
    },
)

/** The suggestion bar's view, known by the layout it is built from. */
internal object CandidateContainerView : Fingerprint(
    name = "<init>",
    filters = listOf(resourceLiteral(ResourceType.LAYOUT, "candidate_container_layout")),
)

/** Lays the bar out again. */
internal object StockCandidateContainer : Fingerprint(
    classFingerprint = CandidateContainerView,
    parameters = emptyList(),
    returnType = "V",
    filters = listOf(methodCall(name = "removeAllViews")),
)

private object StockKeyDown : Fingerprint(
    definingClass = "Lcom/touchtype/KeyboardService;",
    name = "onKeyDown",
    parameters = listOf("I", "Landroid/view/KeyEvent;"),
    returnType = "Z",
)

private object StockKeyUp : Fingerprint(
    definingClass = "Lcom/touchtype/KeyboardService;",
    name = "onKeyUp",
    parameters = listOf("I", "Landroid/view/KeyEvent;"),
    returnType = "Z",
)

internal object StockInputStart : Fingerprint(
    definingClass = "Lcom/touchtype/KeyboardService;",
    name = "onStartInputView",
    parameters = listOf("Landroid/view/inputmethod/EditorInfo;", "Z"),
    returnType = "V",
)

internal object StockInputEnd : Fingerprint(
    definingClass = "Lcom/touchtype/KeyboardService;",
    name = "onFinishInputView",
    parameters = listOf("Z"),
    returnType = "V",
)

/** Draws the sync switch row at the top of the clipboard panel. */
private object StockSyncRow : Fingerprint(
    parameters = emptyList(),
    returnType = "V",
    filters = listOf(
        string("cloud_clipboard_syncing_enabled_key"),
        methodCall(name = "setOnCheckedChangeListener"),
    ),
)

/** Picks which prompt, if any, the clipboard panel shows above its items. */
private object StockClipboardPrompt : Fingerprint(
    parameters = emptyList(),
    strings = listOf("Unexpected banner type: "),
)

/** A rich content panel (emoji, GIFs, stickers) as the panel on screen. */
private object RichPanelState : Fingerprint(name = "toString", strings = listOf("RichContentPanelState(initialFeature="))

/** Switches the keyboard between layouts; it also follows the number row setting. */
private object LayoutSwitcher : Fingerprint(name = "onSharedPreferenceChanged", strings = listOf("pref_number_display_key"))

/** Holds the layout on screen; remembers the last symbols layout for each language. */
private object LayoutState : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    strings = listOf("pref_last_used_symbols_layout_key_"),
)

/** The part of the keyboard service that runs the full keyboard. */
private object KeyboardDelegate : Fingerprint(strings = listOf("FullKeyboardServiceDelegate"))

/** A keyboard layout. */
private object Layout : Fingerprint(name = "<clinit>", strings = listOf("NULL_LAYOUT", "null_layout"))

/** The content of a key that shows an icon. */
private object KeyIcon : Fingerprint(name = "toString", strings = listOf("IconId: "))

/** A key face made of two parts, one above the other. */
private object StackedContent : Fingerprint(name = "toString", strings = listOf("{Bottom: ", ", Top: "))

private val Instruction.field get() = (this as? ReferenceInstruction)?.reference as? FieldReference
private val Instruction.method get() = (this as? ReferenceInstruction)?.reference as? MethodReference
private fun String.dotted() = removePrefix("L").removeSuffix(";").replace('/', '.')

private val installedConfig = featureMarker(SWIFTKEY_CLIPBOARD_CONFIG)

@Suppress("unused")
val swiftKeyClipboardShortcuts = patch(
    description = "Opens the clipboard from the suggestion bar or by holding the emoji key.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(
        dedicatedCandidateClipboardSlot, keyboardReceivesBack, swiftKeyKeyFeedback, swiftKeyThemeColor, installedConfig,
    )
    extendWith("extensions/swiftkey.mpe")

    execute {
        val toolbar = StockToolbar.method
        check(toolbar.parameterTypes.first().toString() == "Lcom/touchtype/KeyboardService;") {
            "Clipboard shortcuts: the app's code is not as expected (toolbar.parameterTypes.first().toString() == \"Lcom/touchtype/KeyboardService;\")"
        }
        val ctor = toolbar.implementation!!
        val instructions = ctor.instructions
        val toolbarEnd = instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.single().index
        // The two fields that keep the constructor's first two arguments.
        val (service, model) = toolbar.parameterTypes.take(2).map { type ->
            instructions.mapNotNull { (it as? ReferenceInstruction)?.reference as? FieldReference }
                .firstOf { it.definingClass == toolbar.definingClass && it.type == type.toString() }
        }
        // The constructor's last step is to keep a value in its own object, so p0 still holds the object there.
        val self = ctor.registerCount - 1 - toolbar.parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2.toInt() else 1 }
        val lastStore = instructions[toolbarEnd - 1] as? TwoRegisterInstruction
        check(lastStore?.opcode == Opcode.IPUT_OBJECT && lastStore.registerB == self) {
            "Clipboard shortcuts: the toolbar constructor no longer ends by setting one of its own fields"
        }
        // The added method has registers of its own, so none has to be free in the constructor.
        mutableClassDefBy(toolbar.definingClass).addMethod(
            "patch_attachClipboard", emptyList(), "V", locals = 2,
            body = """
                iget-object v0, p0, $service
                iget-object v1, p0, $model
                invoke-static {v0, v1}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->attach(Landroid/inputmethodservice/InputMethodService;Ljava/lang/Object;)V
                return-void
            """,
        )
        toolbar.addInstructions(
            toolbarEnd,
            "invoke-virtual/range {p0 .. p0}, ${toolbar.definingClass}->patch_attachClipboard()V",
        )

        // The key builder's fifth parameter is a key's actions, and their factory takes a callback that sets them up.
        val keyBuilder = StockKeyBuilder.method
        val actions = keyBuilder.parameterTypes[4].toString()
        val icon = keyBuilder.parameterTypes[3].toString()
        val factory = Fingerprint(
            returnType = actions,
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            custom = { method, _ ->
                method.parameterTypes.size == 2 && method.implementation?.instructions?.count {
                    it.opcode == Opcode.INVOKE_INTERFACE
                } == 1
            },
        ).method
        val stockInvoke = factory.implementation!!.instructions.withIndex().single { (_, insn) ->
            insn.opcode == Opcode.INVOKE_INTERFACE && (insn as? ReferenceInstruction)?.reference.let {
                it is MethodReference && it.name == "invoke"
            }
        }
        val builder = (stockInvoke.value as Instruction35c).registerD
        // Insert before the callback. The stock callback then registers tap and rendering unchanged.
        factory.addInstructions(stockInvoke.index, """
            invoke-static {p1, v$builder}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->registerFromDelegate(Ljava/lang/Object;Ljava/lang/Object;)V
        """.trimIndent())

        keyBuilder.addInstructions(0, """
            invoke-static/range {p4 .. p4}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->emojiKeyIcon(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object p4
            check-cast p4, $icon
        """.trimIndent())

        val container = StockCandidateContainer.method
        val returns = container.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
        check(returns.isNotEmpty()) {
            "Clipboard shortcuts: the app's code is not as expected (returns.isNotEmpty())"
        }
        for ((index, _) in returns.asReversed()) {
            container.addInstructions(index, """
                invoke-static/range {p0 .. p0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->mountCandidateShortcut(Landroid/view/View;)V
            """.trimIndent())
        }
        // Hook the return that follows the switch getting its listener: only that path says the sync is on.
        // The method's other returns grey the row out on an error, or hide it.
        val syncRow = StockSyncRow.method
        val drawn = syncRow.implementation!!.instructions.withIndex().zipWithNext().single { (before, after) ->
            after.value.opcode == Opcode.RETURN_VOID &&
                (before.value as? ReferenceInstruction)?.reference.let {
                    it is MethodReference && it.name == "setOnCheckedChangeListener"
                }
        }.second
        // The row's own view: the first thing the method reads from its object.
        val row = syncRow.implementation!!.instructions
            .mapNotNull { (it as? ReferenceInstruction)?.reference as? FieldReference }
            .firstOf(3) { it.definingClass == syncRow.definingClass }
        check(row.type == "Ljava/lang/Object;") {
            "Clipboard shortcuts: the app's code is not as expected (row.type == \"Ljava/lang/Object;\")"
        }
        syncRow.addInstructions(drawn.index, """
            iget-object v0, p0, $row
            check-cast v0, Landroid/view/View;
            invoke-static {v0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->syncRowDrawn(Landroid/view/View;)V
        """.trimIndent())

        syncRow.addInstructions(0, """
            iget-object v0, p0, $row
            check-cast v0, Landroid/view/View;
            invoke-static {v0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->syncRowDrawing(Landroid/view/View;)V
        """.trimIndent())

        fun Method.types() = parameterTypes.map(CharSequence::toString)

        // The extension opens and closes panels through the toolbar's model; give it the names on that path.
        val panels = classDefBy(toolbar.parameterTypes[1].toString())
        val open = panels.methods.single { it.returnType == "V" && it.types() == listOf("Ljava/lang/String;") }.name
        val back = panels.methods.single { method ->
            method.types().singleOrNull()?.let { type ->
                classDefByOrNull(type)?.methods?.any { enum ->
                    enum.name == "<clinit>" && enum.implementation!!.instructions.any {
                        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string ==
                            "TOOLBAR_PANEL_BACK_BUTTON"
                    }
                }
            } == true
        }
        val stateField = panels.fields.single()
        val stateClass = classDefBy(stateField.type)
        // The one place that changes the panel on screen: it takes the panel and asks the stock restriction first.
        val change = stateClass.methods.single {
            it.parameterTypes.size == 3 && it.types().first() == stateClass.type && it.types()[2] == back.types()[0]
        }
        val changeCode = change.implementation!!.instructions.toList()
        val denied = changeCode.indexOfFirstOf {
            it.method?.let { call -> call.returnType == "Z" && call.parameterTypes.isEmpty() &&
                stateClass.fields.any { field -> field.type == call.definingClass } } == true
        }
        val restriction = changeCode[denied].method!!
        val panelField = stateClass.fields.single { it.type == change.types()[1] }.name

        // The tab row: the panel that draws it leads, through its router, to the overlay's row state.
        val hub = classDefBy(HubRow.method.definingClass)
        // The rich content overlay also holds the state of the tab row above its panels.
        val overlayType = RichOverlayEntry.method.definingClass
        val overlay = classDefBy(overlayType).methods.single {
            it.name == "<init>" && it.types().size == 4 && it.types().first() == panels.type
        }
        val rowRegister = overlay.implementation!!.registerCount - overlay.parameterTypes.size + 2
        val rowState = overlay.implementation!!.instructions.firstOf {
            it.opcode == Opcode.IPUT_OBJECT && (it as TwoRegisterInstruction).registerA == rowRegister
        }.field!!.name
        val dismiss = classDefBy(overlay.parameterTypes[2].toString()).methods.single {
            it.returnType == "V" && it.types() == listOf("I")
        }.name
        val router = hub.fields.single { field ->
            // The router is the one made from the overlay alone.
            classDefByOrNull(field.type)?.methods?.any {
                it.name == "<init>" && it.types() == listOf(overlayType)
            } == true
        }
        // Back from a symbols page: from the service to what switches layouts, then to the layout on screen.
        val switcher = classDefBy(LayoutSwitcher.method.definingClass)
        val layout = Layout.method.definingClass
        val holderType = LayoutState.method.definingClass
        val switch = switcher.methods.single { method ->
            method.returnType == "V" && method.types().size == 2 && method.types()[1] == layout &&
                method.implementation?.instructions?.any { it.method?.definingClass == holderType } == true
        }
        val switcherState = switcher.fields.single()
        val layouts = classDefBy(LayoutState.method.definingClass)
        val layoutsField = classDefBy(switcherState.type).fields.single { it.type == layouts.type }.name
        val breadcrumb = switch.types()[0]
        // The switch passes on to the holder, which records the new layout as the one on screen.
        val show = switch.implementation!!.instructions.mapNotNull { it.method }
            .single { it.definingClass == layouts.type }
        val current = layouts.methods.single { it.name == show.name && it.types() == show.parameterTypes.map(CharSequence::toString) }
            .implementation!!.instructions.single { it.opcode == Opcode.IPUT_OBJECT && it.field?.type == layout }.field!!.name
        val layoutType = classDefBy(layout).fields.single { field ->
            !AccessFlags.STATIC.isSet(field.accessFlags) && field.type != layout && classDefByOrNull(field.type)?.methods?.any { enum ->
                enum.name == "<clinit>" && enum.implementation!!.instructions.mapNotNull {
                    ((it as? ReferenceInstruction)?.reference as? StringReference)?.string
                }.containsAll(listOf("PIN", "PHONE"))
            } == true
        }.name
        val (pages, letters) = layouts.fields.notNullOf { field ->
            classDefByOrNull(field.type)?.methods?.singleOrNull { it.returnType == layout && it.types().isEmpty() }
                ?.let { field.name to it.name }
        }
        val delegate = classDefBy(KeyboardDelegate.matchAll().map { it.originalMethod.definingClass }.distinct()
            .single { type -> classDefBy(type).fields.any { it.type == switcher.type } })
        // The service reaches the running keyboard through a stand-in that shares its interface.
        val (serviceField, keyboardField) = classDefBy("Lcom/touchtype/KeyboardService;").fields.notNullOf { field ->
            classDefByOrNull(field.type)?.fields?.singleOrNull { it.type in delegate.interfaces }
                ?.let { field.name to it.name }
        }

        // The clipboard hint on the emoji key is built the way the microphone hint above the comma is.
        val iconType = KeyIcon.method.definingClass
        val iconClass = classDefBy(iconType)
        val iconMaker = iconClass.methods.single { it.name == "<init>" && it.types().size == 8 }
        val part = iconClass.interfaces.single()
        val stacked = StackedContent.method.definingClass
        val stack = classDefBy(stacked).methods.single { it.name == "<init>" && it.types().size == 6 }
        val placement = stack.types()[4]
        // The comma's face has two such hints, placed apart; the microphone's has larger ones.
        val hinted = Fingerprint(
            filters = listOf(methodCall(definingClass = stacked, name = "<init>")),
            custom = { method, _ ->
                val numbers = method.implementation?.instructions?.mapNotNull {
                    (it as? NarrowLiteralInstruction)?.narrowLiteral
                }.orEmpty()
                0.65f.toRawBits() in numbers && 0.4f.toRawBits() in numbers
            },
        ).method.implementation!!.instructions.toList()
        // Only the larger hint names its placement right before its size.
        val smiley = hinted.indices.mapNotNull { index ->
            val field = hinted[index].field ?: return@mapNotNull null
            val next = hinted.subList(index + 1, minOf(index + 4, hinted.size))
            field.takeIf {
                next.any { (it as? NarrowLiteralInstruction)?.narrowLiteral == 0.65f.toRawBits() } &&
                    classDefByOrNull(field.type)?.let { placement in it.interfaces } == true
            }
        }.single()

        // Holding a key: its action builder registers a condition and what to do, as the other held keys do.
        val register = Fingerprint(
            returnType = "V",
            custom = { method, classDef ->
                val types = method.parameterTypes.map(CharSequence::toString)
                types.size == 4 && types[2] == "Ljava/lang/String;" && types[3].startsWith("[") &&
                    classDef.fields.any { it.type == "Lcom/touchtype/KeyboardService;" }
            },
        ).method
        val factoryType = register.definingClass
        val holdDelegate = Fingerprint(
            name = "invoke",
            filters = listOf(methodCall(definingClass = factoryType, name = register.name)),
            custom = { method, classDef ->
                classDef.fields.any { it.type == factoryType } && classDef.fields.any { it.type == "I" } &&
                    // One class shared by several keys, none of which needs a text of its own.
                    classDef.fields.none { it.type == "Ljava/lang/String;" } &&
                    method.implementation?.instructions?.any { it.opcode == Opcode.PACKED_SWITCH } == true &&
                    method.implementation?.instructions?.any {
                        it.method?.let { call -> call.definingClass == factoryType && call.name == register.name &&
                            call.parameterTypes.size == 4 } == true
                    } == true
            },
        ).method
        val delegateClass = classDefBy(holdDelegate.definingClass)
        val delegateCode = holdDelegate.implementation!!.instructions.toList()
        // Before the hold is registered, the key is told to let go of its pressed state.
        // What is let go is state the delegate keeps in one of its own fields. Other constructors of the same shape
        // elsewhere in the method take something else.
        fun stateFor(index: Int): FieldReference? {
            val call = delegateCode[index].method ?: return null
            if (call.name != "<init>" || call.parameterTypes.size != 2 || call.parameterTypes[0].toString() != "I") return null
            val argument = (delegateCode[index] as Instruction35c).registerE
            val read = delegateCode.take(index).lastOrNull {
                it.opcode == Opcode.IGET_OBJECT && (it as TwoRegisterInstruction).registerA == argument
            }?.field
            return read?.takeIf { it.definingClass == holdDelegate.definingClass }
        }
        val letGo = delegateCode.indices.firstOrNull { stateFor(it) != null }
        check(letGo != null) { "Clipboard shortcuts: the call that lets go of a held key was not found" }
        requireMatches(delegateCode.indices.filter { stateFor(it) != null }.map { delegateCode[it] }, 1)
        val release = delegateCode[letGo].method!!
        val pressed = (delegateCode[letGo] as Instruction35c).registerE
        val stateRead = stateFor(letGo)!!

        // The extension calls SwiftKey through its own interface: give Calls a method for each thing it needs, so
        // no scrambled name is looked up while the app runs.
        fun public(type: String) = classDefBy(type).also { check(AccessFlags.PUBLIC.isSet(it.accessFlags)) { "$type is not public" } }
        fun invoke(type: String) =
            if (AccessFlags.INTERFACE.isSet(public(type).accessFlags)) "invoke-interface" else "invoke-virtual"
        // Every member used below is used from another class.
        fun field(owner: String, name: String) = public(owner).fields.single { it.name == name }
            .also { check(AccessFlags.PUBLIC.isSet(it.accessFlags)) { "$owner->$name is not public" } }
        fun ref(owner: String, name: String) = "$owner->$name:${field(owner, name).type}"
        fun only(owner: String, type: String) = public(owner).fields.single { it.type == type }.name
        fun call(owner: String, name: String, takes: List<String>): String {
            val method = public(owner).methods.single { it.name == name && it.types() == takes }
            check(AccessFlags.PUBLIC.isSet(method.accessFlags)) { "$owner->$name is not public" }
            return "$owner->$name(${takes.joinToString("")})${method.returnType}"
        }
        fun made(type: String, takes: List<String>): String {
            check(public(type).methods.any {
                it.name == "<init>" && it.types() == takes && AccessFlags.PUBLIC.isSet(it.accessFlags)
            }) { "$type has no public constructor" }
            return "$type-><init>(${takes.joinToString("")})V"
        }

        val any = "Ljava/lang/Object;"
        val string = "Ljava/lang/String;"
        val ime = "Landroid/inputmethodservice/InputMethodService;"
        val keyboardService = "Lcom/touchtype/KeyboardService;"
        val controller = panels.type
        val restrictionType = restriction.definingClass
        val restrictionField = only(stateClass.type, restrictionType)
        val trigger = back.types()[0]
        public(trigger)
        val richPanel = RichPanelState.method.definingClass
        public(richPanel)
        public(hub.type)
        val routerField = ref(hub.type, router.name)
        val rowField = ref(router.type, only(router.type, overlayType))
        val rowStateField = ref(overlayType, rowState)
        val rowStateType = overlay.parameterTypes[2].toString()

        // The panel on screen may be private to its holder, so the holder hands it out itself.
        mutableClassDefBy(stateClass.type).addMethod("mtndalePanel", emptyList(), any, 1, """
            iget-object v0, p0, ${stateClass.type}->$panelField:${change.types()[1]}
            return-object v0
        """)

        // From the service to what switches layouts.
        val stand = field(keyboardService, serviceField).type
        val toSwitcher = """
            check-cast p1, $keyboardService
            iget-object v0, p1, ${ref(keyboardService, serviceField)}
            iget-object v0, v0, ${ref(stand, keyboardField)}
            check-cast v0, ${public(delegate.type).type}
            iget-object v0, v0, ${ref(delegate.type, only(delegate.type, switcher.type))}
        """.trimIndent()
        val toLayouts = """
            iget-object v1, v0, ${ref(switcher.type, switcherState.name)}
            iget-object v1, v1, ${ref(switcherState.type, layoutsField)}
        """.trimIndent()
        val pagesType = field(layouts.type, pages).type

        val state = iconMaker.types()[1]
        val alignment = iconMaker.types()[7]
        for (type in listOf(state, alignment, placement, part, layout, breadcrumb)) public(type)

        val actor = register.parameterTypes[3].toString().removePrefix("[")
        val condition = register.parameterTypes[1].toString()
        val builderType = register.parameterTypes[0].toString()
        val pressState = release.parameterTypes[1].toString()
        for (type in listOf(actor, condition, builderType, pressState)) public(type)
        val heldFactory = ref(holdDelegate.definingClass, only(holdDelegate.definingClass, factoryType))
        val heldCase = ref(holdDelegate.definingClass, only(holdDelegate.definingClass, "I"))

        val bridge = "$SWIFTKEY_RUNTIME/ClipboardShortcuts"
        mutableClassDefBy("$bridge\$Calls;").apply {
            implement("$bridge\$SwiftKey;")
            addMethod("mtndaleOpen", listOf(any), "V", 1, """
                check-cast p1, $controller
                const/4 v0, 0x0
                ${invoke(controller)} {p1, v0}, ${call(controller, open, listOf(string))}
                return-void
            """)
            addMethod("mtndaleRestricted", listOf(any), "Z", 1, """
                check-cast p1, $controller
                iget-object v0, p1, ${ref(controller, stateField.name)}
                iget-object v0, v0, ${ref(stateClass.type, restrictionField)}
                ${invoke(restrictionType)} {v0}, ${call(restrictionType, restriction.name, emptyList())}
                move-result v0
                return v0
            """)
            addMethod("mtndalePanel", listOf(any), any, 1, """
                check-cast p1, $controller
                iget-object v0, p1, ${ref(controller, stateField.name)}
                invoke-virtual {v0}, ${public(stateClass.type).type}->mtndalePanel()$any
                move-result-object v0
                return-object v0
            """)
            addMethod("mtndaleBack", listOf(any), "V", 2, """
                check-cast p1, $controller
                const-class v0, $trigger
                const-string v1, "TOOLBAR_PANEL_BACK_BUTTON"
                invoke-static {v0, v1}, Ljava/lang/Enum;->valueOf(Ljava/lang/Class;$string)Ljava/lang/Enum;
                move-result-object v0
                check-cast v0, $trigger
                ${invoke(controller)} {p1, v0}, ${call(controller, back.name, listOf(trigger))}
                return-void
            """)
            fun isA(name: String, type: String) = addMethod(name, listOf(any), "Z", 1, """
                instance-of v0, p1, $type
                return v0
            """)
            isA("mtndaleRichPanel", richPanel)
            isA("mtndaleHub", hub.type)
            addMethod("mtndaleDismissTabRow", listOf(any), "V", 2, """
                check-cast p1, ${hub.type}
                iget-object v0, p1, $routerField
                iget-object v0, v0, $rowField
                iget-object v0, v0, $rowStateField
                check-cast v0, $rowStateType
                const/4 v1, 0x3
                ${invoke(rowStateType)} {v0, v1}, ${call(rowStateType, dismiss, listOf("I"))}
                return-void
            """)
            addMethod("mtndaleLayoutType", listOf(ime), "Ljava/lang/Enum;", 2, toSwitcher + "\n" + toLayouts + "\n" + """
                iget-object v1, v1, ${ref(layouts.type, current)}
                iget-object v0, v1, ${ref(layout, layoutType)}
                return-object v0
            """.trimIndent())
            addMethod("mtndaleToLetters", listOf(ime), "V", 3, toSwitcher + "\n" + toLayouts + "\n" + """
                iget-object v1, v1, ${ref(layouts.type, pages)}
                ${invoke(pagesType)} {v1}, ${call(pagesType, letters, emptyList())}
                move-result-object v1
                new-instance v2, $breadcrumb
                invoke-direct {v2}, ${made(breadcrumb, emptyList())}
                ${invoke(switcher.type)} {v0, v2, v1}, ${call(switcher.type, switch.name, listOf(breadcrumb, layout))}
                return-void
            """.trimIndent())
            val iconId = ref(iconType, only(iconType, "I"))
            addMethod("mtndaleIconId", listOf(any), "I", 1, """
                instance-of v0, p1, $iconType
                if-eqz v0, :other
                check-cast p1, $iconType
                iget v0, p1, $iconId
                return v0
                :other
                const/4 v0, -0x1
                return v0
            """)
            // The clipboard above, the key's own face below, the way the microphone sits above the comma.
            addMethod("mtndaleHinted", listOf(any), any, 9, """
                const-class v0, $state
                invoke-virtual {v0}, Ljava/lang/Class;->getEnumConstants()[Ljava/lang/Object;
                move-result-object v0
                const/4 v1, 0x1
                aget-object v2, v0, v1
                check-cast v2, $state
                new-instance v0, $iconType
                const/16 v1, 0x16
                const/high16 v3, 0x3f800000
                const/4 v4, 0x1
                const/4 v5, 0x0
                const/4 v6, 0x0
                const/4 v7, 0x0
                new-array v7, v7, [I
                const/4 v8, 0x0
                invoke-direct/range {v0 .. v8}, ${made(iconType, iconMaker.types())}
                move-object v1, v0
                new-instance v0, $stacked
                check-cast p1, $part
                move-object v2, p1
                const v3, 0x3f266666
                const/4 v4, 0x1
                sget-object v5, ${ref(smiley.definingClass, smiley.name)}
                check-cast v5, $placement
                const/4 v6, 0x0
                invoke-direct/range {v0 .. v6}, ${made(stacked, stack.types())}
                return-object v0
            """)
            addMethod("mtndaleHoldFactory", listOf(any), any, 1, """
                instance-of v0, p1, ${holdDelegate.definingClass}
                if-eqz v0, :other
                check-cast p1, ${holdDelegate.definingClass}
                iget v0, p1, $heldCase
                if-nez v0, :other
                iget-object v0, p1, $heldFactory
                return-object v0
                :other
                const/4 v0, 0x0
                return-object v0
            """)
            addMethod("mtndaleHoldState", listOf(any), any, 1, """
                check-cast p1, ${holdDelegate.definingClass}
                iget-object v0, p1, ${ref(holdDelegate.definingClass, stateRead.name)}
                return-object v0
            """)
            addMethod("mtndaleFactoryKeyboard", listOf(any), any, 1, """
                check-cast p1, $factoryType
                iget-object v0, p1, ${ref(factoryType, only(factoryType, keyboardService))}
                return-object v0
            """)
            fun type(name: String, type: String) = addMethod(name, emptyList(), "Ljava/lang/Class;", 1, """
                const-class v0, $type
                return-object v0
            """)
            type("mtndaleActorType", actor)
            type("mtndaleConditionType", condition)
            // Holding the mic first lets go of the key's pressed state, then acts. The emoji key does the same.
            addMethod("mtndaleRegisterHold", listOf(any, any, any, any, string, any), "V", 3, """
                check-cast p1, $factoryType
                check-cast p2, $builderType
                check-cast p3, $condition
                check-cast p4, $pressState
                check-cast p6, $actor
                new-instance v0, ${release.definingClass}
                const/4 v1, 0x0
                invoke-direct {v0, v1, p4}, ${made(release.definingClass, listOf("I", pressState))}
                const/4 v1, 0x2
                new-array v1, v1, [$actor
                const/4 v2, 0x0
                aput-object v0, v1, v2
                const/4 v2, 0x1
                aput-object p6, v1, v2
                ${invoke(factoryType)} {p1, p2, p3, p5, v1}, ${call(factoryType, register.name, register.parameterTypes.map(CharSequence::toString))}
                return-void
            """)
        }
        // Prompt 1 asks to add screenshots to the clipboard. It comes back after "Later", so it becomes
        // prompt 0, which is no prompt, before anything reads it.
        val prompt = StockClipboardPrompt.method
        val read = prompt.implementation!!.instructions.withIndex().single { (_, insn) ->
            (insn as? ReferenceInstruction)?.reference.let { it is MethodReference && it.name == "ordinal" }
        }
        val type = (read.value as Instruction35c).registerC
        prompt.addInstructions(read.index, """
            invoke-static {v$type}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->withoutScreenshotPrompt(Ljava/lang/Enum;)Ljava/lang/Enum;
            move-result-object v$type
            check-cast v$type, ${prompt.returnType}
        """.trimIndent())

        // Back leaves an open panel for the keyboard. Both halves of the press are taken.
        for ((method, call) in listOf(
            StockKeyDown.method to "invoke-static {p1, p2}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->backKeyDown(ILandroid/view/KeyEvent;)Z",
            StockKeyUp.method to "invoke-static {p1}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->backKeyUp(I)Z",
        )) {
            check(method.implementation!!.registerCount > 3) {
                "Clipboard shortcuts: the app's code is not as expected (method.implementation!!.registerCount > 3)"
            }
            method.addInstructionsWithLabels(
                0,
                """
                    $call
                    move-result v0
                    if-eqz v0, :stock
                    return v0
                """.trimIndent(),
                ExternalLabel("stock", method.getInstruction(0)),
            )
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
