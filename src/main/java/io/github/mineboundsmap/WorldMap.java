package io.github.mineboundsmap;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.mineboundsmap.core.MapView;
import io.github.mineboundsmap.core.Picture;
import io.github.mineboundsmap.core.Place;
import io.github.mineboundsmap.core.SiteScript;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** The map that is on the graphics card, or how far it is. Only used on the render thread. */
final class WorldMap {
	enum State { NONE, LOADING, READY, FAILED }

	private static final int LEVELS = 5;

	static State state = State.NONE;
	static MapView view = MapView.DEFAULT;
	static List<Place> places = List.of();
	static GpuTextureView texture;
	/** False when the picture has a new size and the site did not tell where it is now. An arrow would be wrong. */
	static boolean placed;

	private WorldMap() { }

	/** Gets the map the first time it is opened, and again after a failure. */
	static void load() {
		if (state == State.LOADING || state == State.READY) {
			return;
		}

		state = State.LOADING;
		Thread thread = new Thread(() -> {
			try {
				SiteScript script = MapSite.script();
				Picture picture = MapSite.picture();
				List<NativeImage> levels = levels(picture);
				Minecraft.getInstance().execute(() -> show(levels, script));
			} catch (Exception | LinkageError e) {
				WorldMapClient.LOGGER.warn("Could not load the world map", e);
				Minecraft.getInstance().execute(() -> state = State.FAILED);
			}
		}, "mineboundsmap-load");
		thread.setDaemon(true);
		thread.start();
	}

	/** The picture and smaller copies of it, which keep it smooth when zoomed out. */
	static List<NativeImage> levels(Picture picture) {
		List<NativeImage> levels = new ArrayList<>();

		for (int level = 0; level < LEVELS; level++) {
			NativeImage image = new NativeImage(picture.width(), picture.height(), false);
			levels.add(image);

			for (int y = 0; y < picture.height(); y++) {
				for (int x = 0; x < picture.width(); x++) {
					image.setPixel(x, y, picture.pixels()[y * picture.width() + x]);
				}
			}

			picture = picture.half();
		}

		return levels;
	}

	/** Closes the images. script may be null. */
	static void show(List<NativeImage> levels, SiteScript script) {
		try {
			int width = levels.getFirst().getWidth();
			int height = levels.getFirst().getHeight();
			GpuTexture gpu = RenderSystem.getDevice().createTexture("MineBounds world map",
					GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, levels.size());
			CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

			for (int level = 0; level < levels.size(); level++) {
				levels.get(level).writeToGpuTexture(encoder, gpu, level, 0, 0, 0);
			}

			view = script == null ? MapView.DEFAULT : script.view();
			placed = view.width() == width && view.height() == height;

			if (!placed) {
				WorldMapClient.LOGGER.warn("The map is {}x{}, but its position is known for {}", width, height, view);
				view = new MapView(0, 0, width, height);
			}

			places = script == null || !placed ? List.of() : script.places();
			texture = RenderSystem.getDevice().createTextureView(gpu);
			state = State.READY;
			WorldMapClient.LOGGER.info("World map ready: {}, {} places", view, places.size());
		} catch (RuntimeException e) {
			WorldMapClient.LOGGER.warn("Could not show the world map", e);
			state = State.FAILED;
		} finally {
			levels.forEach(NativeImage::close);
		}
	}
}
