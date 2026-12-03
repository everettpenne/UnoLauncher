# Third-party notices

Uno Launcher source uses the MIT license in LICENSE. Dependencies retain their own licenses. The app includes this notice and the Apache 2.0 license text under `assets/licenses/`.

| Component family | Source | License |
| --- | --- | --- |
| AndroidX, Jetpack Compose, Material components and icons, Window | https://android.googlesource.com/platform/frameworks/support/ | Apache 2.0 |
| AndroidX Graphics Shapes, and the shape recipes of Material 3's MaterialShapes (ported into `appearance/ExpressiveShapes.kt`, copyright 2024 The Android Open Source Project) | https://android.googlesource.com/platform/frameworks/support/ | Apache 2.0 |
| Kotlin standard library | https://github.com/JetBrains/kotlin | Apache 2.0 |
| Kotlin coroutines | https://github.com/Kotlin/kotlinx.coroutines | Apache 2.0 |
| Kotlin serialization | https://github.com/Kotlin/kotlinx.serialization | Apache 2.0 |
| JetBrains annotations | https://github.com/JetBrains/java-annotations | Apache 2.0 |
| Guava ListenableFuture | https://github.com/google/guava | Apache 2.0 |
| JSpecify annotations | https://github.com/jspecify/jspecify | Apache 2.0 |
| Inter typeface (bundled as `res/font/inter_variable.ttf`, v4.001; copyright (c) 2016 The Inter Project Authors) | https://github.com/rsms/inter | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/Inter-OFL.txt` and shipped in the app |
| Bagel Fat One typeface (bundled as `res/font/bagel_fat_one.ttf`, subset to Latin; copyright 2022 The Bagel Fat Project Authors) | https://github.com/JAMO-TYPEFACE/BagelFat | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/BagelFatOne-OFL.txt` and shipped in the app |
| Google Sans Flex typeface, a widget typeface (bundled as `res/font/google_sans_flex.ttf`, subset to basic Latin, the opsz axis pinned at 144 and slnt at 0; copyright 2015 The Google Sans Flex Authors) | https://github.com/google/fonts/tree/main/ofl/googlesansflex | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/GoogleSansFlex-OFL.txt` and shipped in the app |
| Recursive typeface, a widget typeface (bundled as `res/font/recursive.ttf`, subset to basic Latin, the MONO axis pinned at 0, CRSV at 0.5 and slnt at 0; copyright 2020 The Recursive Project Authors) | https://github.com/google/fonts/tree/main/ofl/recursive | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/Recursive-OFL.txt` and shipped in the app |
| Fraunces typeface, a widget typeface (bundled as `res/font/fraunces.ttf`, subset to basic Latin, the opsz axis pinned at 144; copyright 2018 The Fraunces Project Authors) | https://github.com/google/fonts/tree/main/ofl/fraunces | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/Fraunces-OFL.txt` and shipped in the app |
| Shantell Sans typeface, a widget typeface (bundled as `res/font/shantell_sans.ttf`, subset to basic Latin, the SPAC and INFM axes pinned at 0; copyright 2022 The Shantell Sans Project Authors) | https://github.com/google/fonts/tree/main/ofl/shantellsans | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/ShantellSans-OFL.txt` and shipped in the app |
| Doto typeface, a widget typeface (bundled as `res/font/doto.ttf`, subset to basic Latin; copyright 2024 The Doto Project Authors) | https://github.com/google/fonts/tree/main/ofl/doto | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/Doto-OFL.txt` and shipped in the app |
| Handjet typeface, a widget typeface (bundled as `res/font/handjet.ttf`, subset to basic Latin; copyright 2018 The Handjet Project Authors) | https://github.com/google/fonts/tree/main/ofl/handjet | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/Handjet-OFL.txt` and shipped in the app |
| Kablammo typeface, a widget typeface (bundled as `res/font/kablammo.ttf`, subset to basic Latin; copyright 2023 The Kablammo Project Authors) | https://github.com/google/fonts/tree/main/ofl/kablammo | SIL Open Font License 1.1; full text in `app/src/main/assets/licenses/Kablammo-OFL.txt` and shipped in the app |
| English word and next-word lists for keyboard suggestions (`assets/keyboard/en_words.txt`, `en_next.txt`; from the SymSpell project, copyright (c) 2018 Wolf Garbe, with frequencies from Google Books Ngram data) | https://github.com/wolfgarbe/SymSpell | MIT License; full text in `app/src/main/assets/licenses/SymSpell-MIT.txt` and shipped in the app |
| Backdrop, from AndroidLiquidGlass (copyright 2025 Kyant), modified for Uno; the changes are listed in `third_party/backdrop/README.md` | https://github.com/Kyant0/AndroidLiquidGlass | Apache 2.0 |
| Gradle wrapper and build tooling | https://github.com/gradle/gradle | Apache 2.0; build-tool distributions include their additional notices |

The Gradle dependency graph records the resolved artifact versions. Test and build tools are not application features; their upstream distributions provide their respective notices.

The default wallpaper and launcher icon are generated locally from project drawing code/resources. Installed application icons and widget content belong to their respective providers. Google Discover and Google search run in the installed Google application; that application and its content are not redistributed here.

Private design-study images, copied reference files, device captures, and probe research are excluded from the public source package. Apple, Google, Android, Samsung, and other referenced names are trademarks of their respective owners; this project is unaffiliated with those companies.
