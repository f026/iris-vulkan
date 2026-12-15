package net.irisshaders.iris.compat.sodium.config;

import net.irisshaders.iris.shaderpack.FinalPackFiles;
import net.irisshaders.iris.targets.VulkanFinalRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.List;

public final class VulkanShaderPackScreen extends Screen {
	private final @Nullable Screen parent;
	private List<String> packs = List.of();
	private int index;
	private String error = "";

	public VulkanShaderPackScreen(@Nullable Screen parent) {
		super(Component.literal("Iris Vulkan · post-processing"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		super.init();
		try {
			packs = FinalPackFiles.list(VulkanFinalRenderer.packs());
			index = Math.max(0, packs.indexOf(VulkanFinalRenderer.selected()));
		} catch (IOException failure) {
			error = "Cannot read shaderpacks/";
		}
		int x = width / 2;
		int y = height / 2;
		if (!packs.isEmpty()) {
			button("<", x - 150, y - 25, 22, () -> index = Math.floorMod(index - 1, packs.size()));
			button(">", x + 128, y - 25, 22, () -> index = (index + 1) % packs.size());
			button("Apply", x - 150, y + 6, 148, () -> apply(packs.get(index)));
		}
		button("Off", x + 2, y + 6, 148, () -> apply(""));
		button("Back", x - 75, y + 32, 150, this::onClose);
	}

	private void button(String label, int x, int y, int w, Runnable action) {
		addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
	}

	private void apply(String name) {
		try {
			VulkanFinalRenderer.select(name);
			onClose();
		} catch (IOException failure) {
			error = VulkanFinalRenderer.diagnostic() ? "Disable M1 diagnostic first" : "Cannot save pack selection";
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		int x = width / 2;
		int y = height / 2;
		graphics.centeredText(font, title, x, y - 65, -1);
		graphics.centeredText(font, Component.literal(font.plainSubstrByWidth(VulkanFinalRenderer.status(), 300)), x, y - 45, -1);
		String choice = packs.isEmpty() ? "No packs in shaderpacks/" : packs.get(index);
		graphics.centeredText(font, Component.literal(font.plainSubstrByWidth(choice, 246)), x, y - 19, -1);
		if (!error.isEmpty()) graphics.centeredText(font, Component.literal(error), x, y + 60, 0xffff8080);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
