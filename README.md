# Castaway

A real-time simulation of ten ordinary people stranded on an island
(`com.castaway.sim`, Android, minSdk 26). It is not a game: there are no
player actions. The app is a living record of what the islanders do.

## Layout

| Path | What it is |
| --- | --- |
| `sim/src/` | The simulation engine (plain Java, no Android) |
| `sim/test/` | The earlier probe suite |
| `sim/tools/` | Measurement probes: census, rates, food, day dump, reload check |
| `src/` | The Android app |
| `res/`, `assets/`, `assets-img/` | App resources, fonts and pictures |
| `docs/RELEASE-2.0.md` | What 2.0 is, in one page |
| `docs/V2-REALISM-PASS.md` | The first realism pass in detail |
| `docs/` | Design documents; `docs/history/` holds the earlier build notes |

## Getting the app

Every push to `main` compiles the engine, runs the checks below, builds the APK
and publishes it as a release. The newest one is always at:

https://github.com/SirBigSad/castaways/releases/latest/download/Castaway.apk

Open that link on the phone and install. Builds are signed with the key in
`signing/` unless the repository has its own key set as secrets (Settings, then
Secrets and variables, then Actions): `KEYSTORE_BASE64` (the keystore file,
base64-encoded), `KEYSTORE_PASSWORD`, and optionally `KEY_ALIAS` (defaults to
`castaway`). An app signed with one key installs over an app signed with the
same key; switching keys means uninstalling first.

What each build checks before it is published: the engine compiles with the
probes and tools; two islands run a year; a saved and reloaded island stays
identical to the one that was never saved; the speed toggle keeps the clock
right; one island runs a year under `Sweep` with no errors or impossible
numbers. After the APK is built, an emulator photographs every screen onto the
`ci-screens` branch.

## Measuring the simulation

```
javac -nowarn -d out $(find sim/src sim/tools -name '*.java')
java -cp out com.castaway.sim.engine.Census 30 42 7 99 1     # 30 years, four seeds
java -cp out com.castaway.sim.engine.DayDump 7 40 41         # read days 40 and 41
java -cp out com.castaway.sim.engine.Sweep 7 15              # 15 years, report anything that looks wrong
java -cp out com.castaway.sim.engine.ReloadCheck 99 2500 10  # save at day 2500, reload, compare for 10 days
```
