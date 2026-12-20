# FoodLog BYOK

**[Get it on Google Play](https://play.google.com/store/apps/details?id=de.mox.foodlog)** (in review, the link works once Google has approved the app)

A calorie and nutrition tracker for Android (Kotlin, Jetpack Compose) with no account, no ads and no server of its own.

**BYOK = bring your own key.** The AI features (estimate a meal from text or photo, ask about your day) use your own
[OpenRouter](https://openrouter.ai) API key. You choose the model and pay OpenRouter for what you use. Without a key, or with AI
switched off, the app works as a plain tracker.

This app is **vibecoded**: it was written together with an AI. It is covered by unit tests and used daily. Read the code before
you rely on it, and open an issue if something is wrong.

## Features
- Meals from text or photo (your key), barcode scanner, product search (Open Food Facts, BLS, Swiss nutrient database)
- Frequent foods and favourites, goal profiles with a weekly plan, history and statistics
- Health Connect export and burned-energy import, each optional, or switched off completely
- Optional target relative to what you burn (e.g. 500 kcal less), shown in the burn bar
- Hide single nutrients, dark theme, Material You, 11 languages
- Data stays on the device

## Build
JDK 21 and the Android SDK.
```
./gradlew :app:assembleStoreDebug :app:testStoreDebugUnitTest
```
For a signed release put `storeFile`, `storePassword`, `keyAlias` and `keyPassword` into `keystore.properties`, then
`./gradlew :app:bundleStoreRelease`.

`tools/mock_openrouter.py` is a local stand-in for OpenRouter for testing without a key.

## Data sources
- [Open Food Facts](https://openfoodfacts.org), ODbL
- BLS 4.0, © Max Rubner-Institut, CC BY 4.0
- Swiss Food Composition Database, © Federal Food Safety and Veterinary Office (FSVO)

Values are estimates and not medical advice.

## Licence
GPL-3.0, see [LICENSE](LICENSE). The bundled nutrient tables keep their own licences listed above.
[Privacy policy](docs/privacy.md)
