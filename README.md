# Health papers

An Android app that keeps a person's medical papers in one place. Take a photo of a lab paper, check the numbers, and show the doctor one clear page.

- Everything stays on the phone. The app has no internet permission.
- Papers are read on the phone with ML Kit. Always check the numbers against the photo before saving.
- See what moved closer to or further from normal since the test before.
- Keep allergies, illnesses, questions for the doctor and home measurements.
- Each medicine has a drawing, or a photo of the real box. The pictures can be hidden.
- Share or print one A4 page for the doctor.
- Light and dark OLED themes, in English and French.

## Pictures

The person and all the results in these pictures are invented.

<table>
<tr>
<td align="center" valign="top" width="33%"><img src="docs/home-light.jpg" alt="Home screen with a body map, light theme" width="250"><br>Home: press a part of the body</td>
<td align="center" valign="top" width="33%"><img src="docs/home-dark.jpg" alt="Home screen with a body map on a true black background" width="250"><br>The same screen in dark OLED</td>
<td align="center" valign="top" width="33%"><img src="docs/one-test.jpg" alt="Blood sugar as a curve over four dates, with the normal range in green" width="250"><br>One test over time</td>
</tr>
<tr>
<td align="center" valign="top" width="33%"><img src="docs/check-numbers.jpg" alt="Review screen with each number under a piece of the paper photo" width="250"><br>Check each number beside its photo</td>
<td align="center" valign="top" width="33%"><img src="docs/medicines.jpg" alt="Medicine list with a drawing for each one and a button to hide the pictures" width="250"><br>Medicines with pictures</td>
<td align="center" valign="top" width="33%"><img src="docs/doctor.jpg" alt="Share and print buttons, allergies, questions and the one-page summary" width="250"><br>Everything for the visit</td>
</tr>
</table>

## Install

Download `health-papers.apk` from Releases and open it on a phone with Android 7 or newer. Android asks you to allow installing from this source.

## Build

Needs Java 17 and the Android SDK (platform 35). Put `sdk.dir=...` in `local.properties`, then run:

    ./gradlew :app:assemblePlainRelease

The `plain` version is empty. The `family` version carries records from `release/family/records.zip`, which stays on your own computer: never publish that file or that app.

An update installs over an older version only if both were signed with the same key.

## Privacy

Medical records, photos and saved copies must never be added to this repository. `.gitignore` leaves them out.

The app shows what the papers say. It gives no diagnosis.
