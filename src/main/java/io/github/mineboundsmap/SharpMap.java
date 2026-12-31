package io.github.mineboundsmap;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.mineboundsmap.core.Painter;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import net.minecraft.client.Minecraft;

/**
 * Draws the part of the map that is in the window at the window's own sharpness, in the background. Until that is done,
 * the last one is moved and scaled along with the map. Only used on the render thread, except for the drawing itself.
 */
final class SharpMap {
	/** What is in the window: its corner in the site's picture, the size of a screen pixel there, and its size in screen pixels. */
	private record Window(double left, double top, double step, int width, int height) { }

	/** A window with some more around it, for when the map moves. samples lines of sight across each pixel. */
	private record Drawing(Window window, int border, int samples) {
		double left() {
			return window.left - border * window.step;
		}

		double top() {
			return window.top - border * window.step;
		}

		int width() {
			return window.width + 2 * border;
		}

		int height() {
			return window.height + 2 * border;
		}
	}

	/** Smooth edges need more than one line of sight for each pixel, but the first drawing has to be quick. */
	private static final int BEST = 2;
	/** Leaves half of the processor to the game. */
	private static final ForkJoinPool POOL = new ForkJoinPool(Math.max(1, Runtime.getRuntime().availableProcessors() / 2), pool -> {
		ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
		thread.setName("mineboundsmap-draw-" + thread.getPoolIndex());
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	}, null, false);

	private final Painter painter;
	private int[] pixels = new int[0];
	private NativeImage image;
	private GpuTextureView texture;
	/** What the texture shows, or null. */
	private Drawing shown;
	/** What is being drawn, or null. */
	private Drawing running;
	private volatile boolean stop;
	private volatile boolean failed;

	SharpMap(Painter painter) {
		this.painter = painter;
	}

	/** Tells what is in the window now. Starts a drawing if there is not one of it yet. */
	void update(double left, double top, double step, int width, int height) {
		Window window = new Window(left, top, step, width, height);

		if (running != null) {
			// A quick one is worth finishing even if the map moved on.
			if (running.samples == BEST && !running.window.equals(window)) {
				stop = true;
			}

			return;
		}

		if (failed || width <= 0 || height <= 0) {
			return;
		}

		boolean moved = shown == null || !shown.window.equals(window);

		if (moved || shown.samples < BEST) {
			start(new Drawing(window, Math.max(width, height) / 16, moved ? 1 : BEST));
		}
	}

	private void start(Drawing drawing) {
		running = drawing;
		stop = false;
		POOL.execute(() -> {
			boolean done = false;

			try {
				int size = drawing.width() * drawing.height();

				if (pixels.length != size) {
					pixels = new int[size];
				}

				painter.paint(pixels, drawing.width(), drawing.height(), drawing.left(), drawing.top(), drawing.window.step,
						drawing.samples, () -> stop);

				if (!stop) {
					fill(drawing.width(), drawing.height());
					done = true;
				}
			} catch (Throwable e) {
				WorldMapClient.LOGGER.warn("Could not draw the map", e);
				failed = true;
			}

			boolean ready = done;
			Minecraft.getInstance().execute(() -> finish(drawing, ready));
		});
	}

	/** Copies the pixels to an image that can go to the graphics card. */
	private void fill(int width, int height) {
		if (image == null || image.getWidth() != width || image.getHeight() != height) {
			if (image != null) {
				image.close();
				image = null;
			}

			image = new NativeImage(width, height, false);
		}

		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				image.setPixel(x, y, pixels[y * width + x]);
			}
		}
	}

	private void finish(Drawing drawing, boolean ready) {
		running = null;

		if (!ready) {
			return;
		}

		try {
			if (texture == null || shown.width() != drawing.width() || shown.height() != drawing.height()) {
				GpuTextureView old = texture;
				texture = WorldMap.upload("MineBounds sharp map", List.of(image));

				if (old != null) {
					old.close();
					old.texture().close();
				}
			} else {
				WorldMap.write(texture.texture(), List.of(image));
			}

			shown = drawing;
		} catch (RuntimeException e) {
			WorldMapClient.LOGGER.warn("Could not show the sharp map", e);
			failed = true;
		}
	}

	/** The block at this spot of the picture, or null. */
	double[] spot(double pictureX, double pictureY) {
		return painter.spot(pictureX, pictureY);
	}

	/** Null until the first drawing is done. */
	GpuTextureView texture() {
		return texture;
	}

	double left() {
		return shown.left();
	}

	double top() {
		return shown.top();
	}

	double step() {
		return shown.window.step;
	}

	int width() {
		return shown.width();
	}

	int height() {
		return shown.height();
	}

	/** Whether the texture shows all of this part of the site's picture. */
	boolean covers(double left, double top, double right, double bottom) {
		return shown != null && left() <= left && top() <= top && left() + width() * step() >= right && top() + height() * step() >= bottom;
	}

	/** Whether this is as good as it gets for what is in the window. For the in-game test. */
	boolean finished() {
		return failed || running == null && shown != null && shown.samples == BEST;
	}

	boolean works() {
		return !failed && shown != null;
	}
}
