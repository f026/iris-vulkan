package net.irisshaders.iris.targets;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.backend.opengl.GlDevice;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.irisshaders.iris.mixin.GpuDeviceAccessor;
import net.irisshaders.iris.gl.GLDebug;
import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.gl.sampler.GlSampler;
import net.irisshaders.iris.gl.texture.InternalTextureFormat;
import net.irisshaders.iris.gl.texture.PixelFormat;
import net.irisshaders.iris.gl.texture.PixelType;
import org.joml.Vector2i;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL43C;

import java.nio.ByteBuffer;

public class RenderTarget {
	private static final ByteBuffer NULL_BUFFER = null;
	private final InternalTextureFormat internalFormat;
	private final PixelFormat format;
	private final PixelType type;
	private final boolean openGlBackend;
	private final int mainTexture;
	private final int altTexture;
	private GpuTexture mainGpuTexture;
	private GpuTexture altGpuTexture;
	private GpuTextureView mainGpuTextureView;
	private GpuTextureView altGpuTextureView;
	private int width;
	private int height;
	private boolean isValid;
	private String name;
	private boolean allowsLinear;
	private boolean mipmapsOnAlt;
	private boolean mipmapsOnMain;

	public RenderTarget(Builder builder) {
		this.isValid = true;

		this.name = builder.name;
		this.internalFormat = builder.internalFormat;
		this.format = builder.format;
		this.type = builder.type;

		this.width = builder.width;
		this.height = builder.height;


		this.openGlBackend = ((GpuDeviceAccessor) RenderSystem.getDevice()).getBackend() instanceof GlDevice;
		boolean isPixelFormatInteger = builder.internalFormat.getPixelFormat().isInteger();
		this.allowsLinear = !isPixelFormatInteger;

		if (openGlBackend) {
			this.mainTexture = GlStateManager._genTexture();
			this.altTexture = GlStateManager._genTexture();
			this.mainGpuTexture = null;
			this.altGpuTexture = null;
			this.mainGpuTextureView = null;
			this.altGpuTextureView = null;

			setupTexture(mainTexture, builder.width, builder.height, !isPixelFormatInteger, false);
			setupTexture(altTexture, builder.width, builder.height, !isPixelFormatInteger, true);

			// Clean up after ourselves
			// This is strictly defensive to ensure that other buggy code does not tamper with our textures.
			GlStateManager._bindTexture(0);
		} else {
			this.mainTexture = 0;
			this.altTexture = 0;
			this.mainGpuTexture = createGpuTexture("main");
			this.altGpuTexture = createGpuTexture("alt");
			this.mainGpuTextureView = RenderSystem.getDevice().createTextureView(mainGpuTexture);
			this.altGpuTextureView = RenderSystem.getDevice().createTextureView(altGpuTexture);
		}
	}

	public static Builder builder() {
		return new Builder();
	}

	private void setupTexture(int texture, int width, int height, boolean allowsLinear, boolean alt) {
		resizeTexture(texture, width, height, alt);

		IrisRenderSystem.texParameteri(texture, GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, allowsLinear ? GL11C.GL_LINEAR : GL11C.GL_NEAREST);
		IrisRenderSystem.texParameteri(texture, GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, allowsLinear ? GL11C.GL_LINEAR : GL11C.GL_NEAREST);
		IrisRenderSystem.texParameteri(texture, GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL13C.GL_CLAMP_TO_EDGE);
		IrisRenderSystem.texParameteri(texture, GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL13C.GL_CLAMP_TO_EDGE);
	}

	private void resizeTexture(int texture, int width, int height, boolean alt) {
		IrisRenderSystem.texImage2D(texture, GL11C.GL_TEXTURE_2D, 0, internalFormat.getGlFormat(), width, height, 0, format.getGlFormat(), type.getGlFormat(), NULL_BUFFER);

		if (name != null) {
			GLDebug.nameObject(GL43C.GL_TEXTURE, texture, name + " " + (alt ? "alt" : "main"));
		}
	}

	private GpuTexture createGpuTexture(String attachment) {
		int usage = GpuTexture.USAGE_TEXTURE_BINDING
			| GpuTexture.USAGE_RENDER_ATTACHMENT
			| GpuTexture.USAGE_COPY_SRC
			| GpuTexture.USAGE_COPY_DST;
		int mipLevels = 32 - Integer.numberOfLeadingZeros(Math.max(width, height));
		String label = name == null ? null : name + " " + attachment;
		return RenderSystem.getDevice().createTexture(label, usage,
			GpuTextureFormats.toGpuFormat(internalFormat), width, height, 1, mipLevels);
	}

	private void recreateGpuTextures() {
		closeGpuTextures();
		mainGpuTexture = createGpuTexture("main");
		altGpuTexture = createGpuTexture("alt");
		mainGpuTextureView = RenderSystem.getDevice().createTextureView(mainGpuTexture);
		altGpuTextureView = RenderSystem.getDevice().createTextureView(altGpuTexture);
	}

	private void closeGpuTextures() {
		if (mainGpuTextureView != null) {
			mainGpuTextureView.close();
			mainGpuTextureView = null;
		}
		if (altGpuTextureView != null) {
			altGpuTextureView.close();
			altGpuTextureView = null;
		}
		if (mainGpuTexture != null) {
			mainGpuTexture.close();
			mainGpuTexture = null;
		}
		if (altGpuTexture != null) {
			altGpuTexture.close();
			altGpuTexture = null;
		}
	}

	void resize(Vector2i textureScaleOverride) {
		this.resize(textureScaleOverride.x, textureScaleOverride.y);
	}

	// Package private, call CompositeRenderTargets#resizeIfNeeded instead.
	void resize(int width, int height) {
		requireValid();

		this.width = width;
		this.height = height;

		if (openGlBackend) {
			resizeTexture(mainTexture, width, height, false);
			resizeTexture(altTexture, width, height, true);
		} else {
			recreateGpuTextures();
		}
	}

	public InternalTextureFormat getInternalFormat() {
		return internalFormat;
	}

	public int getMainTexture() {
		requireValid();
		if (!openGlBackend) {
			throw new IllegalStateException("This render target is not backed by OpenGL textures");
		}
		return mainTexture;
	}

	public GpuTexture getMainGpuTexture() {
		requireValid();
		return mainGpuTexture;
	}

	public GpuTexture getAltGpuTexture() {
		requireValid();
		return altGpuTexture;
	}

	public GpuTextureView getMainGpuTextureView() {
		requireValid();
		return mainGpuTextureView;
	}

	public GpuTextureView getAltGpuTextureView() {
		requireValid();
		return altGpuTextureView;
	}

	/**
	 * Returns the backend-independent view for the selected side of this
	 * ping-pong render target. This is available only when the target was
	 * allocated through the non-OpenGL GPU resource path.
	 */
	public GpuTextureView getGpuTextureView(boolean alt) {
		requireValid();
		if (openGlBackend) {
			throw new IllegalStateException("This render target is backed by OpenGL textures");
		}
		return alt ? altGpuTextureView : mainGpuTextureView;
	}

	/**
	 * Gets a cached backend-independent sampler matching this target's current
	 * filtering and mipmap state.
	 */
	public GpuSampler getGpuSampler(boolean alt) {
		requireValid();
		if (openGlBackend) {
			throw new IllegalStateException("This render target is backed by OpenGL textures");
		}

		boolean mipmapped = alt ? mipmapsOnAlt : mipmapsOnMain;
		FilterMode filter = allowsLinear ? FilterMode.LINEAR : FilterMode.NEAREST;
		return RenderSystem.getSamplerCache().getSampler(
			AddressMode.CLAMP_TO_EDGE,
			AddressMode.CLAMP_TO_EDGE,
			filter,
			filter,
			mipmapped
		);
	}

	public int getAltTexture() {
		requireValid();
		if (!openGlBackend) {
			throw new IllegalStateException("This render target is not backed by OpenGL textures");
		}
		return altTexture;
	}

	public int getWidth() {
		return width;
	}

	public int getHeight() {
		return height;
	}

	public void destroy() {
		requireValid();
		isValid = false;

		if (openGlBackend) {
			GlStateManager._deleteTexture(mainTexture);
			GlStateManager._deleteTexture(altTexture);
		} else {
			closeGpuTextures();
		}
	}

	private void requireValid() {
		if (!isValid) {
			throw new IllegalStateException("Attempted to use a deleted composite render target");
		}
	}

	public GlSampler getAltSampler() {
		if (mipmapsOnAlt) {
			return allowsLinear ? GlSampler.MIPPED_LINEAR : GlSampler.MIPPED_NEAREST;
		}
		return allowsLinear ? GlSampler.LINEAR : GlSampler.NEAREST;
	}

	public GlSampler getMainSampler() {
		if (mipmapsOnMain) {
			return allowsLinear ? GlSampler.MIPPED_LINEAR : GlSampler.MIPPED_NEAREST;
		}
		return allowsLinear ? GlSampler.LINEAR : GlSampler.NEAREST;
	}

	public void turnOnMips(boolean alt) {
		if (alt) {
			this.mipmapsOnAlt = true;
		} else {
			this.mipmapsOnMain = true;
		}
	}

	public void turnOffMips(boolean alt) {
		if (alt) {
			this.mipmapsOnAlt = false;
		} else {
			this.mipmapsOnMain = false;
		}
	}

	public static class Builder {
		private InternalTextureFormat internalFormat = InternalTextureFormat.RGBA8;
		private int width = 0;
		private int height = 0;
		private PixelFormat format = PixelFormat.RGBA;
		private PixelType type = PixelType.UNSIGNED_BYTE;
		private String name = null;

		private Builder() {
			// No-op
		}

		public Builder setName(String name) {
			this.name = name;

			return this;
		}

		public Builder setInternalFormat(InternalTextureFormat format) {
			this.internalFormat = format;

			return this;
		}

		public Builder setDimensions(int width, int height) {
			if (width <= 0) {
				throw new IllegalArgumentException("Width must be greater than zero");
			}

			if (height <= 0) {
				throw new IllegalArgumentException("Height must be greater than zero");
			}

			this.width = width;
			this.height = height;

			return this;
		}

		public Builder setPixelFormat(PixelFormat pixelFormat) {
			this.format = pixelFormat;

			return this;
		}

		public Builder setPixelType(PixelType pixelType) {
			this.type = pixelType;

			return this;
		}

		public RenderTarget build() {
			return new RenderTarget(this);
		}
	}
}
