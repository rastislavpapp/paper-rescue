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

Licensed under the GNU GPL v3 or later. See `LICENSE`.

Printing uses [PDFjet](https://github.com/edragoev1/pdfjet), under the MIT
License, copyright PDFjet Software. It is based in part on the work of the
Independent JPEG Group.
