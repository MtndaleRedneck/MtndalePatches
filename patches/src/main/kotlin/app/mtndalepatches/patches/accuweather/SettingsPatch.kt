package app.mtndalepatches.patches.accuweather

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.BytecodePatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.mtndalepatches.patches.common.crashProvider
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.w3c.dom.Element

private const val MENU = "Lapp/mtndalepatches/extension/accuweather/Menu;"

private var cog = 0L

private val screens = resourcePatch {
    execute {
        cog = resourceIds[ResourceType.DRAWABLE, "ic_settings_cog"]
        document("AndroidManifest.xml").use { document ->
            val android = "http://schemas.android.com/apk/res/android"
            val app = document.getElementsByTagName("application").item(0) as Element
            for ((name, label) in listOf("PatchSettings" to "Mtndale Patches", "SettingsBackup" to "Import / export settings")) {
                app.appendChild(document.createElement("activity").apply {
                    setAttributeNS(android, "android:name", "app.mtndalepatches.extension.accuweather.$name")
                    setAttributeNS(android, "android:exported", "false")
                    setAttributeNS(android, "android:label", label)
                    setAttributeNS(android, "android:theme", "@android:style/Theme.Material.NoActionBar")
                })
            }
            val queries = document.documentElement.getElementsByTagName("queries").item(0) as? Element
                ?: document.createElement("queries").also { document.documentElement.insertBefore(it, app) }
            queries.appendChild(document.createElement("package").apply {
                setAttributeNS(android, "android:name", "app.morphe.manager")
            })
        }
    }
}

/*
 * Settings is usually one of the app's web pages. This puts our row first there, as a copy of the Units row
 * that opens mtndale://patches, which the page client turns into our screen.
 */
private val ROW_SCRIPT = """
(function () {
  if (window.__mtndaleRow || !/(^|[.])accuweather[.]com${'$'}/.test(location.hostname)) return;
  window.__mtndaleRow = true;
  var gear = 'M19.4 13a7.6 7.6 0 0 0 0-2l2.1-1.6-2-3.4-2.5 1a7.5 7.5 0 0 0-1.7-1L15 3.3h-4l-.4 2.7a7.5 7.5 0 0 0-1.7 1l-2.5-1-2 3.4L6.500 11a7.6 7.6 0 0 0 0 2l-2.100 1.600 2 3.400 2.500-1a7.500 7.500 0 0 0 1.700 1l.4 2.700h4l.4-2.700a7.500 7.500 0 0 0 1.700-1l2.500 1 2-3.400zM13 15.500a3.500 3.500 0 1 1 0-7 3.500 3.500 0 0 1 0 7z';
  function words(e) { return (e.textContent || '').replace(/\s+/g, ' ').trim(); }
  function add() {
    if (!document.body || document.querySelector('[data-mtndale-row]')) return;
    var all = document.body.getElementsByTagName('*');
    var title = null;
    for (var i = 0; i < all.length; i++) {
      if (!all[i].firstElementChild && words(all[i]) === 'Units') { title = all[i]; break; }
    }
    // The row is the largest block around the title that does not reach the next row.
    var row = title;
    while (row && row.parentElement && words(row.parentElement).indexOf('Display Mode') < 0) row = row.parentElement;
    if (!row || !row.parentElement) return;
    var copy = row.cloneNode(true);
    copy.setAttribute('data-mtndale-row', '');
    var walker = document.createTreeWalker(copy, NodeFilter.SHOW_TEXT);
    var node;
    while ((node = walker.nextNode())) {
      var text = node.nodeValue.trim();
      if (text) node.nodeValue = text === 'Units' ? 'Mtndale Patches' : '';
    }
    var links = [copy].concat([].slice.call(copy.querySelectorAll('[href]')));
    for (var j = 0; j < links.length; j++) links[j].removeAttribute('href');
    var icon = copy.querySelector('svg,img');
    if (icon) {
      var svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      for (var a = 0; a < icon.attributes.length; a++) {
        if (['class', 'style', 'width', 'height'].indexOf(icon.attributes[a].name) >= 0) {
          svg.setAttribute(icon.attributes[a].name, icon.attributes[a].value);
        }
      }
      var shown = row.querySelector('svg,img').getBoundingClientRect();
      svg.setAttribute('width', shown.width || 20);
      svg.setAttribute('height', shown.height || 20);
      svg.setAttribute('viewBox', '0 0 24 24');
      var path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
      path.setAttribute('fill', 'currentColor');
      path.setAttribute('fill-rule', 'evenodd');
      path.setAttribute('d', gear);
      svg.appendChild(path);
      icon.parentNode.replaceChild(svg, icon);
    }
    copy.addEventListener('click', function (event) {
      event.preventDefault();
      event.stopPropagation();
      location.href = 'mtndale://patches';
    }, true);
    row.parentElement.insertBefore(copy, row);
  }
  var queued = false;
  new MutationObserver(function () {
    if (queued) return;
    queued = true;
    setTimeout(function () { queued = false; add(); }, 100);
  }).observe(document.documentElement, { childList: true, subtree: true });
  add();
})();
"""

/** Builds the native Settings screen's rows, which some accounts get instead of the web page. */
private object SettingsRows : Fingerprint(
    name = "invokeSuspend",
    filters = listOf(
        resourceLiteral(ResourceType.STRING, "settings_list_general_header"),
        resourceLiteral(ResourceType.STRING, "settings_manage_notifications"),
    ),
)

@Suppress("unused")
val accuWeatherPatchSettings: BytecodePatch = bytecodePatch(
    name = "Mtndale Patches",
    description = "Adds the Mtndale Patches screen to AccuWeather settings. Required.",
    default = true,
) {
    compatibleWith(ACCUWEATHER)
    dependsOn(screens, crashProvider, accuWeatherRuntime)

    execute {
        val match = SettingsRows.only("settings row builder")
        val owner = match.classDef
        val builder = match.method
        val code = builder.implementation!!.instructions.toList()
        fun Instruction.method() = (this as? ReferenceInstruction)?.reference as? MethodReference

        // A row is (icon, title, note, flag, where it goes).
        val made = code.indices.first { index ->
            val call = code[index].method()
            call?.name == "<init>" && call.parameterTypes.size == 5 &&
                call.parameterTypes.map(CharSequence::toString).let { it[0] == "I" && it[1] == it[2] && it[3] == "Z" }
        }
        val create = code[made].method()!!
        val row = create.definingClass
        val types = create.parameterTypes.map(CharSequence::toString)
        val text = types[1]
        val place = types[4]
        val goes = code.mapNotNull { if (it.opcode == Opcode.SGET_OBJECT) (it as ReferenceInstruction).reference as FieldReference else null }
            .first { classDefByOrNull(it.type)?.superclass == place }

        // The kind of title text that holds plain words.
        val words = mutableListOf<String>()
        classDefForEach { found ->
            if (text in found.interfaces && found.methods.any {
                    it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;")
                }
            ) {
                words += found.type
            }
        }
        val plain = words.singleOrNull() ?: throw PatchException("Expected one plain title text, found ${words.size}")

        owner.addMethod(
            name = "mtndaleRow",
            returnType = "V",
            parameters = listOf("Ljava/util/List;"),
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            smali = """
                new-instance v0, $plain
                const-string v1, "Mtndale Patches"
                invoke-direct {v0, v1}, $plain-><init>(Ljava/lang/String;)V
                new-instance v1, $row
                const v2, $cog
                move-object v3, v0
                const/4 v4, 0x0
                const/4 v5, 0x0
                sget-object v6, ${goes.definingClass}->${goes.name}:${goes.type}
                invoke-direct/range {v1 .. v6}, $row-><init>(I${text}${text}Z$place)V
                invoke-static {v1}, $MENU->added(Ljava/lang/Object;)V
                invoke-interface {p0, v1}, Ljava/util/List;->add(Ljava/lang/Object;)Z
                return-void
            """,
        )

        // First row under the first heading. A row ahead of every heading is not drawn.
        val heading = code.indices.firstOrNull { index ->
            val call = code[index].method()
            code[index].opcode == Opcode.INVOKE_VIRTUAL && call?.name == "add" && call.returnType == "Z"
        } ?: throw PatchException("The settings list is not filled as expected")
        val list = (code[heading] as Instruction35c).registerC
        builder.addInstructions(heading + 1, "invoke-static/range { v$list .. v$list }, ${owner.type}->mtndaleRow(Ljava/util/List;)V")

        // The web page's row.
        val client = PageClient.only("page client").classDef
        client.injectScript(ROW_SCRIPT)
        val load = client.methods.single {
            it.name == "shouldOverrideUrlLoading" &&
                it.parameterTypes.map(CharSequence::toString) ==
                listOf("Landroid/webkit/WebView;", "Landroid/webkit/WebResourceRequest;")
        }
        load.requireLocals(1)
        load.addInstructionsWithLabels(
            0,
            """
                invoke-static/range { p1 .. p2 }, $MENU->page(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Z
                move-result v0
                if-eqz v0, :site
                const/4 v0, 0x1
                return v0
            """,
            ExternalLabel("site", load.getInstruction(0)),
        )

        // The tap: the screen hands the row's destination to its opener. Ours opens our screen instead.
        var hooked = 0
        // The patcher's index knows which methods read this field, so only those are looked at.
        Fingerprint(filters = listOf(fieldAccess(definingClass = row, type = place, opcode = Opcode.IGET_OBJECT)))
            .matchAllOrNull().orEmpty().map { it.originalClassDef to it.originalMethod }.distinct()
            .forEach methods@{ (classDef, found) ->
                val body = found.implementation?.instructions?.toList() ?: return@methods
                val taps = body.indices.filter { index ->
                    val field = (body[index] as? ReferenceInstruction)?.reference as? FieldReference
                    body[index].opcode == Opcode.IGET_OBJECT && field?.definingClass == row && field.type == place &&
                        body.getOrNull(index + 1)?.opcode == Opcode.INVOKE_INTERFACE
                }
                if (taps.isEmpty()) return@methods
                val method = mutableClassDefBy(classDef.type).methods.single {
                    it.name == found.name && it.returnType == found.returnType &&
                        it.parameterTypes.map(CharSequence::toString) == found.parameterTypes.map(CharSequence::toString)
                }
                taps.asReversed().forEach { index ->
                    // The answer goes in a temporary register: the read below may use one register for both the row
                    // and what it reads, and then writing that register here would lose the row.
                    val item = (body[index] as TwoRegisterInstruction).registerB
                    method.addInstructionsWithLabels(
                        index,
                        """
                            invoke-static/range { v$item .. v$item }, $MENU->open(Ljava/lang/Object;)Z
                            move-result t0
                            if-nez t0, :opened
                        """,
                        ExternalLabel("opened", method.getInstruction(index + 2)),
                    )
                    hooked++
                }
            }
        if (hooked != 1) throw PatchException("Expected one settings tap, found $hooked")
    }
}
