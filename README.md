# Belote

Offline French belote for Android, designed for an elderly player on old tablets (Android 4.4+):
large cards, one instruction at a time, no account, no network, no ads.

- **4 players** (classic): you and your partner Marie against Paul and Jeanne.
- **3 players**: you, Paul and Jeanne, each for themselves; 8 cards stay aside.
- Play a card by touching it twice, or by dragging it onto the table: while dragged over the table
  it already shows in its place, faded. Cards that may not be played are greyed out, and touching
  one explains the rule ("Vous devez jouer du cœur…").
- "Une idée ?" suggests whether to take, or which card to play.
- The game is saved after every move.

## Rules implemented

Classic belote with the turned-up card, played clockwise (as the player asked): two bidding rounds (the turned card's suit, then any other
suit), follow suit, trump when unable to follow unless the partner leads the trick, always go
higher in trumps when possible. Belote-rebelote (20), last trick (10), capot (250). The taker's
side must score at least as much as each other side, otherwise it is "dedans" and its card points
go to the others. No other announcements (tierce, carré…). Games to 301, 501 or 1001 points.

## Opponents

The partner always plays its best. In the default "adaptive" level the opponents adjust to the
score: the further they lead, the more often they make weak or generous plays, and the more the
deal is chosen, among a few shuffles, to give the human's side good cards. In simulations a
hesitant player (playing well only one card in five) wins about 3 games out of 4, at four and at three players
(`core/src/test/.../MatchSimulationTest.kt`). Easy, medium and hard levels are in the menu.

## Code

- `core/`: pure Kotlin engine (cards, rules, deal, scoring, computer players, save format), no
  Android dependency, with unit tests and whole-game simulations.
- `app/`: the Android screen, built in code without AndroidX. `TableView` draws the table and
  handles touches; `GameController` paces the computer players.

## Build

Requirements: JDK 17 and the Android SDK (platform 34). Set `sdk.dir` in `local.properties`.

```
./gradlew test            # engine tests, simulations, UI tests (Robolectric, screenshots in app/build/screenshots)
./gradlew assembleRelease # app/build/outputs/apk/release/app-release.apk
```

The release APK is signed with the local debug key (personal project, not on the Play Store).
GitHub Actions builds and tests every push; pushing a `v*` tag publishes the APK as a release.
For CI-built APKs to install as updates, store the debug keystore in the `DEBUG_KEYSTORE_BASE64`
repository secret.
