# Iris Vulkan

Experimental [Iris](https://github.com/IrisShaders/Iris) fork for **Minecraft 26.3 on Fabric**. The M2.6.1 prototype runs fullscreen shader pack effects through Minecraft's RenderPearl Vulkan backend. It uses the game's device and command encoder and requires no VulkanMod.

**Compatibility is limited.** The Vulkan path processes the rendered scene. It supports a final pass and up to two preceding composite passes. [IrisDepth](docs/vulkan/M2.5.md) previews raw scene depth in a single native final pass. Shader pack world geometry and shadow maps are unsupported. BSL and Complementary are unsupported. A pack appearing in the selector does not establish compatibility.

## Build and try the prototype

1. Use JDK 25. From the repository root run

   ```sh
   bash gradlew :common:checkFinalPack :common:checkRenderTargetRouting :fabric:build
   ```

2. Close Minecraft and install the generated `build/libs/iris-fabric-*.jar` in the instance's `mods` directory. Keep only one Iris JAR. Use a matching Sodium build (tested with `0.9.2+mc26.3`). The JAR keeps the upstream development version.
3. Copy [examples/IrisAmber](examples/IrisAmber) into the instance's `shaderpacks` directory. Check for `shaderpacks/IrisAmber/shaders/final.fsh`. ZIP packs can contain `shaders/` at the root or inside one wrapper directory.
4. Remove any `-Diris.vulkan.renderTargetTest` and `-Diris.vulkan.finalPack` overrides. Select Vulkan in Minecraft and restart the game.
5. Enter a world, press **I**, select IrisAmber with the arrows and choose **Apply**. Check **F3** for the active pack. The gold circle separates the original center from the tinted exterior. Use **Off** to compare.

If loading fails, check `logs/latest.log`. The current effect may remain active until reload. The requested selection persists in `config/iris-vulkan-pack.txt`. Select **Off** to clear it.

## Examples and scope

- [IrisHandLight](examples/IrisHandLight) previews [first-person held lights](docs/vulkan/M2.6.1.md) for torches, lanterns and their soul variants. Copy the example folder to `shaderpacks`, select it with **I** and equip a light in either hand. With both hands unlit, the pack skips its fullscreen passes.
- [IrisDepth](examples/IrisDepth) shows scene colour and depth side by side.
- [IrisDusk](examples/IrisDusk) and [IrisSplit](examples/IrisSplit) exercise a single final pass.
- [IrisBloom](examples/IrisBloom) and [IrisBloom-v2](examples/IrisBloom-v2) exercise a composite chain with reduced-resolution intermediates.
- [IrisAmber](examples/IrisAmber) exercises adaptation of a GLSL 120 fullscreen pair. Only specific GLSL 120 and 330 templates are supported.

Depth sampling requires a single native final pass before the first-person overlay. Hand lighting approximates surface orientation from screen-space depth. Edges may show seams and light may leak through walls. The whole held model is brightened. World light levels and mob spawning are unchanged.

See the [project status](docs/vulkan/PROJECT_STATE.md), [architecture](docs/vulkan/ARCHITECTURE.md), [pass routing](docs/vulkan/M2.3.md), [GLSL restrictions](docs/vulkan/M2.4.md) and [performance test plan](docs/vulkan/PERFORMANCE.md). The prototype has been demonstrated on Radeon 780M with RADV. Performance, full Vulkan validation and OpenGL regressions remain open.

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
