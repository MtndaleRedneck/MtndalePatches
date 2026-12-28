package app.mtndalepatches.patches.accuweather

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass

/** The web view client of the app's pages, known by its sign out messages. */
internal object PageClient : Fingerprint(
    strings = listOf("Completed Auth0 web logout URL", "Rejected Auth0 web logout returnTo URL"),
)

/** Hides the unwanted tabs, news card and rows on the pages that are still web pages. */
private val HIDE_SCRIPT = """
(function () {
  if (window.__mtndale || !/(^|\.)accuweather\.com${'$'}/.test(location.hostname)) return;
  window.__mtndale = true;
  var tabs = ['uv & sun', 'school', 'pets'];
  var rows = ['indoor humidity', 'air quality', 'visibility', 'cloud ceiling'];
  var news = ['top weather news', 'trending today'];
  function text(e) { return (e.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase(); }
  function hide(e) { e.style.setProperty('display', 'none', 'important'); e.setAttribute('data-mtndale', ''); }
  // Weather alerts always stay: nothing that is, holds or sits inside an alert is ever hidden.
  var alerts = '.alert-banner,[role=alert],[role=alertdialog],a[href*="/weather-warnings/"],.local-summary-card__alerts';
  function guarded(e) { return !!(e.closest(alerts) || e.querySelector(alerts)); }
  function drop(e) { if (!guarded(e)) hide(e); }
  function sweep() {
    // An alert can arrive after something was hidden: show that again.
    var hidden = document.querySelectorAll('[data-mtndale]');
    for (var h = 0; h < hidden.length; h++) {
      if (!guarded(hidden[h])) continue;
      hidden[h].style.removeProperty('display');
      hidden[h].removeAttribute('data-mtndale');
    }
    // Detail rows: only the site's own row element, known by its label.
    var items = document.querySelectorAll('.current-conditions__row,.detail-item');
    for (var i = 0; i < items.length; i++) {
      var label = items[i].firstElementChild;
      if (label && rows.indexOf(text(label)) >= 0) drop(items[i]);
    }
    var links = document.querySelectorAll('a,button,[role=tab]');
    for (var j = 0; j < links.length; j++) {
      if (tabs.indexOf(text(links[j])) >= 0 && !links[j].closest('[class*=alert]')) drop(links[j]);
    }
    // The news cards: only the site's own news banner, known by its heading.
    var cards = document.querySelectorAll('.severe-weather-content-banner');
    for (var k = 0; k < cards.length; k++) {
      var heading = cards[k].querySelector('.severe-weather-content-banner__header');
      if (heading && news.indexOf(text(heading)) >= 0) drop(cards[k]);
    }
  }
  var queued = false;
  new MutationObserver(function () {
    if (queued) return;
    queued = true;
    setTimeout(function () { queued = false; sweep(); }, 100);
  }).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'role', 'href'] });
  sweep();
})();
"""

@Suppress("unused")
val accuWeatherWebClutter = bytecodePatch(
    name = "Remove clutter from web pages",
    description = "Hides the UV & Sun, School, and Pets tabs, the Top Weather News and Trending Today cards, and four detail rows " +
        "without touching alerts.",
    default = true,
) {
    compatibleWith(ACCUWEATHER)

    execute {
        PageClient.only("page client").classDef.injectScript(HIDE_SCRIPT)
    }
}

/** Runs [script] on every page the app's own web view shows. */
internal fun MutableClass.injectScript(script: String) {
    val escaped = script.trim().replace("\\", "\\\\").replace("\"", "\\\"").replace("'", "\\'")
        .replace("\n", "\\n")
    for (name in listOf("onPageCommitVisible", "onPageFinished")) {
        val method = methods.single {
            it.name == name && it.returnType == "V" &&
                it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/webkit/WebView;", "Ljava/lang/String;")
        }
        method.requireLocals(2)
        method.addInstructions(
            0,
            """
                const-string v0, "$escaped"
                const/4 v1, 0x0
                invoke-virtual { p1, v0, v1 }, Landroid/webkit/WebView;->evaluateJavascript(Ljava/lang/String;Landroid/webkit/ValueCallback;)V
            """,
        )
    }
}
