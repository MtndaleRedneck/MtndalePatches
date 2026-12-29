package app.mtndalepatches.patches.accuweather

import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral

/** The app's own "Upgrade to Premium+" box for the persistent notification. */
private object NotificationUpsell : Fingerprint(
    returnType = "V",
    filters = listOf(resourceLiteral(ResourceType.STRING, "persistent_notification_upsell_dialog_description")),
)

/**
 * Hides the offers to buy Premium on the app's web pages. It only removes the offers themselves: nothing that is
 * locked behind them is opened.
 */
private val PREMIUM_SCRIPT = """
(function () {
  if (window.__mtndalePremium || !/(^|\.)accuweather\.com${'$'}/.test(location.hostname)) return;
  if ((window.__mtndaleSwitches || {}).hide_premium === false) return;
  window.__mtndalePremium = true;
  // The purchase pages themselves are left as they are, so they are never a blank screen.
  if (/\/(account\/upsell|g-account\/offerings)/.test(location.pathname)) return;
  // Weather alerts always stay: nothing that is, holds or sits inside an alert is ever hidden.
  var alerts = '.alert-banner,[role=alert],[role=alertdialog],a[href*="/weather-warnings/"],.local-summary-card__alerts';
  var keep = ':not(:is(' + alerts + ')):not(:is(' + alerts + ') *):not(:has(' + alerts + '))';
  // Only offers to buy. Sign-in links and the footer stay, so people who already pay can still get in.
  var offers = ['.header-upsell', 'a.upsell-ad', '.tabbed-content-upsell', 'a.upsell-button',
      'a[href*="/g-account/offerings"]', 'a[href*="/account/upsell"]', 'button.aw-ads-pill'];
  var style = document.createElement('style');
  // One rule each: a selector an older web view does not know must not undo the others.
  document.documentElement.appendChild(style);
  offers.forEach(function (offer) {
    try { style.sheet.insertRule(offer + keep + '{display:none!important}', style.sheet.cssRules.length); } catch (e) {}
  });
  // The app's side menu has its Premium box and family plan link under classes other things share, so those are
  // told apart by name. The menu is drawn again as it changes, so what stops naming Premium+ is shown again.
  function menu() {
    queued = false;
    var items = document.querySelectorAll('.flyout-menu .feedback-cta,.flyout-menu .external-link');
    for (var i = 0; i < items.length; i++) {
      var item = items[i];
      var words = item.textContent;
      // "Manage Premium+" is for people who already pay, and anything that is or holds an alert stays.
      var offer = words.indexOf('Premium+') >= 0 && !/manage/i.test(words) &&
          !item.closest(alerts) && !item.querySelector(alerts);
      var was = item.getAttribute('data-mtndale-offer');
      if (offer) {
        // Kept once, but hidden on every pass: a redraw can keep the mark and undo the hiding.
        if (was === null) {
          var shown = [item.style.getPropertyValue('display'), item.style.getPropertyPriority('display')];
          item.setAttribute('data-mtndale-offer', JSON.stringify(shown));
        }
        item.style.setProperty('display', 'none', 'important');
      } else if (was !== null) {
        var before = JSON.parse(was);
        item.style.setProperty('display', before[0], before[1]);
        item.removeAttribute('data-mtndale-offer');
      }
    }
  }
  var queued = false;
  new MutationObserver(function () {
    if (queued) return;
    queued = true;
    setTimeout(menu, 50);
  }).observe(document.documentElement, { childList: true, subtree: true, characterData: true });
  menu();
})();
"""

private val webPremium = bytecodePatch {
    execute {
        PageClient.only("page client").classDef.injectScript(PREMIUM_SCRIPT)
    }
}

private val premiumMarker = featureMarker("app.mtndalepatches.enabled.accuweather.premium")

@Suppress("unused")
val accuWeatherHidePremium = bytecodePatch(
    name = "Hide Premium prompts",
    description = "Hides Premium+ upgrade buttons and offers. Paid features stay locked.",
    default = true,
) {
    compatibleWith(ACCUWEATHER)
    dependsOn(webPremium, accuWeatherRuntime, accuWeatherPatchSettings, premiumMarker)

    execute {
        NotificationUpsell.only("persistent notification upgrade box").method.unlessOff("hidePremium", "return-void")
    }
}
