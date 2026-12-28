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
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;

/** The map that is on the graphics card, or how far it is. Only used on the render thread. */
final class WorldMap {
	enum State { NONE, LOADING, READY, FAILED }

	/** The part of the icon picture that holds one icon, from 0 to 1. A see-through copy is exactly half the picture lower. */
	record Icon(float left, float right, float bottom) { }

	/** The picture, its smaller copies, and the icons. */
	record Images(List<NativeImage> map, NativeImage icons, Map<String, Icon> where) {
		void close() {
			map.forEach(NativeImage::close);
			icons.close();
		}
	}

	private static final int LEVELS = 5;

	static State state = State.NONE;
	static MapView view = MapView.DEFAULT;
	static List<Place> places = List.of();
	static List<String> rarities = List.of();
	static GpuTextureView texture;
	/** The site's icons, side by side in one picture, and which one is where. */
	static GpuTextureView iconTexture;
	static Map<String, Icon> icons = Map.of();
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
				Images images = images(picture, script);
				Minecraft.getInstance().execute(() -> show(images, script));
			} catch (Exception | LinkageError e) {
				WorldMapClient.LOGGER.warn("Could not load the world map", e);
				Minecraft.getInstance().execute(() -> state = State.FAILED);
			}
		}, "mineboundsmap-load");
		thread.setDaemon(true);
		thread.start();
	}

	/** script may be null. */
	static Images images(Picture picture, SiteScript script) {
		// Smaller copies keep the map smooth when zoomed out.
		List<NativeImage> levels = new ArrayList<>();

		for (int level = 0; level < LEVELS; level++) {
			NativeImage image = new NativeImage(picture.width(), picture.height(), true);
			draw(picture, image, 0);
			levels.add(image);
			picture = picture.half();
		}

		Map<String, Picture> pictures = new TreeMap<>();

		if (script != null) {
			script.icons().forEach((name, file) -> {
				try {
					pictures.put(name, Picture.readPng(file));
				} catch (IOException e) {
					WorldMapClient.LOGGER.warn("Could not read the icon {}", name, e);
				}
			});
		}

		int width = 1;
		int height = 1;

		for (Picture icon : pictures.values()) {
			// One empty column between icons, so that they do not blend into each other.
			width += icon.width() + 1;
			height = Math.max(height, icon.height());
		}

		NativeImage icons = new NativeImage(width, height * 2, true);
		Map<String, Icon> where = new HashMap<>();
		int x = 0;

		for (var entry : pictures.entrySet()) {
			Picture icon = entry.getValue();
			draw(icon, icons, x);

			for (int px = 0; px < icon.width(); px++) {
				for (int py = 0; py < icon.height(); py++) {
					int color = icon.pixels()[py * icon.width() + px];
					icons.setPixel(x + px, height + py, (color >>> 24) / 4 << 24 | color & 0xFFFFFF);
				}
			}

			where.put(entry.getKey(), new Icon((float) x / width, (float) (x + icon.width()) / width, (float) icon.height() / height / 2));
			x += icon.width() + 1;
		}

		return new Images(levels, icons, where);
	}

	private static void draw(Picture picture, NativeImage image, int left) {
		for (int y = 0; y < picture.height(); y++) {
			for (int x = 0; x < picture.width(); x++) {
				image.setPixel(left + x, y, picture.pixels()[y * picture.width() + x]);
			}
		}
	}

	/** Closes the images. script may be null. */
	static void show(Images images, SiteScript script) {
		try {
			int width = images.map().getFirst().getWidth();
			int height = images.map().getFirst().getHeight();
			view = script == null ? MapView.DEFAULT : script.view();
			placed = view.width() == width && view.height() == height;

			if (!placed) {
				WorldMapClient.LOGGER.warn("The map is {}x{}, but its position is known for {}", width, height, view);
				view = new MapView(0, 0, width, height);
			}

			// From the top of the picture to the bottom, so that icons further down are in front.
			places = script == null || !placed ? List.of() : script.places().stream()
					.sorted(Comparator.comparingDouble(place -> view.y(place.x(), place.y(), place.z()))).toList();
			rarities = script == null ? List.of() : script.rarities();
			icons = images.where();
			texture = upload("MineBounds world map", images.map());
			iconTexture = upload("MineBounds map icons", List.of(images.icons()));
			state = State.READY;
			WorldMapClient.LOGGER.info("World map ready: {}, {} places, {} icons", view, places.size(), icons.size());
		} catch (RuntimeException e) {
			WorldMapClient.LOGGER.warn("Could not show the world map", e);
			state = State.FAILED;
		} finally {
			images.close();
		}
	}

	private static GpuTextureView upload(String name, List<NativeImage> levels) {
		GpuTexture gpu = RenderSystem.getDevice().createTexture(name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
				GpuFormat.RGBA8_UNORM, levels.getFirst().getWidth(), levels.getFirst().getHeight(), 1, levels.size());
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

		for (int level = 0; level < levels.size(); level++) {
			levels.get(level).writeToGpuTexture(encoder, gpu, level, 0, 0, 0);
		}

		return RenderSystem.getDevice().createTextureView(gpu);
	}
}
