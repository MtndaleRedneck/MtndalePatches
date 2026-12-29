# MtndalePatches details

## Compatibility

The patches target Microsoft SwiftKey 9.13.21.4, GitHub for Android 1.289.1, and AccuWeather 21.2.3. All three use one source and one bundle version in Morphe Manager.

## Distribution

Releases contain patch bundles. Morphe Manager applies those patches to an app copy supplied by the user. This project does not host app APKs.

## Features

[PATCHES.md](../PATCHES.md) lists the patches Morphe Manager shows for each app. Most features have their own switch inside the patched app, on the Mtndale Patches screen in its settings.

## What leaves your phone

These are the requests the patches add. What the apps themselves send is not covered here.

- **All three apps:** opening the Mtndale Patches screen reads the latest version from this repository on GitHub.
- **SwiftKey, Better voice typing:** downloads the speech model from Hugging Face. Speech is turned into text on the phone.
- **SwiftKey, Tidy up:** only if you set it up, sends the text you dictated to your own Cloudflare account.
- **GitHub:** some added features ask GitHub for more data, such as branches, releases, counts, the contribution graph, files to preview, and profile pictures. Installing an icon theme downloads it from Open VSX or the Visual Studio Marketplace. Previewing an HTML file can also load images and styles it links to on other sites.
- **Crash reports:** always on and saved on the phone. The Crash reports row shows a report at any time: app, patch, and Android versions, phone model, installed patches, switch settings, errors the patches carried on past, the last crash, and when Android closed the app for a problem. Nothing is sent unless you choose to copy it or open a prefilled GitHub issue and submit it.

- **Crash reports:** saved on the phone. Nothing is sent unless you choose to open a prefilled GitHub issue and submit it.

## Source and licenses

This is an independent project licensed under [GPLv3](../LICENSE). The GitHub patches include code from [fakh-patches](https://github.com/amfakh/fakh-patches), with changes in MtndalePatches. See [our notice](../NOTICE) and the [upstream notice and attribution](third-party/Fakh-NOTICE.txt). The source, build files, and notices for each release are in its matching tag.
