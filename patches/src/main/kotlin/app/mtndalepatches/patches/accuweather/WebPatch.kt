package app.mtndalepatches.patches.accuweather

import app.mtndalepatches.patches.common.featureMarker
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
  var switches = window.__mtndaleSwitches || {};
  function chosen(pairs) { return pairs.filter(function (p) { return switches[p[1]] !== false; }).map(function (p) { return p[0]; }); }
  var tabs = chosen([['uv & sun', 'hide_uv_sun_tab'], ['school', 'hide_school_tab'], ['pets', 'hide_pets_tab']]);
  var rows = chosen([['indoor humidity', 'hide_indoor_humidity'], ['air quality', 'hide_air_quality'],
      ['visibility', 'hide_visibility'], ['cloud ceiling', 'hide_cloud_ceiling']]);
  var news = chosen([['top weather news', 'hide_top_weather_news'], ['trending today', 'hide_trending_today']]);
  function text(e) { return (e.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase(); }
  function hide(e) { e.style.setProperty('display', 'none', 'important'); e.setAttribute('data-mtndale', ''); }
  // Weather alerts always stay: nothing that is, holds or sits inside an alert is ever hidden.
  var alerts = '.alert-banner,[role=alert],[role=alertdialog],a[href*="/weather-warnings/"],.local-summary-card__alerts';
  function guarded(e) { return !!(e.closest(alerts) || e.querySelector(alerts)); }
  function drop(e) { if (!guarded(e)) hide(e); }
  // A measurement such as "6 mi" or "44% (ideal humidity)", or a one word rating. Nothing longer.
  var VALUE = /^([\d.,]+ ?(%|ft|mi|km|m)( \([a-z ]+\))?|excellent|good|fair|moderate|poor|unhealthy|very unhealthy|dangerous|hazardous|unlimited)${'$'}/;
  var MEASURE = /^(([nsew]{1,3} )?-?[\d.,]+ ?(°( ?[fc])?|%|ft|mi|km|m|in|mm|cm|mph|km\/h|mb|hpa)( \([a-z ]+\))?|-?[\d.,]+ \([a-z ]+\))$/;
  function parts(e) {
    return Array.prototype.filter.call(e.childNodes, function (n) { return n.nodeType === 1 || (n.nodeType === 3 && n.nodeValue.trim()); });
  }
  // A label beside a weather measurement: a number with its unit or with a rating, and nothing else.
  function isMeasureRow(e) {
    if (e.nodeType !== 1) return false;
    var two = parts(e);
    return two.length === 2 && two[1].nodeType === 1 && MEASURE.test(text(two[1]));
  }
  // Also leave alone anything under a class, id or label that names an alert or warning, known or not. "has-alert" only says
  // the page has one.
  function inWarning(e) {
    for (; e && e !== document.body; e = e.parentElement) {
      var names = ['class', 'id', 'data-qa', 'aria-label'].map(function (a) { return e.getAttribute(a) || ''; })
          .join(' ').toLowerCase().split(/\s+/);
      if (names.some(function (n) { return /alert|warning/.test(n) && n.indexOf('has-') !== 0; })) return true;
    }
    return false;
  }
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
    // Other pages and sheets write a row with no row class. It counts only when it holds exactly the label and then
    // one element with a measurement or rating, and sits in a list with at least three rows that are labels beside weather measurements.
    var walker = document.createTreeWalker(document.body || document.documentElement, NodeFilter.SHOW_TEXT);
    for (var node = walker.nextNode(); node; node = walker.nextNode()) {
      var name = node.nodeValue.replace(/\s+/g, ' ').trim().toLowerCase();
      if (rows.indexOf(name) < 0) continue;
      var label = parts(node.parentElement).length === 1 ? node.parentElement : node;
      var row = label.parentElement;
      if (!row || row === document.body || node.parentElement.closest('a,button,nav,h1,h2,h3,h4,h5,h6') || inWarning(row)) continue;
      // Rows with their own class were handled above.
      if (row.closest('.current-conditions__row,.detail-item')) continue;
      var pair = parts(row);
      if (pair.length !== 2 || pair[0] !== label || pair[1].nodeType !== 1) continue;
      if (VALUE.test(text(pair[1])) && row.parentElement && parts(row.parentElement).filter(isMeasureRow).length >= 3) drop(row);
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

private val webMarker = featureMarker("app.mtndalepatches.enabled.accuweather.web")

@Suppress("unused")
val accuWeatherWebClutter = bytecodePatch(
    name = "Remove clutter from web pages",
    description = "Hides the UV & Sun, School, and Pets tabs, the Top Weather News and Trending Today cards, and four detail rows " +
        "without touching alerts.",
    default = true,
) {
    compatibleWith(ACCUWEATHER)
    dependsOn(accuWeatherRuntime, accuWeatherPatchSettings, webMarker)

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
                invoke-static {v0}, $OPTIONS->withSwitches(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v0
                const/4 v1, 0x0
                invoke-virtual { p1, v0, v1 }, Landroid/webkit/WebView;->evaluateJavascript(Ljava/lang/String;Landroid/webkit/ValueCallback;)V
            """,
        )
    }
}
