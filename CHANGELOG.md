## 1.0.0-dev.48 (2027-01-01)

Added:
- **SwiftKey:** a "Glass keys" patch with six looks: Clear, Frosted, Smoked, Blue, Orange rim, and Theme glow. It starts off. Pick one on the Mtndale Patches page.
- **SwiftKey:** a "Pause button" switch for the voice bar on Android 13 and later. Off until you turn it on.
- **SwiftKey:** a "Hold to talk" switch. Hold the voice bar to speak and let go to stop. Off until you turn it on.
- **SwiftKey:** Parakeet Unified and Parakeet Ultra are two more voice models you can download. Parakeet stays the default.

Changed:
- **SwiftKey / GitHub / AccuWeather:** patching is a little faster.

## 1.0.0-dev.47 (2026-12-31)

Added:
- **SwiftKey:** the clipboard now opens in private and incognito tabs. Turn it off with "Private tabs" under Clipboard shortcuts.
- **SwiftKey / GitHub:** "Crash reports" can now show extra notes. In SwiftKey it says what the last hold on the emoji key saw, without any typed text.

Changed:
- **SwiftKey:** "Hide copy popups" now keeps your copied text on the suggestion bar and hides only the extra cards, such as search, translate, maps, and things found in the text.
- **SwiftKey:** the description under "New voice bar and punctuation" is gone.
- **SwiftKey:** "Password fields" now starts switched on, including for installs where you never touched it. A choice you already made is kept.
- **SwiftKey:** the clipboard shortcuts no longer depend on what kind of box an app or website says it is.
- **SwiftKey:** in password fields, holding the emoji key opens the clipboard even with "Emoji key" switched off, and the key shows the clipboard mark. Turning "Password fields" off still keeps the clipboard out of them.

Fixed:
- **SwiftKey:** voice typing no longer writes the last sentence twice after you tap stop.
- **SwiftKey:** holding the emoji key or tapping the clipboard icon now opens the clipboard in password boxes when "Password fields" is switched on.
- **SwiftKey / GitHub:** the Mtndale Patches settings pages no longer end in extra empty space.

## 1.0.0-dev.46 (2026-12-29)

Added:
- **SwiftKey:** a "Hide copy popups" patch keeps copied items from popping up on the suggestion bar. The clipboard still saves them. It is ticked by default, so untick it to keep quick paste.

Changed:
- **SwiftKey:** voice typing punctuates from the whole of what you said, so pausing to think no longer ends the sentence.
- **SwiftKey:** the voice row has a new pill that moves with your voice, stays flat when you are quiet, says "Writing" after you stop, then turns back into a small mic. It follows your keyboard theme.
- **SwiftKey:** Tidy up says "Nothing changed" when there is nothing to fix.
- **SwiftKey:** a new switch, "New voice bar and punctuation", goes back to the earlier voice typing when off.
- **SwiftKey:** with the new way on, sending a message, or moving to another text box, while still dictating stops the mic. Anything said just after Send is not kept, so tap the mic again.
- **SwiftKey:** typing while it says "Writing" can drop the last words. What is already on screen stays.

Fixed:
- **SwiftKey:** the last words are no longer lost or left unpolished when you tap the mic to stop.

## 1.0.0-dev.45 (2026-12-29)

Fixed:
- **SwiftKey:** finished voice typing sentences drop the extra capitals your saved words could add to ordinary words.
- **SwiftKey:** the Tidy up buttons no longer sit on a white bar in a dark keyboard theme.

## 1.0.0-dev.44 (2026-12-29)

Removed:
- **SwiftKey:** map suggestions no longer show next to the paste suggestion after you copy text.

Fixed:
- **GitHub:** crash reports list every patch switch you have set.
- **SwiftKey / GitHub:** test versions no longer record a false update-check error, and can tell you when a newer release is out. This applies to AccuWeather too.

## 1.0.0-dev.43 (2026-12-29)

Added:
- **SwiftKey / GitHub / AccuWeather:** a tidier Mtndale Patches screen. Morphe Manager and GitHub repo buttons sit side by side, and crash reports can be opened, copied, or posted at any time.
- **SwiftKey / GitHub / AccuWeather:** crash reports are now always on, including for anyone who had turned them off.
- **SwiftKey:** the emoji panel and telemetry blocking have their own patch switches. Check that both are ticked the next time you patch.

Fixed:
- **SwiftKey:** more patches keep working across small SwiftKey updates, including Tidy up, Clipboard shortcuts, and the toolbar.
- **SwiftKey:** voice typing checks the microphone permission before opening the microphone.
- **GitHub:** more patches keep working across GitHub updates, and a haptic feedback patching failure is fixed.
- **AccuWeather:** the Settings row is safer against future app updates.
- **SwiftKey / GitHub / AccuWeather:** clearer patch descriptions and error messages.

## 1.0.0-dev.42 (2026-12-28)

Fixed:
- **AccuWeather:** Hide Premium prompts now also hides the upgrade box and family plan link in the side menu, and the Remove Ads button.

Not tried on a phone:
- **AccuWeather:** everything in this release.

## 1.0.0-dev.41 (2026-12-28)

Fixed:
- **AccuWeather:** the patched app should open faster. Its code is now stored the way the original app stores it, so the app file is bigger.

Not tried on a phone:
- **AccuWeather:** everything in this release. The speed change was timed on a virtual phone, patched from the command line, not from Morphe Manager.

## 1.0.0-dev.40 (2026-12-28)

Added:
- **AccuWeather:** Remove ads also stops the app's "rate us" prompt.
- **AccuWeather:** Turn off tracking also removes the app's permission to read your advertising ID. No switch can turn that back on.
- **AccuWeather:** Turn off analytics also tells analytics not to use the advertising ID or personalize ads.

Fixed:
- **AccuWeather:** Remove ads now blocks only the ad servers on its list, not other sites whose names end the same way.

Not tried on a phone:
- **AccuWeather:** everything in this release.

## 1.0.0-dev.39 (2026-12-28)

Added:
- **AccuWeather:** Hide Premium prompts, with its own switch. It removes Premium+ upgrade buttons and offers. Paid features stay locked.

Removed:
- **AccuWeather:** the Clone patch.

Not tried on a phone:
- **AccuWeather:** Hide Premium prompts.

## 1.0.0-dev.38 (2026-12-28)

Fixed:
- **AccuWeather:** Indoor Humidity, Air Quality, Visibility, and Cloud Ceiling are now hidden in the hourly details too.

Not tried on a phone:
- **AccuWeather:** this fix.

## 1.0.0-dev.37 (2026-12-28)

Added:
- **AccuWeather:** a Mtndale Patches screen in Settings. It has a switch for every change. You can search it, switch its colors, and back up your settings.
- **AccuWeather:** Clone, to install a second copy next to the original.

Changed:
- **SwiftKey:** Tidy up is now a small button in the top row. It has Undo and Redo.
- **SwiftKey / GitHub:** commas tidied in app text.

Fixed:
- **SwiftKey:** the radio button in the account picker is now blue.

Not tried on a phone:
- **AccuWeather:** the new settings screen, its row in Settings, and Clone.
- **SwiftKey:** the new Tidy up button.

## 1.0.0-dev.36 (2026-12-28)

Added:
- **AccuWeather:** first patches, for version 21.2.3: no ads, analytics and crash reports off, and the UV & Sun, School, and Pets tabs, the two news cards, and four detail rows hidden. Push alerts do not work on a patched app.

Changed:
- **SwiftKey:** new descriptions for Better voice typing and Mtndale Patches.
- **SwiftKey:** pop-up boxes now match the settings screen, disconnecting Cloudflare asks first, and Delete Parakeet shows how much space it frees.
- **GitHub:** the restore-settings pop-up now matches the settings screen.

Fixed:
- **SwiftKey:** voice typing no longer makes up sentences during quiet stretches.

## 1.0.0-dev.35 (2026-12-28)

Changed:
- **SwiftKey:** clearer voice settings, with a button to delete the voice model.
- **SwiftKey:** Tidy up is now its own patch. Keep it selected when patching to keep the button.

Fixed:
- **SwiftKey:** Connect Cloudflare works after you approve, voice typing starts more reliably, sent words no longer come back, noise no longer turns into made-up sentences, and the start and stop sounds are the stock ones.

## 1.0.0-dev.34 (2026-12-28)

Changed:
- **SwiftKey:** shorter description for Better voice typing.

## 1.0.0-dev.33 (2026-12-28)

Fixed:
- **SwiftKey:** the emoji lock keeps your theme color when Clipboard shortcuts is left out.

## 1.0.0-dev.32 (2026-12-28)

Added:
- **SwiftKey:** a Tidy up button after voice typing rewrites what you just said so it reads clearly, with Undo. Online, with your own Cloudflare account.

## 1.0.0-dev.31 (2026-12-28)

Changed:
- **SwiftKey:** clipboard shortcuts hold up better against SwiftKey updates.

## 1.0.0-dev.30 (2026-12-28)

Changed:
- **SwiftKey:** new description for Better voice typing.

Fixed:
- **SwiftKey:** voice typing error messages show on the voice panel again.

## 1.0.0-dev.29 (2026-12-28)

Changed:
- **SwiftKey:** emoji lock and key vibration hold up better against SwiftKey updates.
- **SwiftKey:** clearer descriptions for the Clone, Toolbar components, and Better voice typing patches.

Fixed:
- **SwiftKey:** dictation keeps listening until you tap stop.
- **SwiftKey:** the start and stop sounds for voice typing are back.
- **SwiftKey:** the voice panel no longer shows "EN" or "Speak now".
- **SwiftKey:** switching Better voice typing back on now copies your learned words right away.

## 1.0.0-dev.28 (2026-12-27)

Changed:
- **SwiftKey:** voice typing is now built into the keyboard, so the separate Mtndale Voice app is no longer needed. The patch is now called **Better voice typing**. It replaces SwiftKey's Google speech-to-text with a more modern model that runs on your phone and works offline after one download. It cleans up the text and adds proper punctuation. 64-bit ARM phones. The model is NVIDIA's Parakeet (661 MB), and it uses your SwiftKey learned words. Cohere is no longer offered. A switch on the same screen turns it off and brings back SwiftKey's own voice typing.
- To switch over:
  1. Patch SwiftKey again with this release and update it.
  2. Open Mtndale Patches, then Better voice typing, and download the model again (661 MB).
  3. Tap the microphone on the keyboard and allow access when Android asks.
  4. After installing this build, uninstall the Mtndale Voice app.
- Parakeet is [Parakeet TDT 0.6B v2](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2) by NVIDIA, licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), converted to int8 ONNX by the sherpa-onnx project.

## 1.0.0-dev.27 (2026-12-27)

Changed:
- **SwiftKey:** Save word holds up better against SwiftKey updates.

## 1.0.0-dev.26 (2026-12-27)

Added:
- **SwiftKey:** offline voice typing, on by default. The microphone types on the phone with the free Mtndale Voice app, adds punctuation, leaves out um and uh, and listens out for names SwiftKey has learned. No Google voice. It needed the separate Mtndale Voice app, which is retired.

Changed:
- **GitHub:** rebuilt with an updated shared settings file; nothing works differently.

## 1.0.0-dev.25 (2026-12-27)

Changed:
- **GitHub:** Home page layout holds up better against GitHub updates.

Fixed:
- **GitHub:** a link that no app can open is no longer written to the Android log.

## 1.0.0-dev.24 (2026-12-27)

Added:
- **GitHub:** a switch that hides the Organizations row on your own profile, on by default.

Fixed:
- **GitHub:** the ring around the selected Profile picture in the bottom bar is the same color as the other selected tabs.

Changed:
- **SwiftKey:** the Mtndale Patches row in settings holds up better against SwiftKey updates.

## 1.0.0-dev.23 (2026-12-27)

Fixed:
- **GitHub:** the name in the top bar is shown whole or not at all while scrolling, never cut in half.
- **SwiftKey:** hiding the Rewards card holds up better against SwiftKey updates.

Removed:
- **GitHub:** downloading files and release files inside the app, and the permission to install apps. Downloads open in the browser as usual, and download counts stay.

## 1.0.0-dev.22 (2026-12-27)

Fixed:
- **GitHub:** tapping Profile, Repositories, or Stars a second time no longer jumps to Home.

Changed:
- **SwiftKey / GitHub:** the Mtndale Patches row in settings has a puzzle piece icon.
- **GitHub:** the full-screen patch pages have the same top bar as the settings pages.
- **GitHub:** the Profile, Repositories, and Stars tab switches are gone, as Navigation bar tabs does the same.

Removed:
- **GitHub:** the Landscape navigation bar position setting.
- **SwiftKey:** the GIF tab clipboard icon and its setting.

## 1.0.0-dev.21 (2026-12-27)

Fixed:
- **GitHub:** an extra "GitHub" bar no longer shows above every screen when the Start page is Inbox.

## 1.0.0-dev.20 (2026-12-27)

Added:
- **GitHub:** Inbox can be chosen as the Start page.

Changed:
- **GitHub:** the settings from the Experimental folder are now in folders by topic.
- **SwiftKey:** the Translate button no longer shows next to the paste suggestion.
- **SwiftKey:** patching is a little faster.

Fixed:
- **GitHub:** a second tap on the Profile, Repositories, or Stars tab should no longer jump to Home.
- **GitHub:** no part of the person icon shows around your Profile picture.

## 1.0.0-dev.19 (2026-12-27)

Changed:
- **GitHub:** patching is a little faster (about a tenth in our test). The patched app is the same.

## 1.0.0-dev.18 (2026-12-27)

Changed:
- **SwiftKey:** holding an emoji to lock it now vibrates, following SwiftKey's vibration setting.
- **SwiftKey:** the Mtndale Patches screens, the crash report, and toolbar dragging vibrate the same way.
- **GitHub:** some log messages no longer include branch names or addresses.

## 1.0.0-dev.17 (2026-12-27)

Changed:
- **SwiftKey:** the Lock and Unlock button is now a padlock alone, and its pop-up stays on the screen.
- **SwiftKey:** locked emoji carry the small outline padlock again.
- **SwiftKey:** the Mtndale Patches screens use plain light and dark again.
- **SwiftKey:** undo and redo also work when Clipboard shortcuts is left out.
- **SwiftKey / GitHub:** the patches find the apps' scrambled names when they run, instead of having them written in.
- **SwiftKey / GitHub:** failures the patches carry on from are written to the Android log.

## 1.0.0-dev.16 (2026-12-27)

Changed:
- SwiftKey: with the Combined emoji tab on, hold any emoji to lock it, not only one on that tab. The popup has a Lock or Unlock button, and locked emoji carry a padlock badge.

## 1.0.0-dev.15 (2026-12-27)

Added:
- SwiftKey: Undo and redo buttons on the toolbar, with a switch in Mtndale Patches, on by default.
- SwiftKey: the toolbar holds only the buttons you leave on it. Drag one off and the rest spread out to fill the bar. What you drag off stays in the "..." grid.

Changed:
- SwiftKey: Translator, Rewards, and the writing assistant are removed from the toolbar and its grid.
- SwiftKey: the clipboard icon on the GIF tab is now off by default.
- SwiftKey: the Mtndale Patches screens take their color from the keyboard theme.
- SwiftKey: the patches declare the minimum Android version, 8.0.

Fixed:
- SwiftKey: the navigation bar no longer shows the plain Back arrow if the emoji panel's tab row could not be closed.

## 1.0.0-dev.14 (2026-12-26)

Added:
- SwiftKey: Save word, a switch in Mtndale Patches, off by default. Hold a word in the suggestion bar to Save it to your learned words, Remove it, or Cancel. Saving also brings back a word you removed earlier. Not offered in password fields or incognito.

Fixed:
- SwiftKey: holding the emoji key for the clipboard now lets go of the key the way holding the mic does.
- SwiftKey: the navigation bar shows the plain Back arrow while Back would return to the keyboard. Gesture navigation may not show a difference.

## 1.0.0-dev.13 (2026-12-26)

Added:
- SwiftKey: Combined emoji tab, a switch in Mtndale Patches, off by default. One tab shows a few suggestions, then your locked emoji, then recent ones, with no repeats. Hold an emoji there and tap the padlock to lock or unlock it. It replaces the search (magnifier) and Recent tabs.
- SwiftKey: Clone patch, off by default, installs SwiftKey as a second copy. A clone cannot sign in to a Microsoft or Google account; the only way to sign in is to delete the original SwiftKey and patch without Clone.
- GitHub: Preview for SVG files, off by default. Scripts and outside links in the file are not run or loaded.

Fixed:
- SwiftKey: no clipboard hint on the emoji key in fields where holding it does nothing, such as passwords.
- SwiftKey: Back leaves the emoji panel to SwiftKey if its tab row cannot be closed.
- SwiftKey: Back also returns to letters from a PIN or phone pad shown in a text field.

## 1.0.0-dev.12 (2026-12-26)

Fixed:
- SwiftKey: on Android 16, the Back arrow now returns to the main keyboard from emoji, GIF, clipboard, the 123 pages, and other panels, instead of closing the keyboard. On the main keyboard it closes it as usual.
- SwiftKey: the emoji key now shows a small clipboard above the face while holding it opens the clipboard.
- SwiftKey: in right-to-left layouts, such as Hebrew, the suggestion bar clipboard icon now checks the end it sits on, so it stays off SwiftKey's own buttons.
- GitHub: adding a second finger during a tab swipe no longer switches tabs.

Changed:
- SwiftKey: the clipboard icon no longer shows on the Emoji screen. It stays on the GIF tab.
- Removed unused old settings backup code.

## 1.0.0-dev.11 (2026-12-25)

Fixed:
- GitHub: HTML preview only loads files inside the repository you are previewing.
- GitHub: a settings backup holding the wrong kind of value no longer crashes the app.

## 1.0.0-dev.10 (2026-12-25)

Added:
- SwiftKey: a clipboard icon at the right end of the tab row on the Emoji and GIF tabs, with a switch under Clipboard shortcuts. On by default.
- GitHub: Swipe between tabs, under Navigation bar. Off by default.

Fixed:
- GitHub: the Haptic feedback switch only shows when the Haptic feedback patch is included.
- GitHub: the glass bar finds a text field at the bottom of a screen even when the first search runs out of time.

## 1.0.0-dev.9 (2026-12-25)

Added:
- SwiftKey: Hide stickers and Hide camera, under Emoji panel. Both off by default. Hide stickers also removes the Stickers toolbar button.
- SwiftKey: Hide camera applies to the emoji panel. A toolbar Camera button, if your phone has one, stays and opens Emoji.
- SwiftKey: Back leaves the clipboard and keeps the keyboard open, with a switch under Clipboard shortcuts.

## 1.0.0-dev.8 (2026-12-25)

Fixed:
- SwiftKey: the Mtndale Patches row now shows in SwiftKey settings.
- SwiftKey: the sun button is full size, and dark settings stay dark.
- SwiftKey: the clipboard icon sits in the empty space beside the suggestions, so they no longer move, and it is larger.
- SwiftKey: the clipboard icon no longer covers SwiftKey's own buttons at the right end of the suggestion bar.
- SwiftKey: the clipboard icon vibrates like a key, following SwiftKey's vibration setting.
- SwiftKey: the prompt to add screenshots to the clipboard no longer shows.

Added:
- SwiftKey: Hide Syncing ON, under Clipboard shortcuts. On by default.

## 1.0.0-dev.7 (2026-12-25)

Fixed:
- GitHub: picker sheets are readable in dark mode.
- GitHub: the Profile picture sits on the Profile icon on both the small and the glass navigation bar.
- GitHub: with five tabs, the Repositories tab reads Repos so it fits.
- GitHub: the Home header reads Home unless you pick your username or name, and the edit button no longer covers it.
- Both apps: backing out of a settings page returns to the same spot.

Changed:
- One patch per area in Morphe Manager, as RVX lists them. Every feature keeps its own switch inside the app.
- When you repatch, check that all 15 GitHub and 4 SwiftKey patches are ticked.
- GitHub: the glass navigation bar is a flat, see-through capsule with a soft pill.
- GitHub: with Dim read notifications on, unread titles are bold and read notifications are grayer.

Added:
- GitHub: Edit Home layout, under Home Tab.
- GitHub: search in the Mtndale Patches settings.
- GitHub: a Fonts page for the app font and code font.
- GitHub: after a change that needs a restart, a note appears at the bottom, and Restart GitHub is asked once when you leave settings.

## 1.0.0-dev.6 (2026-12-25)

Fixed:
- GitHub: settings files exported by dev.5 import again, and the old Favorites and Shortcuts choice carries over.

Added:
- GitHub: Home page layout, to reorder and hide Home sections. Empty sections take no space.
- GitHub: haptic feedback on taps, under Appearance. Off by default.
- A blue dot marks new settings until you see them.

Changed:
- GitHub: changed how a second tap on the Profile tab is handled, aimed at the jump back to Home.
- Both apps: Mtndale switches are GitHub blue, and arrows are plain chevrons without circles.
- One Mtndale Patches patch per app in Morphe Manager. Each feature has its own switch inside the app. The old patch names show once as no longer offered.
- Import / export settings is at the top of the Mtndale Patches screen.

## 1.0.0-dev.5 (2026-12-25)

Fixed:
- GitHub: tapping the Profile tab no longer crashes the app.
- Both apps: in the crash pop-up, only the details scroll. Close, Copy, and Report on GitHub stay visible.

## 1.0.0-dev.4 (2026-12-25)

Added:
- GitHub: AMOLED black, app font and code font, full-screen images, Profile tab, Hide Copilot, analytics off, issue forms in the app, file and release downloads, and an Experimental screen with more features. Settings are grouped into folders.
- SwiftKey: switches for the toolbar in password fields and for turning off usage telemetry. Both start off.
- Both apps: after a crash, a pop-up shows the details with Copy and Report on GitHub. It has its own switch, on by default.
- GitHub: Hide Home Favorites and Shortcuts, and zoom for repository images, are now switches on the Mtndale Patches screen. The older fold-code and issue-form patches were removed in favor of their switchable versions.
- Each Copilot and download feature has its own switch.
- File downloads are read inside the app, so the account token is never handed to Android's download manager.
- Branch deletion lists the branches to delete and waits until the default branch is known.

## 1.0.0-dev.3 (2026-12-25)

Added:
- A Mtndale Patches screen in GitHub, with the version, Morphe Manager, repository, and issues links.

Changed:
- All patch settings in SwiftKey and GitHub are on the Mtndale Patches screen, at the top of Settings.
- SwiftKey settings pick up a light or dark change made on the Mtndale Patches screen.

## 1.0.0-dev.2 (2026-12-25)

Fixed:
- GitHub no longer crashes when opening Settings.

Changed:
- Shorter, plainer patch descriptions.

## 1.0.0-dev.1 (2026-12-25)

The first release: one Morphe source with patches for SwiftKey and GitHub.

Added:
- SwiftKey: open the clipboard by holding the emoji key, or from the icon beside the suggestions.
- SwiftKey: hide optional AI extras such as Copilot, Bing, and AI stickers.
- SwiftKey: a patch settings screen.
- GitHub (optional): dim read notifications, fold long code blocks, hide Home Favorites and Shortcuts, open issue forms in a browser tab, and zoom repository images.
- SwiftKey and GitHub: import and export patch settings.
