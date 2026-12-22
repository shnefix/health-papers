# Health papers

An Android app that keeps a person's medical papers in one place. Take a photo of a lab paper, check the numbers, and show the doctor one clear page.

- Everything stays on the phone. The app has no internet permission.
- Papers are read on the phone with ML Kit. Always check the numbers against the photo before saving.
- Light and dark OLED themes, in English and French.

## Install

Download `health-papers.apk` from Releases and open it on a phone with Android 7 or newer. Android asks you to allow installing from this source.

## Build

Needs Java 17 and the Android SDK (platform 35). Put `sdk.dir=...` in `local.properties`, then run:

    ./gradlew :app:assembleRelease

An update installs over an older version only if both were signed with the same key.

## Privacy

Medical records, photos and saved copies must never be added to this repository. `.gitignore` leaves them out.

The app shows what the papers say. It gives no diagnosis.
