# Health papers

An Android app that keeps a person's medical papers in one place. Take a photo of a lab paper, check the numbers, and show the doctor one clear page.

- Your records stay on the phone. The app uses the internet only to look for new versions of itself on GitHub, and Android blocks every other address.
- Papers are read on the phone with ML Kit. Always check the numbers against the photo before saving.
- See every result outside normal with a small curve, and what moved closer to or further from normal since the test before.
- Keep allergies, illnesses, questions for the doctor and home measurements.
- Each medicine has a drawing, or a photo of the real box. The pictures can be hidden.
- Share or print one A4 page for the doctor.
- Light and dark OLED themes, in English and French.
- The app finds its own new versions and shows what changed before it downloads one.

## Pictures

The person and all the results in these pictures are invented.

<table>
<tr>
<td align="center" valign="top" width="33%"><img src="docs/home-light.jpg" alt="Home screen with a body map and small curves beside the results outside normal, light theme" width="250"><br>Home: press a part of the body</td>
<td align="center" valign="top" width="33%"><img src="docs/home-dark.jpg" alt="The same home screen in the dark theme" width="250"><br>The same screen in dark OLED</td>
<td align="center" valign="top" width="33%"><img src="docs/one-test.jpg" alt="Blood sugar as a curve over four dates, with the normal range in green" width="250"><br>One test over time</td>
</tr>
<tr>
<td align="center" valign="top" width="33%"><img src="docs/check-numbers.jpg" alt="Review screen with each number under a piece of the paper photo" width="250"><br>Check each number beside its photo</td>
<td align="center" valign="top" width="33%"><img src="docs/medicines.jpg" alt="Medicine list with a drawing for each one and a button to hide the pictures" width="250"><br>Medicines with pictures</td>
<td align="center" valign="top" width="33%"><img src="docs/doctor.jpg" alt="Share and print buttons, allergies, questions and the one-page summary" width="250"><br>Everything for the visit</td>
</tr>
</table>

## Install

Download `health-papers.apk` from [Releases](https://github.com/shnefix/health-papers/releases/latest) and open it on a phone with Android 7 or newer. Android asks you to allow installing from this source.

Versions 1.0 and 1.2 cannot update themselves: install the newest one over them by hand once. The records stay.

From version 1.6 the app updates itself. When it opens it looks for a new version, shows what changed and downloads it if you agree. Android then asks you to confirm. Settings also has a button to look for one. The files named `arm64-v8a` and `armeabi-v7a` are smaller copies that the app picks for its phone.

## Build

Needs Java 17 and the Android SDK (platform 35). Put `sdk.dir=...` in `local.properties`, then run:

    ./gradlew :app:assemblePlainRelease

The `plain` version is empty. The `family` version carries records from `release/family/records.zip` and photos of medicine boxes from `release/family/boxes`, which stay on your own computer: never publish that file or that app.

An update installs over an older version only if both were signed with the same key. This is the debug key of the computer that builds it (`~/.android/debug.keystore`): keep a copy, because without it no phone can be updated again.

## Publish a new version

Raise `versionCode` and `versionName` in `app/build.gradle`, commit, then run this with one line for each change:

    tools/release.sh "What changed | Ce qui a changé" "Another change | Autre changement"

Phones show these lines under "What's new". The text after `|` is for people who use the app in French.

This repository must stay public: the app looks for new versions without signing in, so it finds nothing in a private one.

## Privacy

Medical records, photos and saved copies must never be added to this repository. `.gitignore` leaves them out. `tools/release.sh` stops if the app it is about to publish carries records.

The app shows what the papers say. It gives no diagnosis.
