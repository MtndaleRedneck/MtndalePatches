/*
 * The hook points follow the AccuWeather patches of KnownnPatches (ad gate, analytics, crash reports) and
 * JoFSlash (Firebase switches), both GPL-3.0.
 */
package app.mtndalepatches.patches.accuweather

import app.mtndalepatches.patches.common.featureMarker
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.addMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.w3c.dom.Element

/**
 * Answers whether to show ads before the app open and full screen ads load: true only when the user's set of
 * subscriptions is exactly the free one. It has no strings, so it is known by that shape.
 */
private object ShowAds : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("L"),
    filters = listOf(
        methodCall(definingClass = "Ljava/util/Set;", name = "size"),
        methodCall(definingClass = "Ljava/util/Set;", name = "contains"),
        methodCall(definingClass = "Ljava/lang/Boolean;", name = "valueOf"),
    ),
)

private object AnalyticsClass : Fingerprint(strings = listOf("setup - Firebase Analytics Startup Started"))

private object AnalyticsEvent : Fingerprint(
    classFingerprint = AnalyticsClass,
    returnType = "V",
    parameters = listOf("L", "Landroid/content/Context;"),
)

private object AnalyticsUserProperty : Fingerprint(
    classFingerprint = AnalyticsClass,
    returnType = "Z",
    parameters = listOf("L", "Ljava/lang/String;"),
)

private object CrashClass : Fingerprint(strings = listOf("FirebaseCrashlytics component is not present."))

private object CrashNonFatal : Fingerprint(
    classFingerprint = CrashClass,
    returnType = "V",
    parameters = listOf("Ljava/lang/Throwable;"),
)

/** The app's own full screen ad loader. */
private object InterstitialLoad : Fingerprint(
    returnType = "V",
    strings = listOf("Loading interstitial ad with adUnitId: "),
)

/** The app's own app open ad loader. */
private object AppOpenLoad : Fingerprint(
    returnType = "Ljava/lang/Object;",
    strings = listOf("Loading ad: ", "No location code available, skipping app open ad"),
)

/** Ad servers the app's web pages load banners and video ads from. */
private val AD_HOSTS = listOf(
    "doubleclick.net", "googlesyndication.com", "googletagservices.com", "amazon-adsystem.com", "adsafeprotected.com",
)

/** Closes up the empty ad slots, their "Ad" labels and "Remove Ads" buttons. */
private val SLOT_SCRIPT = """
(function () {
  if (window.__mtndaleAds || !/(^|\.)accuweather\.com${'$'}/.test(location.hostname)) return;
  if ((window.__mtndaleSwitches || {}).remove_ads === false) return;
  window.__mtndaleAds = true;
  // Weather alerts always stay: nothing that is, holds or sits inside an alert is ever hidden.
  var alerts = '.alert-banner,[role=alert],[role=alertdialog],a[href*="/weather-warnings/"],.local-summary-card__alerts';
  var keep = ':not(:is(' + alerts + ')):not(:is(' + alerts + ') *):not(:has(' + alerts + '))';
  var slots = ['.glacier-ad', '[id^="div-gpt-ad"]', '[id^="google_ads"]', '#aw-adhesion-inject', 'div.ad'];
  var style = document.createElement('style');
  style.textContent = slots.map(function (slot) { return slot + keep; }).join(',') + '{display:none!important}' +
      '.ad' + keep + '::before,.ad' + keep + '::after{content:none!important;display:none!important}';
  document.documentElement.appendChild(style);
  function guarded(e) { return !!(e.closest(alerts) || e.querySelector(alerts)); }
  function text(e) { return (e.textContent || '').trim().toLowerCase(); }
  function sweep() {
    var hidden = document.querySelectorAll('[data-mtndale-ads]');
    for (var h = 0; h < hidden.length; h++) {
      if (!guarded(hidden[h])) continue;
      hidden[h].style.removeProperty('display');
      hidden[h].removeAttribute('data-mtndale-ads');
    }
    // "Remove Ads" buttons: the button itself, never a box around it.
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    for (var node = walker.nextNode(); node; node = walker.nextNode()) {
      if (node.nodeValue.trim().toLowerCase() !== 'remove ads') continue;
      var button = node.parentElement.closest('a,button');
      if (!button || text(button) !== 'remove ads') button = node.parentElement;
      if (text(button) !== 'remove ads' || guarded(button)) continue;
      button.style.setProperty('display', 'none', 'important');
      button.setAttribute('data-mtndale-ads', '');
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

/** Answers every request to an ad server with nothing. */
private val webAds = bytecodePatch {
    execute {
        val client = PageClient.only("page client").classDef
        if (client.methods.any { it.name == "shouldInterceptRequest" }) {
            throw PatchException("The page client already filters requests")
        }
        val checks = AD_HOSTS.joinToString("\n") {
            """
                const-string v1, "$it"
                invoke-virtual {v0, v1}, Ljava/lang/String;->endsWith(Ljava/lang/String;)Z
                move-result v1
                if-nez v1, :block
            """
        }
        client.addMethod(
            name = "shouldInterceptRequest",
            returnType = "Landroid/webkit/WebResourceResponse;",
            parameters = listOf("Landroid/webkit/WebView;", "Landroid/webkit/WebResourceRequest;"),
            accessFlags = listOf(AccessFlags.PUBLIC),
            smali = """
                invoke-static {}, $OPTIONS->removeAds()Z
                move-result v0
                if-eqz v0, :pass
                invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->getUrl()Landroid/net/Uri;
                move-result-object v0
                invoke-virtual {v0}, Landroid/net/Uri;->getHost()Ljava/lang/String;
                move-result-object v0
                if-eqz v0, :pass
                $checks
                :pass
                const/4 v0, 0x0
                return-object v0
                :block
                new-instance v0, Landroid/webkit/WebResourceResponse;
                const-string v1, "text/plain"
                const-string v2, "utf-8"
                const/4 v3, 0x0
                new-array v3, v3, [B
                new-instance p1, Ljava/io/ByteArrayInputStream;
                invoke-direct {p1, v3}, Ljava/io/ByteArrayInputStream;-><init>([B)V
                invoke-direct {v0, v1, v2, p1}, Landroid/webkit/WebResourceResponse;-><init>(Ljava/lang/String;Ljava/lang/String;Ljava/io/InputStream;)V
                return-object v0
            """,
        )
        client.injectScript(SLOT_SCRIPT)
    }
}

/** The measurement library's own "analytics is deactivated" question. */
private object AnalyticsDeactivated : Fingerprint(
    returnType = "Z",
    parameters = emptyList(),
    strings = listOf("firebase_analytics_collection_deactivated"),
)

/** Crashlytics' own "may I send by myself" holder, known by what it logs. */
private object CrashCollection : Fingerprint(strings = listOf("Crashlytics automatic data collection "))

private val adsMarker = featureMarker("app.mtndalepatches.enabled.accuweather.ads")

@Suppress("unused")
val accuWeatherNoAds = bytecodePatch(
    name = "Remove ads",
    description = "Stops AccuWeather's ads from loading. Paid features stay as they are.",
    default = true,
) {
    compatibleWith(ACCUWEATHER)
    dependsOn(webAds, accuWeatherRuntime, accuWeatherPatchSettings, adsMarker)

    execute {
        // The one match that asks about the free tier.
        val gates = ShowAds.matchAll().filter { match ->
            match.originalMethod.implementation!!.instructions.any { instruction ->
                val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
                field != null && field.type == field.definingClass && classDefByOrNull(field.definingClass)
                    ?.methods?.any { method ->
                        method.name == "<clinit>" &&
                            method.implementation!!.instructions.any {
                                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "FREE"
                            }
                    } == true
            }
        }
        if (gates.size != 1) throw PatchException("Expected one show ads check, found ${gates.size}")
        gates.single().method.unlessOff(
            "removeAds",
            """
                sget-object v0, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
                return-object v0
            """,
        )

        // The only two places the app itself asks the ads SDK for an ad.
        InterstitialLoad.only("interstitial ad loader").method.unlessOff("removeAds", "return-void")
        AppOpenLoad.only("app open ad loader").method.unlessOff(
            "removeAds",
            """
                const/4 v0, 0x0
                return-object v0
            """,
        )
    }
}

private val trackingMarker = featureMarker("app.mtndalepatches.enabled.accuweather.tracking")

@Suppress("unused")
val accuWeatherNoTracking = bytecodePatch(
    name = "Turn off tracking",
    description = "Turns off Firebase analytics and crash reports. Your privacy choices screen stays.",
    default = true,
) {
    compatibleWith(ACCUWEATHER)
    dependsOn(accuWeatherRuntime, accuWeatherPatchSettings, trackingMarker)

    execute {
        AnalyticsEvent.only("analytics event method").method.unlessOff("analyticsOff", "return-void")
        AnalyticsUserProperty.only("analytics property method").method.unlessOff("analyticsOff", "const/4 v0, 0x0\nreturn v0")
        AnalyticsDeactivated.only("analytics deactivated check").method.unlessOff("analyticsOff", "const/4 v0, 0x1\nreturn v0")
        CrashNonFatal.only("crash report method").method.unlessOff("crashReportingOff", "return-void")
        val collection = CrashCollection.only("crash collection holder").classDef.methods.single {
            it.returnType == "Z" && it.parameterTypes.isEmpty()
        }
        collection.unlessOff("crashReportingOff", "const/4 v0, 0x0\nreturn v0")
    }
}
