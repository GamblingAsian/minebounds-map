package io.github.mineboundsmap.core;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * The land behind the site's map: one square column for every 2x2 blocks, with its height and color. Column 0 is the
 * north-west corner, at block (left, north). Unpacked from the file that the site's map page loads.
 */
public final class Ground {
	/** The height of a column with nothing in it, and of the underside of a column with no room below it. */
	static final int NONE = -10_000;
	/** Columns per side of a square that can be skipped at once. */
	static final int SQUARE = 8;

	static final int WATER = 4;
	static final int SHORE = 8;
	static final int FOREST = 16;
	static final int LAVA = 32;
	/** Whether a tree crown stands on a trunk here. */
	static final int TRUNK = 64;

	/** Where the file is and how large the land is, as the site's script says, with the tables that decode the file. */
	public record Info(String path, int columns, int rows, int left, int north,
			float[] cliffs, float[] thick, float[] crowns, float[] roofs) {
		private static final Pattern FILE = Pattern.compile("ground\\.[\\w-]+\\.bin");

		static Info read(String script, int columns, int rows, int left, int north) {
			Matcher file = FILE.matcher(script);

			if (!file.find()) {
				throw new IllegalArgumentException("The script does not name the ground's file");
			}

			return new Info("/_nuxt/" + file.group(), columns, rows, left, north, table(script, "CLIFF_PAL", 28 * 3),
					table(script, "THICK_LUT", 16), table(script, "TREE_THICK4", 4), table(script, "STRUCT_THICK4", 4));
		}

		/** The numbers in a table of the site's shader: name[size] = type[size](numbers). */
		private static float[] table(String script, String name, int size) {
			Matcher table = Pattern.compile(name + "\\[\\d+]\\s*=\\s*\\w+\\[\\d+]\\(([^;]*)\\);").matcher(script);

			if (!table.find()) {
				throw new IllegalArgumentException("The script has no " + name);
			}

			float[] numbers = new float[size];
			// Not the 3 in "vec3".
			Matcher number = Pattern.compile("(?<![\\w.])\\d+(?:\\.\\d*)?").matcher(table.group(1));

			for (int i = 0; i < size; i++) {
				if (!number.find()) {
					throw new IllegalArgumentException(name + " has only " + i + " numbers");
				}

				numbers[i] = Float.parseFloat(number.group());
			}

			return numbers;
		}
	}

	final int columns;
	final int rows;
	final int left;
	final int north;
	/** The highest top. */
	final int highest;
	/** Where the sides around the land end: just under the sea, the most common height of water. */
	final int bottom;
	/** By row and column: the height of the top, the underside of a crown or roof, and the floor below that. */
	final short[] top;
	final float[] underside;
	final short[] floor;
	final byte[] flags;
	/** RGB. */
	final int[] color;
	/** Which of the rock colors the sides and the floor have. */
	final byte[] cliff;
	final byte[] floorCliff;
	final int[] cliffs;
	/** The highest top in each square. */
	final short[] squares;
	final int squareColumns;

	private Ground(Info info, byte[] file) {
		columns = info.columns();
		rows = info.rows();
		left = info.left();
		north = info.north();
		int size = columns * rows;
		top = new short[size];
		underside = new float[size];
		floor = new short[size];
		flags = new byte[size];
		color = new int[size];
		cliff = new byte[size];
		floorCliff = new byte[size];
		squareColumns = (columns + SQUARE - 1) / SQUARE;
		squares = new short[squareColumns * ((rows + SQUARE - 1) / SQUARE)];
		java.util.Arrays.fill(squares, (short) NONE);
		cliffs = new int[info.cliffs().length / 3];

		for (int i = 0; i < cliffs.length; i++) {
			cliffs[i] = Math.round(info.cliffs()[i * 3] * 255) << 16 | Math.round(info.cliffs()[i * 3 + 1] * 255) << 8
					| Math.round(info.cliffs()[i * 3 + 2] * 255);
		}

		int highest = NONE;
		int[] seas = new int[1024];

		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < columns; column++) {
				int i = row * columns + column;
				// Three parts, each with three bytes for a column. In the last one, four columns share them.
				int a = file[i * 3] & 255;
				int b = file[i * 3 + 1] & 255;
				int c = file[i * 3 + 2] & 255;
				int under = (size * 2 + (row / 2) * (columns / 2) + column / 2) * 3;
				int underA = file[under] & 255;
				int underB = file[under + 1] & 255;
				int underC = file[under + 2] & 255;
				int height = height(a, b);
				top[i] = (short) height;
				flags[i] = (byte) (b & (WATER | SHORE | FOREST | LAVA) | c & TRUNK);
				int at = (size + i) * 3;
				color[i] = (file[at] & 255) << 16 | (file[at + 1] & 255) << 8 | file[at + 2] & 255;
				cliff[i] = (byte) Math.min(c & 31, cliffs.length - 1);
				floorCliff[i] = (byte) Math.min(underC & 31, cliffs.length - 1);
				floor[i] = (short) height(underA, underB);
				boolean forest = (b & FOREST) != 0;
				underside[i] = NONE;

				if ((c & 32) != 0 && (b & WATER) == 0 && floor[i] != NONE && height - floor[i] >= (forest ? 4.5 : 2.5)) {
					int kind = c >> 7 & 1 | (b >> 6 & 1) << 1;
					float thick = forest ? info.crowns()[kind] : kind == 0 ? info.thick()[underB >> 3 & 15] : info.roofs()[kind];
					underside[i] = Math.max(floor[i] + (forest ? 2.5F : 0.5F), height - thick);
				}

				int square = row / SQUARE * squareColumns + column / SQUARE;
				squares[square] = (short) Math.max(squares[square], height);
				highest = Math.max(highest, height);

				if (height != NONE && (b & WATER) != 0) {
					seas[height + 63]++;
				}
			}
		}

		this.highest = highest;
		int sea = 0;

		for (int i = 1; i < seas.length; i++) {
			sea = seas[i] > seas[sea] ? i : sea;
		}

		bottom = seas[sea] == 0 ? NONE : sea - 63 - 1;
	}

	private static int height(int low, int high) {
		int stored = low | (high & 3) << 8;
		return stored == 0 ? NONE : stored - 63;
	}

	public static Ground read(Info info, byte[] file) throws IOException {
		byte[] data;

		try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(file))) {
			data = in.readAllBytes();
		}

		if (data.length < info.columns() * info.rows() / 4 * 27) {
			throw new IOException("The ground's file is too short: " + data.length);
		}

		return new Ground(info, data);
	}

	/** The height of the top, or NONE outside the land. */
	int top(int column, int row) {
		return column < 0 || row < 0 || column >= columns || row >= rows ? NONE : top[row * columns + column];
	}
}
