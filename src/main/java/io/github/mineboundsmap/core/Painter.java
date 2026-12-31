package io.github.mineboundsmap.core;

import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

/**
 * Draws the ground as it looks in the site's picture, but sharp at any size. Every pixel follows a line of sight,
 * which goes north-east and down, to the first thing in its way.
 */
public final class Painter {
	/** Going one block east and one north along the line of sight, it goes down this many blocks. */
	private static final double FALL = 2 * MapView.DOWN / MapView.UP;
	/** Towards the sun, in columns, for each step, and up in blocks. */
	private static final double SUN_X = -0.91;
	private static final double SUN_Z = -0.42;
	private static final double SUN_UP = 3.8;
	private static final int SUN_STEPS = 10;

	private final Ground ground;
	private final MapView view;

	public Painter(Ground ground, MapView view) {
		this.ground = ground;
		this.view = view;
	}

	/**
	 * Fills pixels, as ARGB rows, with the part of the picture that starts at left, top. step is the size of a pixel in
	 * pixels of the site's picture. Averages samples x samples lines of sight for each pixel. Runs on the fork
	 * join pool that it is called from. When stop says so, the rest is left as it was.
	 */
	public void paint(int[] pixels, int width, int height, double left, double top, double step, int samples, BooleanSupplier stop) {
		IntStream.range(0, height).parallel().forEach(y -> {
			if (stop.getAsBoolean()) {
				return;
			}

			for (int x = 0; x < width; x++) {
				int alpha = 0;
				int red = 0;
				int green = 0;
				int blue = 0;

				for (int s = 0; s < samples * samples; s++) {
					int color = look(left + (x + (s % samples + 0.5) / samples) * step, top + (y + (s / samples + 0.5) / samples) * step);

					if (color != 0) {
						alpha++;
						red += color >> 16 & 255;
						green += color >> 8 & 255;
						blue += color & 255;
					}
				}

				pixels[y * width + x] = alpha == 0 ? 0 : alpha * 255 / (samples * samples) << 24
						| red / alpha << 16 | green / alpha << 8 | blue / alpha;
			}
		});
	}

	/** The block x, y and z of the land at this spot of the picture, or null where there is none. Takes crowns and roofs as land. */
	public double[] spot(double pictureX, double pictureY) {
		double y = ground.highest + 1;
		double sum = (pictureX + view.left()) / MapView.DIAGONAL;
		double difference = (pictureY + view.top() + y * MapView.UP) / MapView.DOWN;
		double x = ((sum - difference) / 2 - ground.left) / 2;
		double z = ((sum + difference) / 2 - ground.north) / 2;
		double in = Math.max(0, Math.max(-x, z - ground.rows + 1e-9));
		int column = (int) Math.floor(x + in);
		int row = (int) Math.floor(z - in);

		while (column < ground.columns && row >= 0) {
			boolean west = column + 1 - x < z - row;
			double out = west ? column + 1 - x : z - row;
			int top = ground.top(column, row);

			if (top != Ground.NONE && y - out * FALL * 2 <= top) {
				double yIn = y - in * FALL * 2;

				if (yIn < ground.bottom && yIn <= top) {
					return null;
				}

				// On the top, or in the middle of the column whose side this is.
				double at = (y - top) / (FALL * 2);
				boolean onTop = yIn > top;
				return new double[] {ground.left + 2 * (onTop ? x + at : column + 0.5), top, ground.north + 2 * (onTop ? z - at : row + 0.5)};
			}

			in = out;

			if (west) {
				column++;
			} else {
				row--;
			}
		}

		return null;
	}

	/** The color at this spot of the picture, or 0 where there is no land. */
	private int look(double pictureX, double pictureY) {
		// Start just above everything. x + z and z - x follow from the spot in the picture.
		double y = ground.highest + 1;
		double sum = (pictureX + view.left()) / MapView.DIAGONAL;
		double difference = (pictureY + view.top() + y * MapView.UP) / MapView.DOWN;
		// From here on in columns, from the land's north-west corner.
		double x = ((sum - difference) / 2 - ground.left) / 2;
		double z = ((sum + difference) / 2 - ground.north) / 2;
		double fall = FALL * 2;
		// Skip what is before the land: it only goes east and north.
		double skip = Math.max(0, Math.max(-x, z - ground.rows + 1e-9));
		int column = (int) Math.floor(x + skip);
		int row = (int) Math.floor(z - skip);
		double in = skip;
		// Whether it came into the column through its west side or its south side.
		boolean west = -x >= z - ground.rows;

		while (column < ground.columns && row >= 0) {
			if (column < 0 || row >= ground.rows) {
				// Rounding at the edge.
				column = Math.max(column, 0);
				row = Math.min(row, ground.rows - 1);
			}

			int squareColumn = column / Ground.SQUARE;
			int squareRow = row / Ground.SQUARE;
			double outEast = (squareColumn + 1) * Ground.SQUARE - x;
			double outNorth = z - squareRow * Ground.SQUARE;
			double out = Math.min(outEast, outNorth);

			if (y - out * fall > ground.squares[squareRow * ground.squareColumns + squareColumn]) {
				west = outEast < outNorth;
				in = out;
				column = west ? (squareColumn + 1) * Ground.SQUARE : (int) Math.floor(x + out);
				row = west ? (int) Math.floor(z - out) : squareRow * Ground.SQUARE - 1;
				continue;
			}

			outEast = column + 1 - x;
			outNorth = z - row;
			out = Math.min(outEast, outNorth);
			int i = row * ground.columns + column;
			int top = ground.top[i];
			double yIn = y - in * fall;
			double yOut = y - out * fall;

			if (top != Ground.NONE && yOut <= top) {
				if (yIn < ground.bottom && yIn <= top && (west ? ground.top(column - 1, row) : ground.top(column, row + 1)) == Ground.NONE) {
					return 0;
				}

				float underside = ground.underside[i];

				if (yIn >= underside) {
					if (yIn > top) {
						double t = (y - top) / fall;
						return top(i, column, row, x + t, z - t, top);
					}

					return side(i, column, row, x + in, z - in, yIn, west);
				}

				int floor = ground.floor[i];

				if ((ground.flags[i] & Ground.TRUNK) != 0 && yIn > floor) {
					// A trunk, a little narrower than its column.
					double enter = Math.max(in, Math.max(column + 0.15 - x, z - row - 0.85));
					double leave = Math.min(out, Math.min(column + 0.85 - x, z - row - 0.15));
					double at = y - enter * fall;

					if (enter < leave && at > floor) {
						double shade = 0.55 + 0.35 * Math.clamp((underside - at) / 5, 0, 1);
						return color(column + 0.15 - x > z - row - 0.85 ? 0x6B4A2E : 0x46301F, shade, shade, shade);
					}
				}

				if (yOut <= floor) {
					boolean onTop = yIn > floor;
					double shade = onTop ? 0.62 : west ? 0.6 : 0.45;
					return color(ground.cliffs[ground.floorCliff[i]], shade, shade, shade * 1.06);
				}
			}

			in = out;
			west = outEast < outNorth;

			if (west) {
				column++;
			} else {
				row--;
			}
		}

		return 0;
	}

	private int top(int i, int column, int row, double x, double z, int top) {
		int flags = ground.flags[i];
		// Where in the column, from 0 to 1, going east and south.
		double east = x - column;
		double south = z - row;
		double sun = sun(x, z, top + 0.6);

		if ((flags & Ground.LAVA) != 0) {
			double glow = 0.94 + 0.06 * noise(column, row);
			return color(0xFA7D22, glow, glow, glow);
		}

		if ((flags & Ground.WATER) != 0) {
			double light = 0.7 + 0.3 * sun;

			if ((flags & Ground.SHORE) != 0) {
				int sideX = east < 0.5 ? -1 : 1;
				int sideZ = south < 0.5 ? -1 : 1;

				if (land(column + sideX, row) || land(column, row + sideZ) || land(column + sideX, row + sideZ)) {
					return color(0xE4EEEC, light, light, light);
				}

				light *= 1.12;
			}

			return color(ground.color[i], light * 0.8, light * 0.81, light * 0.83);
		}

		int toNorth = ground.top(column, row - 1);
		int toSouth = ground.top(column, row + 1);
		int toWest = ground.top(column - 1, row);
		int toEast = ground.top(column + 1, row);
		// Darker at the foot of what is higher.
		double light = 1 - foot(toNorth - top, south) - foot(toSouth - top, 1 - south) - foot(toWest - top, east) - foot(toEast - top, 1 - east);
		light = Math.max(light, 0.6);
		// Slopes that face the sun are lighter.
		int slope = Math.clamp(toEast - toWest, -8, 8) + Math.clamp(toSouth - toNorth, -8, 8);
		light *= Math.clamp(1 - slope * 0.022, 0.87, 1.1);

		if ((flags & Ground.FOREST) != 0) {
			light *= 0.95 + 0.1 * noise(column / 5, row / 5);
		} else {
			light *= 0.98 + 0.04 * noise(column, row);
		}

		// A thin light edge above a drop that faces the sun, and a dark one above the others.
		if (toWest < top - 2 && east < 0.15 || toNorth < top - 2 && south < 0.15) {
			light *= 1.08;
		} else if (toEast < top - 2 && east > 0.87 || toSouth < top - 2 && south > 0.87) {
			light *= 0.89;
		}

		return color(ground.color[i], light * (0.66 + 0.41 * sun), light * (0.66 + 0.37 * sun), light * (0.72 + 0.23 * sun));
	}

	private static double foot(int higher, double distance) {
		return higher > 2 && distance < 0.5 ? 0.28 * (1 - distance * 2) : 0;
	}

	private int side(int i, int column, int row, double x, double z, double y, boolean west) {
		int flags = ground.flags[i];

		if ((flags & Ground.LAVA) != 0) {
			return 0xFFE8651C;
		}

		double below = ground.top[i] - y;
		boolean open = ground.underside[i] != Ground.NONE;
		boolean skin = (flags & Ground.WATER) != 0 || open || below < ((flags & Ground.FOREST) != 0 ? 5 : 2.4);
		double light = 1 - 0.24 * Math.min(below / 32, 1);

		if (open && y < ground.underside[i] + 1.2) {
			light *= 0.8;
		} else if (!skin && Math.floorMod((int) Math.floor(y), 8) == 0) {
			// Layers in the rock.
			light *= 0.93;
		}

		int before = west ? ground.top(column - 1, row) : ground.top(column, row + 1);

		if (before != Ground.NONE) {
			light *= 0.76 + 0.24 * Math.clamp((y - before) / 4.5, 0, 1);
		}

		// The sun is in the west and north, so it never shines on a south side.
		double sun = west ? sun(x - 0.3, z, y) : 0;
		return color(skin ? ground.color[i] : ground.cliffs[ground.cliff[i]],
				light * (0.57 + 0.3 * sun), light * (0.55 + 0.27 * sun), light * (0.61 + 0.13 * sun));
	}

	/** From 0 in the shadow to 1 in the sun. */
	private double sun(double x, double z, double y) {
		double shadow = 0;

		for (int step = 1; step <= SUN_STEPS; step++) {
			double at = y + SUN_UP * step;

			if (at > ground.highest) {
				break;
			}

			int column = (int) Math.floor(x + SUN_X * step);
			int row = (int) Math.floor(z + SUN_Z * step);
			int top = ground.top(column, row);

			if (top - at > 0.25) {
				int i = row * ground.columns + column;

				if ((ground.flags[i] & Ground.WATER) == 0 && (at >= ground.underside[i] || at <= ground.floor[i])) {
					shadow = Math.max(shadow, Math.min((top - at) / 3.5, 1) * (1 - step * 0.07));
				}
			}
		}

		return 1 - shadow;
	}

	private boolean land(int column, int row) {
		return ground.top(column, row) != Ground.NONE && (ground.flags[row * ground.columns + column] & Ground.WATER) == 0;
	}

	/** Always the same number from 0 to 1 for the same spot. */
	private static double noise(int x, int z) {
		int hash = x * 374761393 + z * 668265263;
		hash = (hash ^ hash >>> 13) * 1274126177;
		return ((hash ^ hash >>> 16) & 1023) / 1023.0;
	}

	private static int color(int rgb, double red, double green, double blue) {
		int r = Math.min(255, (int) ((rgb >> 16 & 255) * red));
		int g = Math.min(255, (int) ((rgb >> 8 & 255) * green));
		int b = Math.min(255, (int) ((rgb & 255) * blue));
		return 0xFF000000 | r << 16 | g << 8 | b;
	}
}
