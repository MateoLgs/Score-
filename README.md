# Last Minute Winner

A swipe football game: pass and shoot with your finger, replay real goals, and play live penalty shootouts or duels against a friend.

The whole game is one file, `index.html`. It runs on GitHub Pages; two phones connect directly to each other through a shared link.

## The Android app

`android/` wraps `play/` (the store edition: same moves, invented clubs and players, all files local) in a small full-screen app.
GitHub builds it on every change (Actions, "Android app") and keeps two files on the branch `builds`: a test version (APK, installs on any Android phone) and the unsigned store version (AAB).
The signing key of the store version is not in this repository and must never be.

Coins are sold through Google Play (`Shop.java`; products `coins_250`, `coins_700`, `coins_1600`), and ads are only shown on request (`Ads.java`; AdMob numbers go in `android/gradle.properties`, empty means no ads). The test version pretends to sell and shows Google's sample ads.
