package net.irisshaders.iris.targets;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Backend-independent render-pass attachments for Iris render targets.
 *
 * Color texture views are borrowed from RenderTarget and remain owned by it.
 * The optional depth view is created by this object and released by close().
 */
public final class GpuFramebuffer implements AutoCloseable {
	private final List<GpuTextureView> colorAttachments;
	private final GpuTextureView depthAttachment;
	private final int width;
	private final int height;
	private boolean closed;

	GpuFramebuffer(List<GpuTextureView> colorAttachments, GpuTextureView depthAttachment) {
		this.colorAttachments = new ArrayList<>(colorAttachments);
		this.depthAttachment = depthAttachment;

		GpuTextureView sizeSource = null;
		for (GpuTextureView colorAttachment : this.colorAttachments) {
			if (colorAttachment == null) {
				continue;
			}
			if (sizeSource == null) {
				sizeSource = colorAttachment;
			} else {
				checkDimensions(sizeSource, colorAttachment);
			}
		}

		if (depthAttachment != null) {
			if (sizeSource == null) {
				sizeSource = depthAttachment;
			} else {
				checkDimensions(sizeSource, depthAttachment);
			}
		}

		if (sizeSource == null) {
			throw new IllegalArgumentException("A GPU framebuffer needs at least one color or depth attachment");
		}

		this.width = sizeSource.getWidth(0);
		this.height = sizeSource.getHeight(0);
	}

	private static void checkDimensions(GpuTextureView expected, GpuTextureView actual) {
		if (expected.getWidth(0) != actual.getWidth(0) || expected.getHeight(0) != actual.getHeight(0)) {
			throw new IllegalArgumentException("GPU framebuffer attachments must have matching dimensions");
		}
	}

	public RenderPass begin(CommandEncoder encoder, Supplier<String> label) {
		if (closed) {
			throw new IllegalStateException("Attempted to use a closed GPU framebuffer");
		}

		RenderPassDescriptor.Builder descriptor = RenderPassDescriptor.builder(label);
		for (GpuTextureView colorAttachment : colorAttachments) {
			if (colorAttachment == null) {
				descriptor.withUnusedColorAttachment();
			} else {
				descriptor.withColorAttachment(colorAttachment);
			}
		}
		if (depthAttachment != null) {
			descriptor.withDepthAttachment(depthAttachment);
		}
		descriptor.withRenderArea(new RenderPass.RenderArea(0, 0, width, height));

		return encoder.createRenderPass(descriptor.build());
	}

	@Override
	public void close() {
		if (closed) {
			return;
		}
		closed = true;
		if (depthAttachment != null) {
			depthAttachment.close();
		}
	}
}
