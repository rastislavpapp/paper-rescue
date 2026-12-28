# Paper Rescue

An Android app that turns a colored image into a printed coloring page in a
few taps.

Free and open source. No ads, no login, no generative AI.

Everything happens on the phone. Images leave it only when you print or share
them.

**Status:** early. The conversion works best on cartoon characters, and still
leaves some stray lines.

## How it is made

AI tools help write the code. The app itself contains no generative AI, and
makes no AI-generated content.

## Building

Needs JDK 21 or newer and the Android SDK.

```
./gradlew assembleDebug
```

## Releasing

Raise `versionName` and `versionCode` in `app/build.gradle.kts`, commit, and
push a tag with the same name as the version:

```
git tag 0.2.0
git push origin 0.2.0
```

GitHub then tests, signs and publishes the release. See
`.github/workflows/release.yml`.

## License

Licensed under the GNU GPL v3 or later. See `LICENSE`.

Printing uses [PDFjet](https://github.com/edragoev1/pdfjet), under the MIT
License, copyright PDFjet Software. It is based in part on the work of the
Independent JPEG Group.
