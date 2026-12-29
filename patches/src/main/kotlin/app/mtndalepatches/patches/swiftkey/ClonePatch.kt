package app.mtndalepatches.patches.swiftkey

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.stringOption
import app.fakh.patches.shared.methodsWith
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.w3c.dom.Element

private const val STOCK = "com.touchtype.swiftkey"
private const val ANDROID = "http://schemas.android.com/apk/res/android"

private const val WARNING = "A clone cannot sign in to a Microsoft or Google account. The only way to sign in is " +
    "to delete the original SwiftKey and patch without Clone."

@Suppress("unused")
val swiftKeyClone = patch(
    name = "Clone",
    description = "Installs as a second copy next to the original. Cannot sign in to a Microsoft or Google account. " +
        "The only way to sign in is to delete the original SwiftKey and patch without Clone.",
    default = false,
) {
    compatibleWith(SWIFTKEY)

    val suffix by stringOption(
        key = "cloneId",
        default = "clone",
        title = "Clone ID",
        description = "Leave as is for one clone. For another copy, use a new ID such as clone2. $WARNING",
        required = true,
    ) { it != null && it.matches(Regex("[a-z][a-z0-9_]*")) }
    val label by stringOption(
        key = "cloneName",
        default = "SwiftKey Clone",
        title = "App name",
        description = "The name shown in the app list and the keyboard picker.",
        required = true,
    ) { !it.isNullOrBlank() }

    dependsOn(
        resourcePatch {
            execute {
                val clone = "$STOCK.${suffix!!}"
                fun rename(element: Element, attribute: String) {
                    val value = element.getAttributeNS(ANDROID, attribute)
                    if (value == STOCK || value.startsWith("$STOCK.") || value.startsWith("$STOCK-")) {
                        element.setAttributeNS(ANDROID, "android:$attribute", clone + value.removePrefix(STOCK))
                    }
                }
                document("AndroidManifest.xml").use { document ->
                    document.documentElement.setAttribute("package", clone)
                    fun all(tag: String) = document.getElementsByTagName(tag).let { list ->
                        (0 until list.length).map { list.item(it) as Element }
                    }
                    // Android refuses to install two apps that claim the same provider or permission.
                    all("provider").forEach { rename(it, "authorities") }
                    all("permission").forEach { rename(it, "name") }
                    all("uses-permission").forEach { rename(it, "name") }
                    // The clone must not catch the original's sign-in links.
                    all("data").forEach { rename(it, "scheme") }
                    all("application").single().setAttributeNS(ANDROID, "android:label", label!!)
                    all("service")
                        .single { it.getAttributeNS(ANDROID, "name") == "com.touchtype.KeyboardService" }
                        .setAttributeNS(ANDROID, "android:label", label!!)
                }
                // SwiftKey builds its own file provider's address from this string, for sharing GIFs and stickers.
                document("res/values/strings.xml").use { document ->
                    val strings = document.getElementsByTagName("string")
                    (0 until strings.length).map { strings.item(it) as Element }
                        .single { it.getAttribute("name") == "application_id" }
                        .textContent = clone
                }
            }
        },
    )

    execute {
        val clone = "$STOCK.${suffix!!}"
        // SwiftKey compares its own package name as text: its main process, its keyboard id and its own screens.
        // Longer names such as com.touchtype.swiftkey.cesar belong to other apps and stay.
        fun own(text: String) = text == STOCK || text.startsWith("$STOCK/") || text.startsWith("$STOCK:")
        var replaced = 0
        methodsWith(string(STOCK, StringComparisonType.STARTS_WITH)).forEach { (classDef, found) ->
            val method = mutableClassDefBy(classDef.type).methods.single {
                it.name == found.name && it.returnType == found.returnType &&
                    it.parameterTypes.map(CharSequence::toString) == found.parameterTypes.map(CharSequence::toString)
            }
            method.implementation!!.instructions.withIndex().toList().forEach { (index, instruction) ->
                if (instruction.opcode != Opcode.CONST_STRING && instruction.opcode != Opcode.CONST_STRING_JUMBO) return@forEach
                val text = ((instruction as ReferenceInstruction).reference as StringReference).string
                if (!own(text)) return@forEach
                val register = (instruction as OneRegisterInstruction).registerA
                method.replaceInstruction(index, "const-string v$register, \"${clone + text.removePrefix(STOCK)}\"")
                replaced++
            }
        }
        check(replaced > 0) { "SwiftKey: its own package name not found" }
    }
}
