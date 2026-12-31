package io.github.mineboundsmap.core;

/**
 * Where blocks are in the world map picture. The picture looks north-east and 35 degrees down on the world, at one
 * pixel per block, so east is to the upper right and south is to the lower right. left and top are the position of
 * the picture's own corner; width and height are its size.
 */
public record MapView(int left, int top, int width, int height) {
	/** The picture on minebounds.com on 2026-12-28. The site's own numbers are used when they can be read. */
	public static final MapView DEFAULT = new MapView(-1980, -1094, 4097, 2231);

	static final double DIAGONAL = Math.sqrt(0.5);
	private static final double PITCH = Math.toRadians(35);
	static final double DOWN = DIAGONAL * Math.sin(PITCH);
	/** Heights are drawn at 55% of their real size. */
	static final double UP = 0.55 * Math.cos(PITCH);

	/** Pixels from the left edge of the picture. */
	public double x(double blockX, double blockZ) {
		return (blockX + blockZ) * DIAGONAL - left;
	}

	/** Pixels from the top edge of the picture. */
	public double y(double blockX, double blockY, double blockZ) {
		return (blockZ - blockX) * DOWN - blockY * UP - top;
	}

	/** The block at this height and spot of the picture: x and z. */
	public double[] block(double pictureX, double pictureY, double blockY) {
		double sum = (pictureX + left) / DIAGONAL;
		double difference = (pictureY + top + blockY * UP) / DOWN;
		return new double[] {(sum - difference) / 2, (sum + difference) / 2};
	}

	public boolean contains(double pictureX, double pictureY) {
		return pictureX >= 0 && pictureY >= 0 && pictureX < width && pictureY < height;
	}

	/** Which way a player with this yaw faces in the picture, in radians clockwise from straight up. */
	public static double heading(double yaw) {
		double east = -Math.sin(Math.toRadians(yaw));
		double south = Math.cos(Math.toRadians(yaw));
		return Math.atan2((east + south) * DIAGONAL, (east - south) * DOWN);
	}
}
