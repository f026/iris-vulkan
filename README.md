# Iris Vulkan · M2.10

Experimental [Iris](https://github.com/IrisShaders/Iris) fork for **Minecraft 26.3 on Fabric**. It runs fullscreen shader packs on Minecraft's native RenderPearl Vulkan backend using the game's device, command encoder and scene textures. VulkanMod is not required. This milestone is a prototype. See the [M2.10 test notes in Russian](docs/vulkan/M2.10.md).

[![A player holding a torch on a ridge above the water at sunset](docs/vulkan/screenshots/m2.10-sunset.png)](docs/vulkan/screenshots/m2.10-sunset.png)

*M2.10 prototype · IrisLite Atmosphere with third-person torchlight. The M2.9 build supports held lights in first person only.*

## Project philosophy

**Maximum visual quality with minimum resource overhead.**

Iris Vulkan aims to make shaders accessible on low-end and integrated GPUs, extending the useful life of existing hardware through efficient native Vulkan rendering rather than relying on hardware upgrades. Performance must not come at the expense of rendering correctness or stability.

## What works

- [IrisLite Atmosphere](examples/IrisLite-Atmosphere) includes the Fire variant in this snapshot. It combines Bloom, Dusk, weather-dependent haze and held lights in first and third person. The experimental fire profile adds flicker and local lighting for the burning player and up to two nearby burning mobs. Mob selection depends on the visible render list.
- [TorchFlames](resourcepacks/IrisLite-TorchFlames) is an optional resource pack. It adds animated flames or sparks to held torches independently of the shader.

- Select a folder or ZIP in game, reload it and inspect the active pack in F3.
- Run a native final pass or a colour chain with up to two composite passes. [Bloom v2](examples/IrisBloom-v2) uses a half-width, half-height intermediate.
- Read scene depth and projection in full-resolution passes. The [original IrisLite](tests/fixtures/IrisLite) runs two Bloom passes followed by Dusk and first-person lighting. Ordinary, soul, copper and redstone torches work as light sources.
- [IrisCombined](examples/IrisCombined) combines first-person lights, distance and altitude fog, weather, daylight and frame dimensions. [IrisWorld](examples/IrisWorld) displays diagnostic sun and moon markers.
- Adapt a limited set of [legacy fullscreen GLSL templates](docs/vulkan/M2.4.md). [IrisAmber](examples/IrisAmber) demonstrates this path.

## Hardware observations

The Vulkan prototype has run on three AMD GPU configurations under Linux with RADV. Each capture covers the indicated pack and scene only.

| GPU | Pack and test scope | Resolution | FPS shown in F3 |
|---|---|---|---:|
| Radeon 780M | M2.10 Atmosphere before F5 | 1908×1044 / 1920×1080 | 385 / 341 and 312 |
| Radeon Vega 8 | M2.10 Atmosphere F5 at sunset | 1280×720 | 37 |
| Radeon Vega 7, Ryzen 5 7430U | IrisLite on M2.9, external tester, VSync off | 1920×1080 | 140 running / 150 standing (reported) |
| Radeon Vega 8 (GCN 5), Ryzen 5 3500U | IrisLite on M2.9 | 1280×720 | 95–112 |
| Radeon Vega 8 | IrisCombined on M2.9 | 1280×720 | 129 |
| Radeon Vega 8 | [IrisLite-Bloom-Dusk-M2.8](examples/IrisLite-Bloom-Dusk-M2.8) on M2.8 | 1280×720 | 80 |
| Radeon 780M (RDNA 3), Ryzen 7 8845HS (H255) | Shaders Off on M2.9 | 1920×1080 | 479 |
| Radeon 780M (RDNA 3), Ryzen 7 8845HS (H255) | Original IrisLite on M2.9 | 1920×1080 | 321 |
| Radeon 780M (RDNA 3) | IrisMist on the earlier depth implementation | 1920×1080 | 399 |

These are individual readings and tester-reported observations. The scenes, packs and resolutions differ. These results are not a controlled benchmark. The external Vega 7 tester reported 180 FPS running and 200 FPS standing with shaders Off, versus 140 and 150 FPS with IrisLite (22.2% and 25% lower FPS respectively). M2.9 was visually tested on the Radeon 780M on 2026-12-16 (RADV, Vulkan 1.4.363, Mesa 26.3.2-arch3.2, Sodium 0.9.2+mc26.3). At the same player position, F3 showed 479 FPS with shaders Off and 321 FPS with original IrisLite (33.0% lower FPS; reciprocal frame-time estimates 2.09 ms and 3.12 ms, respectively, a difference of 1.03 ms). Camera angles, held items and mob positions differed slightly. F3 P50/P98/P99.5 readings were 509/310/283 FPS Off and 327/261/223 FPS with IrisLite. These snapshots include shader effect costs and do not isolate Vulkan backend overhead or establish the 10% overhead target. See the [measurement protocol](docs/vulkan/PERFORMANCE.md).

[![Vega 8 running M2.8 IrisLite Bloom and Dusk at 720p](docs/vulkan/screenshots/vega8-iris-lite.png)](docs/vulkan/screenshots/vega8-iris-lite.png)

<details>
<summary>Radeon 780M · IrisMist depth fog</summary>

![Radeon 780M with IrisMist at 1080p](docs/vulkan/screenshots/780m-iris-mist.png)

</details>

## Build and test

1. Use JDK 25 and the Gradle wrapper from the repository root.

   ```sh
   ./gradlew :common:checkFinalPack :common:checkRenderTargetRouting :fabric:build
   ```

2. Close Minecraft. Install the generated `build/libs/iris-fabric-*.jar` in the Fabric 26.3 instance's `mods/` directory. Keep one Iris JAR and compatible Sodium (tested with `0.9.2+mc26.3`). The JAR retains the upstream development version.
3. Copy `examples/IrisLite-Atmosphere` into `shaderpacks/`. For animated torches, also copy `resourcepacks/IrisLite-TorchFlames` into the instance’s `resourcepacks/` and enable it in Resource Packs. Keep `tests/fixtures/IrisLite` as a separate regression pack. Alternatively, install a pack ZIP containing `shaders/` at the root or one directory down. Extract any outer distribution archive first.
4. Remove `-Diris.vulkan.renderTargetTest` and `-Diris.vulkan.finalPack` overrides. Enable Vulkan in Minecraft and restart. In a world, press **I**, select the pack with the arrows and choose **Apply**. Check **F3** for Vulkan and the active pack name. Compare with **Off** from the same camera position.
5. In IrisLite-Atmosphere, check both F5 views and return to first person. In the original IrisLite, swap copper and redstone torches between hands. Check that Bloom and Dusk persist with empty hands. Install IrisCombined separately to test fog. At night, equip a torch and a soul torch, then put both away. Check that the local light disappears while distant fog remains. Repeat after **F11**, **F3+T** and rejoining the world.

The selector checks ZIP layout. Shader validation takes place on load. If loading fails, check `logs/latest.log` for `[Iris Vulkan]`. The previous pack may stay active. The requested name persists in `config/iris-vulkan-pack.txt`. Choose **Off** to clear it.

## Limits and roadmap

Depth is unavailable in passes writing a reduced target or sampling colortex1. IrisLite adds held lighting after Bloom. Screen-space lighting can leak through walls or show seams at depth edges. It does not change game light levels. Geometry programs, shadow maps, BSL, Complementary and general third-party pack compatibility remain unsupported.

| Milestone | Planned work |
|---|---|
| M2.11 | Stabilize and profile the renderer, run Vulkan and synchronization validation, and verify reproducible Gradle builds. |
| M3 | Integrate world geometry and Sodium terrain rendering. |

[Project status](docs/vulkan/PROJECT_STATE.md) · [Architecture](docs/vulkan/ARCHITECTURE.md) · [M2.8 binding reference](docs/vulkan/M2.8.md) · [Pass routing](docs/vulkan/M2.3.md)

## Credits

* **TheOnlyThing and Vaerian**, for creating the excellent logo
* **Mumfrey**, for creating the Mixin bytecode patching system used by Iris and Sodium internally
* **The Fabric and Quilt projects**, for enabling the existence of mods like Iris that make many patches to the game
* **JellySquid**, for creating Sodium, the best rendering optimization mod for Minecraft that currently exists, and for making it open-source
* **All past, present, and future contributors to Iris**, for helping the project move along
* **Dr. Rubisco**, for maintaining the website
* **The Iris support and moderation team**, for handling user support requests and allowing me to focus on developing Iris
* **daxnitro, karyonix, and sp614x**, for creating and maintaining the current shaders mods

## License

All code in this (Iris) repository is completely free and open source, and you are free to read, distribute, and modify the code as long as you abide by the (fairly reasonable) terms of the [GNU LGPLv3 license](https://github.com/IrisShaders/Iris/blob/master/LICENSE).

glsl-transformer is licensed under the GNU Affero General Public License version 3. This may affect your ability to distribute Iris.

Though it's not legally required, I'd appreciate it if you could ask before hosting your own public downloads for compiled versions of Iris. Though if you want to add the mod to a site like MCBBS, that's fine, no need to ask me.
