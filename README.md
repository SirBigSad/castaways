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
| `docs/V2-REALISM-PASS.md` | What changed in v2.0 and why |
| `docs/` | Design documents; `docs/history/` holds the earlier build notes |

## Building

Every push to `main` compiles the engine, runs a short check, and builds the
APK. Download it from the run's "castaway-apk" artifact under the Actions tab.

To sign with the release key, add these repository secrets (Settings, then
Secrets and variables, then Actions):

- `KEYSTORE_BASE64`: the keystore file, base64-encoded
- `KEYSTORE_PASSWORD`: its password
- `KEY_ALIAS`: optional, defaults to `castaway`

Without them the build is signed with a throwaway debug key, which installs
only after the released app is uninstalled.

## Measuring the simulation

```
javac -nowarn -d out $(find sim/src sim/tools -name '*.java')
java -cp out com.castaway.sim.engine.Census 30 42 7 99 1     # 30 years, four seeds
java -cp out com.castaway.sim.engine.DayDump 7 40 41         # read days 40 and 41
```
