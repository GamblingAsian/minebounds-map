package io.github.mineboundsmap;

import io.github.mineboundsmap.core.MapView;
import io.github.mineboundsmap.core.Picture;
import io.github.mineboundsmap.core.SiteScript;
import io.github.mineboundsmap.core.Versions;
import java.io.IOException;
import java.util.List;

/** Dependency-free checks, run by "gradle build". */
public final class CoreCheck {
	private CoreCheck() { }

	public static void main(String[] args) throws IOException {
		view();
		script();
		picture("/lossy.webp");
		picture("/lossless.webp");
		check(Versions.isNewer("1.10.0", "1.9.2") && !Versions.isNewer("1.0.0", "1.0.0"), "versions");
		System.out.println("All checks passed");
	}

	private static void view() {
		MapView view = MapView.DEFAULT;
		// Measured in the site's picture: the middle of Wardenfall, and the end of the pier at the Island of Isolation.
		near(view.x(21.5, 320.5), 2221.8, "spawn x");
		near(view.y(21.5, 121, 320.5), 1160.7, "spawn y");
		near(view.x(-412.1, 1229.2), 2557.8, "island x");
		near(view.y(-412.1, 68, 1229.2), 1729.1, "island y");
		check(view.contains(0, 0) && !view.contains(-1, 5) && !view.contains(5, 2231), "contains");
		// The picture looks north-east, so north-east is up and south-east is right.
		near(MapView.heading(-135), 0, "north-east");
		near(MapView.heading(-45), Math.PI / 2, "south-east");
		near(Math.abs(MapView.heading(45)), Math.PI, "south-west");
		near(MapView.heading(135), -Math.PI / 2, "north-west");
		// The arrow points at where a step forward ends up.
		double angle = MapView.heading(0);
		near(Math.atan2(view.x(0, 10) - view.x(0, 0), view.y(0, 0, 0) - view.y(0, 0, 10)), angle, "south");
	}

	private static void script() {
		check(SiteScript.scripts("<script src=\"/_nuxt/Ab-1_.js\"></script><link href=\"/_nuxt/x.css\"><a href=\"/_nuxt/Ab-1_.js\">")
				.equals(List.of("/_nuxt/Ab-1_.js")), "script names");
		check(SiteScript.read("const a={left:1,top:2,width:3,height:4}") == null, "a script without places");
		SiteScript read = SiteScript.read("const xe={left:-5,top:-6,width:70,height:80},b=[1],_e=JSON.parse(`["
				+ "{\"id\":\"x\",\"layer\":\"special\",\"type\":\"Special Mine\",\"name\":\"Delve\",\"x\":1,\"y\":2,\"z\":3},"
				+ "{\"id\":\"y\",\"layer\":\"hostile\",\"type\":\"Hostile Camp\",\"name\":\"Camp\",\"x\":1,\"y\":2,\"z\":3},"
				+ "{\"id\":\"z\",\"layer\":\"mines\",\"type\":\"Mine A\",\"name\":\"Amethyst Cavern\",\"x\":1.5,\"y\":2,\"z\":-3}"
				+ "]`),Te=[{name:\"more\"}];");
		check(read.view().equals(new MapView(-5, -6, 70, 80)), "view " + read.view());
		check(read.places().size() == 2 && read.places().get(0).name().equals("A · Amethyst Cavern")
				&& read.places().get(0).z() == -3 && read.places().get(1).name().equals("Delve"), "places " + read.places());
	}

	/** Red on the left, blue on the right, see-through at the bottom left. */
	private static void picture(String name) throws IOException {
		Picture picture;

		try (var in = CoreCheck.class.getResourceAsStream(name)) {
			picture = Picture.readWebp(in.readAllBytes());
		}

		check(picture.width() == 64 && picture.height() == 32, name + " size");

		for (Picture p : List.of(picture, picture.half())) {
			color(p.pixels()[p.width() * 2 + 2], 200, 40, 40, name);
			color(p.pixels()[p.width() * 3 - 3], 40, 60, 200, name);
			check(p.pixels()[p.width() * (p.height() - 2) + 2] >>> 24 == 0, name + " see-through");
		}

		Picture mixed = new Picture(2, 2, new int[] {0xFF204060, 0x00FFFFFF, 0xFF406080, 0x00FFFFFF}).half();
		check(mixed.width() == 1 && mixed.pixels()[0] == 0x7F305070, "half " + Integer.toHexString(mixed.pixels()[0]));
	}

	private static void color(int argb, int red, int green, int blue, String what) {
		check(argb >>> 24 == 255 && Math.abs((argb >> 16 & 255) - red) < 12 && Math.abs((argb >> 8 & 255) - green) < 12
				&& Math.abs((argb & 255) - blue) < 12, what + " color " + Integer.toHexString(argb));
	}

	private static void near(double actual, double expected, String what) {
		check(Math.abs(actual - expected) < 0.2, what + ": " + actual + ", expected " + expected);
	}

	private static void check(boolean ok, String what) {
		if (!ok) {
			throw new AssertionError(what);
		}
	}
}
