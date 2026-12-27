package app.mtndalepatches.patches.swiftkey

import app.mtndalepatches.patches.common.fillNames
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
            check(root.tagName == "merge")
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
            check(predictions.getAttributeNS(app, "layout_constraintEnd_toStartOf").substringAfter('/') == "end_view_container")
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

private val emojiPanelClipboardSlot = resourcePatch {
    execute {
        // The row with the Emoji and GIF tabs is hub_top_row. The toolbar panel's own top bar is hidden there.
        // Clipboard gets its own square at the right end; the stock button and the tabs end where it begins.
        document("res/layout/hub_view.xml").use { doc ->
            val android = "http://schemas.android.com/apk/res/android"
            val elements = doc.getElementsByTagName("*").let { nodes ->
                (0 until nodes.length).map { nodes.item(it) as Element }
            }
            fun Element.readId() = getAttributeNS(android, "id").substringAfter('/')
            val row = elements.single { it.readId() == "hub_top_row" }
            val button = elements.single { it.readId() == "action_button" }
            val endAttribute = button.attributes.let { attributes ->
                (0 until attributes.length).map { attributes.item(it) }.single { it.localName == "layout_constraintEnd_toEndOf" }
            }
            val app = requireNotNull(endAttribute.namespaceURI)
            val prefix = requireNotNull(endAttribute.prefix)
            val id = "mtndale_panel_clipboard_slot"
            check(button.parentNode === row && elements.none { it.readId() == id })
            val slot = doc.createElement("FrameLayout")
            slot.setAttributeNS(android, "android:id", "@+id/$id")
            slot.setAttributeNS(android, "android:visibility", "gone")
            slot.setAttributeNS(android, "android:layout_width", "0dp")
            slot.setAttributeNS(android, "android:layout_height", "0dp")
            slot.setAttributeNS(app, "$prefix:layout_constraintDimensionRatio", "1:1")
            slot.setAttributeNS(app, "$prefix:layout_constraintTop_toTopOf", "parent")
            slot.setAttributeNS(app, "$prefix:layout_constraintBottom_toBottomOf", "parent")
            slot.setAttributeNS(app, "$prefix:layout_constraintEnd_toEndOf", "parent")
            button.removeAttributeNS(app, "layout_constraintEnd_toEndOf")
            button.setAttributeNS(app, "$prefix:layout_constraintEnd_toStartOf", "@+id/$id")
            row.appendChild(slot)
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
private object CandidateContainerView : Fingerprint(
    name = "<init>",
    filters = listOf(resourceLiteral(ResourceType.LAYOUT, "candidate_container_layout")),
)

/** Lays the bar out again. */
private object StockCandidateContainer : Fingerprint(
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

/** The suggestion bar's button for more results, which colours its icon from the theme. */
private object ExpandButtonTheme : Fingerprint(
    definingClass = "Lcom/touchtype/keyboard/expandedcandidate/ExpandedResultsOverlayOpenButton;",
    name = "onThemeChanged",
)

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
    description = "Opens the clipboard from the suggestion bar, the GIF tab, or by holding the emoji key.",
    default = true,
) {
    compatibleWith(SWIFTKEY)
    dependsOn(dedicatedCandidateClipboardSlot, emojiPanelClipboardSlot, keyboardReceivesBack, installedConfig)
    extendWith("extensions/swiftkey.mpe")

    execute {
        val toolbar = StockToolbar.method
        check(toolbar.parameterTypes.first().toString() == "Lcom/touchtype/KeyboardService;")
        val ctor = toolbar.implementation!!
        val instructions = ctor.instructions
        val toolbarEnd = instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.single().index
        // The two fields that keep the constructor's first two arguments.
        val (service, model) = toolbar.parameterTypes.take(2).map { type ->
            instructions.mapNotNull { (it as? ReferenceInstruction)?.reference as? FieldReference }
                .first { it.definingClass == toolbar.definingClass && it.type == type.toString() }
        }
        check(ctor.registerCount == 31 && toolbar.parameters.size == 29)
        val lastStore = instructions[toolbarEnd - 1] as TwoRegisterInstruction
        check(lastStore.opcode == Opcode.IPUT_OBJECT && lastStore.registerA == 2 && lastStore.registerB == 1)
        // Stock reuses both original argument registers before returning. Reload the initialized
        // fields from p0 into dead registers instead of passing p1/p2 with invalid verifier types.
        toolbar.addInstructions(toolbarEnd, """
            iget-object v0, p0, $service
            iget-object v2, p0, $model
            invoke-static {v0, v2}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->attach(Landroid/inputmethodservice/InputMethodService;Ljava/lang/Object;)V
        """.trimIndent())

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
        check(returns.isNotEmpty())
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
            .first { it.definingClass == syncRow.definingClass }
        check(row.type == "Ljava/lang/Object;")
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

        // The clipboard button vibrates through SwiftKey's own object, so its vibration settings apply.
        val feedback = keyFeedbackConstructor()
        fun Method.types() = parameterTypes.map(CharSequence::toString)
        val buzz = classDefBy(feedback.definingClass).methods.single {
            it.returnType == "V" && it.types() == listOf("Landroid/view/View;")
        }.name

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
        val denied = changeCode.indexOfFirst {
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
        val rowState = overlay.implementation!!.instructions.first {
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
        // The selected tab of that row, and the tab's id, as the panel's own getter reads them.
        val selectedTab = hub.methods.single { it.name == "getSelectedToolbarTab" }
        val tabReads = selectedTab.implementation!!.instructions.mapNotNull { it.field }
        val tabField = tabReads.first { it.definingClass == hub.type && it.type == selectedTab.returnType }.name
        val tabIdField = tabReads.first { it.definingClass == selectedTab.returnType && it.type == "I" }.name

        // The bar's icon colour: theme source, current theme, then three steps down to the colour itself.
        val themed = ExpandButtonTheme.method.implementation!!.instructions.toList()
        val value = themed.indexOfFirst { it.method?.returnType == "Ljava/lang/Integer;" }
        val (styles, barStyle, iconColor) = themed.take(value).mapNotNull { it.field }.takeLast(3)
        check(barStyle.definingClass == styles.type && iconColor.definingClass == barStyle.type &&
            themed[value].method!!.definingClass == iconColor.type)
        val themeSource = themed.first { it.field != null }.field!!.type
        val currentTheme = classDefBy(themeSource).methods.single {
            it.returnType == styles.definingClass && it.types().isEmpty()
        }.name
        val bar = classDefBy(StockCandidateContainer.method.definingClass)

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
        val (pages, letters) = layouts.fields.firstNotNullOf { field ->
            classDefByOrNull(field.type)?.methods?.singleOrNull { it.returnType == layout && it.types().isEmpty() }
                ?.let { field.name to it.name }
        }
        val delegate = classDefBy(KeyboardDelegate.matchAll().map { it.originalMethod.definingClass }.distinct()
            .single { type -> classDefBy(type).fields.any { it.type == switcher.type } })
        // The service reaches the running keyboard through a stand-in that shares its interface.
        val (serviceField, keyboardField) = classDefBy("Lcom/touchtype/KeyboardService;").fields.firstNotNullOf { field ->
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
        val letGo = delegateCode.indexOfFirst {
            it.method?.let { call -> call.name == "<init>" && call.parameterTypes.size == 2 &&
                call.parameterTypes[0].toString() == "I" } == true
        }
        val release = delegateCode[letGo].method!!
        val pressed = (delegateCode[letGo] as Instruction35c).registerE
        val stateRead = delegateCode.take(letGo).last {
            it.opcode == Opcode.IGET_OBJECT && (it as TwoRegisterInstruction).registerA == pressed
        }.field!!

        mutableClassDefBy("$SWIFTKEY_RUNTIME/ClipboardShortcuts;").fillNames(
            mapOf(
                "openName" to open,
                "stateFieldName" to stateField.name,
                "restrictionFieldName" to stateClass.fields.single { it.type == restriction.definingClass }.name,
                "restrictionName" to restriction.name,
                "panelFieldName" to panelField,
                "triggerClassName" to back.types()[0].dotted(),
                "backName" to back.name,
                "richPanelClassName" to RichPanelState.method.definingClass.dotted(),
                "hubClassName" to hub.type.dotted(),
                "hubTabFieldName" to tabField,
                "tabIdFieldName" to tabIdField,
                "routerFieldName" to router.name,
                "rowFieldName" to classDefBy(router.type).fields.single { it.type == overlayType }.name,
                "rowStateFieldName" to rowState,
                "dismissName" to dismiss,
                "buzzName" to buzz,
                "iconClassName" to iconType.dotted(),
                "iconIdFieldName" to iconClass.fields.single { it.type == "I" }.name,
                "partClassName" to part.dotted(),
                "keyStateClassName" to iconMaker.types()[1].dotted(),
                "alignmentClassName" to iconMaker.types()[7].dotted(),
                "placementClassName" to placement.dotted(),
                "smileyPlacementClassName" to smiley.definingClass.dotted(),
                "smileyPlacementFieldName" to smiley.name,
                "stackedClassName" to stacked.dotted(),
                "delegateClassName" to holdDelegate.definingClass.dotted(),
                "delegateCaseFieldName" to delegateClass.fields.single { it.type == "I" }.name,
                "delegateFactoryFieldName" to delegateClass.fields.single { it.type == factoryType }.name,
                "delegateStateFieldName" to stateRead.name,
                "factoryKeyboardFieldName" to
                    classDefBy(factoryType).fields.single { it.type == "Lcom/touchtype/KeyboardService;" }.name,
                "actorClassName" to register.parameterTypes[3].toString().removePrefix("[").dotted(),
                "conditionClassName" to register.parameterTypes[1].toString().dotted(),
                "releaseClassName" to release.definingClass.dotted(),
                "pressStateClassName" to release.parameterTypes[1].toString().dotted(),
                "registerName" to register.name,
                "delegateFieldName" to serviceField,
                "keyboardFieldName" to keyboardField,
                "switcherFieldName" to delegate.fields.single { it.type == switcher.type }.name,
                "switcherStateFieldName" to switcherState.name,
                "layoutsFieldName" to layoutsField,
                "layoutFieldName" to current,
                "layoutTypeFieldName" to layoutType,
                "pagesFieldName" to pages,
                "lettersName" to letters,
                "breadcrumbClassName" to breadcrumb.dotted(),
                "layoutClassName" to layout.dotted(),
                "switchName" to switch.name,
                "themeSourceFieldName" to bar.fields.single { it.type == themeSource }.name,
                "currentThemeName" to currentTheme,
                "themeStylesFieldName" to styles.name,
                "barStyleFieldName" to barStyle.name,
                "iconColorFieldName" to iconColor.name,
                "colorValueName" to themed[value].method!!.name,
            ),
        )
        val built = feedback.implementation!!.instructions.withIndex().single { it.value.opcode == Opcode.RETURN_VOID }
        feedback.addInstructions(built.index, """
            iget-object v0, p0, ${keyFeedbackContext(feedback)}
            invoke-static {p0, v0}, $SWIFTKEY_RUNTIME/ClipboardShortcuts;->keyFeedbackCreated(Ljava/lang/Object;Landroid/content/Context;)V
        """.trimIndent())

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
            check(method.implementation!!.registerCount > 3)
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
