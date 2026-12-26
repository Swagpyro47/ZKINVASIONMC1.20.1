# Zero-K Invasion (Minecraft 1.20.1, Forge 47)

Robots from [Zero-K](https://zero-k.info) warp into the Overworld, build a base, raise an army
and go after everything that is not a robot.

**Status: first version, not yet compiled or played.** See "If the build fails".

## Build the jar
**Without installing anything:** make a GitHub repository, upload the *contents* of this folder
(including the hidden `.github` folder), open the **Actions** tab, wait for "Build mod", and
download `zerok-invasion-jar`. Unzip it and put the jar in your `mods` folder.

**On your PC:** install JDK 17, then run `gradlew build` (Windows) or `./gradlew build`.
The jar is written to `build/libs/`. `gradlew runClient` starts a test game.

## Try it (needs cheats)
| Command | Effect |
|---|---|
| `/zerok wave` | Send a wave now |
| `/zerok spawn <unit>` | Spawn one unit or building, e.g. `commander`, `knight`, `rover_factory` |
| `/zerok status` | Bases, metal, energy, next wave |
| `/zerok pause` / `resume` | Stop or restart automatic waves |
| `/zerok clear` | Remove all loaded robots and reset |

**Use a test world first.** By default the robots kill animals and villagers. Turn this off in
`config/zerok-common.toml` (`passiveMobs`, `villagers`).

## How a game goes
1. After 20 minutes a Strike Commander warps in 64-112 blocks from a player.
2. It builds a Metal Extractor, a Solar Collector and a random factory, then grows its economy and
   adds the other two factories.
3. Factories build a constructor first, then combat units (cheap ones more often).
4. Once 6 combat units are waiting, they march on the nearest player. Each later squad needs 2 more.
5. Every 20 minutes another wave lands: a second base (maximum 2), then reinforcements.

A base is beaten when its Commander, constructors and buildings are all destroyed.

## Zero-K mechanics carried over
- Metal and energy economy: construction slows when either runs out.
- Buildings start as nanoframes that can be destroyed before they finish. Constructors repair and assist factories.
- Wrecks: dead robots leave debris that constructors reclaim for 40% of the metal. Break it first to deny them.
- Conjurer area cloak, Knight stun, Dart and Buoy slows, Scorcher heat-ray falloff, Ripper knockback,
  Badger proximity mines, skirmisher retreat, dodgeable projectiles.
- Amphbots walk on the sea floor, heal in water and switch to torpedoes.
- Commander disintegrator gun and large death explosion.

## Balance against vanilla
Health and damage are Zero-K's divided by 15 (Glaive 15 HP, Knight 167, Commander 280).
Against players damage is multiplied by 0.6, capped at 16 per hit, and respects invulnerability frames.
Shields and armour work. Robots never break or place blocks. Kills by players drop iron, and
redstone or diamonds for big ones. No bases run in Peaceful.

## Known limits
- Overworld only. A base pauses while its chunks are not loaded.
- Animations are simple code-driven ones, not Zero-K's Lua scripts.
- Buildings are large entities, not blocks, so you can walk through them.
- Big units (Grizzly, Knight) can get stuck in forests and caves.
- Zero-K's jumpjets, shields, anti-air and the other factories are not included.

## Tuning
Unit numbers: `UnitType.java`. Waves, caps, speed and targets: `config/zerok-common.toml`.

## If the build fails
Copy the lines containing `error:` from the build log and send them back to get them fixed.

## Licence and credit
Models, textures, sounds and unit statistics come from the
[Zero-K repository](https://github.com/ZeroK-RTS/Zero-K) (commit 59140d2), by the Zero-K
development team and its artists, released under GPL v2 or later unless noted otherwise there.
They were converted for Minecraft (binary meshes, PNG textures with a red team colour, OGG audio).
This mod is GPL-2.0-or-later; see `LICENSE` and `licenses/`. It is a fan project, not made or
endorsed by the Zero-K team. If you share the jar, share the source too.
