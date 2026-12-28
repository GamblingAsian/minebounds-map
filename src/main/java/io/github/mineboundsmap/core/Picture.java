package io.github.mineboundsmap.core;

import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** An image as ARGB pixels, row by row. */
public record Picture(int width, int height, int[] pixels) {
	/** Minecraft cannot read WebP itself. */
	public static Picture readWebp(byte[] file) throws IOException {
		ImageReader reader = new WebPImageReaderSpi().createReaderInstance(null);

		try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
			reader.setInput(in);
			return of(reader.read(0));
		} finally {
			reader.dispose();
		}
	}

	public static Picture readPng(byte[] file) throws IOException {
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(file));

		if (image == null) {
			throw new IOException("Not an image");
		}

		return of(image);
	}

	private static Picture of(BufferedImage image) {
		int width = image.getWidth();
		int height = image.getHeight();
		return new Picture(width, height, image.getRGB(0, 0, width, height, null, 0, width));
	}

	/** Half the size, rounded down. Each pixel is the average of four, not counting see-through ones. */
	public Picture half() {
		int w = Math.max(1, width / 2);
		int h = Math.max(1, height / 2);
		int[] out = new int[w * h];

		for (int y = 0; y < h; y++) {
			int row = y * 2 * width;
			int below = Math.min(y * 2 + 1, height - 1) * width;

			for (int x = 0; x < w; x++) {
				int left = x * 2;
				int right = Math.min(left + 1, width - 1);
				out[y * w + x] = average(pixels[row + left], pixels[row + right], pixels[below + left], pixels[below + right]);
			}
		}

		return new Picture(w, h, out);
	}

	private static int average(int a, int b, int c, int d) {
		int wa = a >>> 24;
		int wb = b >>> 24;
		int wc = c >>> 24;
		int wd = d >>> 24;
		int alpha = wa + wb + wc + wd;

		if (alpha == 0) {
			return 0;
		}

		int color = 0;

		for (int shift = 0; shift <= 16; shift += 8) {
			int sum = (a >> shift & 255) * wa + (b >> shift & 255) * wb + (c >> shift & 255) * wc + (d >> shift & 255) * wd;
			color |= sum / alpha << shift;
		}

		return alpha / 4 << 24 | color;
	}
}
