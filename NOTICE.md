# Licensing and notices

Ham Config is licensed under the **GNU General Public License v3.0**. The full
license text is in [`LICENSE`](LICENSE).

Copyright (C) 2026 Guionardo Furlan (PU5AGE), Blumenau, Santa Catarina, Brazil.

## Protocol reference

Radio protocols and image layouts were implemented with reference to
[CHIRP](https://github.com/kk7ds/chirp), which is distributed under the GNU
General Public License v3.0. No CHIRP source code, driver files, or CHIRP test
images are bundled in this repository. Protocol fixtures under
`app/src/test/resources/test-data/` are synthetic and contain no user radio
configuration.

## Runtime dependencies

The app bundles the following runtime components:

- AndroidX Core KTX, Lifecycle Runtime KTX, Lifecycle Runtime Compose, Lifecycle
  ViewModel Compose, Activity Compose, Compose UI/Foundation/Material3, and
  AndroidX test/runtime libraries — Apache License 2.0, Copyright The Android
  Open Source Project.
- Kotlin standard library and Kotlin/Compose compiler plugins — Apache License
  2.0, Copyright JetBrains s.r.o.
- Kotlinx Coroutines — Apache License 2.0, Copyright JetBrains s.r.o.
- `usb-serial-for-android` 3.8.1 — MIT License, Copyright (c) 2011-2013 Google
  Inc. and Copyright (c) 2013 Mike Wakerly.

The MIT notice for `usb-serial-for-android` is reproduced below:

```text
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Test and build dependencies

- JUnit 4.13.2 — Eclipse Public License 1.0 (test-only).
- Kotlinx Coroutines Test — Apache License 2.0 (test-only).
- Gradle wrapper, Android Gradle Plugin, and Kotlin Gradle Plugin — Apache
  License 2.0 / respective upstream licenses; build-time tools only.

Product names, radio model names, and trademarks are the property of their
respective owners. Ham Config is not affiliated with or endorsed by Baofeng,
Retevis, TYT, CHIRP, or Android device manufacturers.
