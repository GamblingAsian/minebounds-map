package io.github.mineboundsmap;

import io.github.mineboundsmap.core.Death;
import io.github.mineboundsmap.core.DeathWatch;
import io.github.mineboundsmap.core.Ground;
import io.github.mineboundsmap.core.Layer;
import io.github.mineboundsmap.core.MapView;
import io.github.mineboundsmap.core.Painter;
import io.github.mineboundsmap.core.Picture;
import io.github.mineboundsmap.core.Place;
import io.github.mineboundsmap.core.Rock;
import io.github.mineboundsmap.core.Search;
import io.github.mineboundsmap.core.SiteScript;
import io.github.mineboundsmap.core.Travel;
import io.github.mineboundsmap.core.Versions;
import io.github.mineboundsmap.core.Waypoint;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Dependency-free checks, run by "gradle build". */
public final class CoreCheck {
	private CoreCheck() { }

	public static void main(String[] args) throws IOException {
		view();
		script();
		land();
		travel();
		rocks();
		deaths();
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
		SiteScript read = SiteScript.read("const xe={left:-5,top:-6,width:70,height:80},$e=JSON.parse('{\"a\":\"data:image/png;base64,AQID\"}'),"
				+ "ze=[\"Common\",\"Rare\"],_e=JSON.parse(`["
				+ "{\"id\":\"x\",\"icon\":\"special-mine\",\"layer\":\"special\",\"type\":\"Special Mine\",\"name\":\"Delve\",\"x\":1,\"y\":2,\"z\":3,"
				+ "\"schedule\":{\"start\":600000,\"open\":30,\"closed\":270}},"
				+ "{\"id\":\"y\",\"icon\":\"camp-hostile\",\"layer\":\"hostile\",\"type\":\"Hostile Camp\",\"sub\":\"Attacks\",\"name\":\"Old Camp\",\"x\":1,\"y\":2,\"z\":3,"
				+ "\"mobs\":[[\"Archer\",2,27],[\"Bee\",1]],\"drops\":[[1,1],[0,0]]},"
				+ "{\"id\":\"flight:q\",\"icon\":\"flight\",\"layer\":\"flight\",\"type\":\"Flight Point\",\"name\":\"Camp\",\"x\":1,\"y\":2,\"z\":3},"
				+ "{\"id\":\"z\",\"icon\":\"a\",\"layer\":\"mines\",\"type\":\"Mine A\",\"name\":\"Campsite\",\"x\":1.5,\"y\":2,\"z\":-3,\"blocks\":[\"Stone\",\"Coal\"]}"
				+ "]`),Te=[{name:\"more\"}],Re=[\"Arrow\",\"Trader's Charm\"],C={view:xe,icons:$e,rarities:ze,markers:_e,regions:Te,items:Re},De=1;");
		check(read.view().equals(new MapView(-5, -6, 70, 80)), "view " + read.view());
		check(read.places().size() == 3 && read.places().get(2).z() == -3 && read.places().get(2).blocks().size() == 2, "places " + read.places());
		check(read.stops().equals(List.of(new Travel.Stop("flight:q", "Camp", 1, 2, 3))), "stops " + read.stops());
		check(read.icons().get("a").length == 3 && read.rarities().equals(List.of("Common", "Rare")), "icons and rarities");
		Place camp = read.places().get(1);
		check(camp.mobs().get(0).title().equals("Archer, Lv 27") && camp.mobs().get(1).title().equals("Bee")
				&& camp.drops().get(0).equals(new Place.Drop("Trader's Charm", 1)), "camp " + camp);
		Place.Schedule times = read.places().get(0).schedule();
		check(!times.isOpen(0) && times.untilChange(0) == 600_000 && times.isOpen(600_000) && times.untilChange(600_000) == 1_800_000
				&& !times.isOpen(2_400_000) && times.untilChange(2_400_000) == 270 * 60_000, "times");
		check(found(read, " CAMP ").equals(List.of("Campsite", "Old Camp")), "names that start with it first");
		check(found(read, "archer, lv 27").equals(List.of("Old Camp")) && found(read, "coal").equals(List.of("Campsite")), "mobs and blocks");
		check(found(read, "charm").equals(List.of("Old Camp"))
				&& Search.find(read.places(), "charm").getFirst().why().equals("Drops Trader's Charm"), "drops");
		check(found(read, "").isEmpty() && found(read, "nothing like it").isEmpty(), "no results");
	}

	private static List<String> found(SiteScript script, String typed) {
		return Search.find(script.places(), typed).stream().map(result -> result.place().name()).toList();
	}

	/** Red on the left, blue on the right, see-through at the bottom left. */
	/** Prices from https://minebounds.com/wiki/travel, with the site's coordinates. */
	private static void travel() {
		List<Travel.Stop> stops = List.of(new Travel.Stop("warp:spawn", "Wardenfall", 21.5, 121, 320.5),
				new Travel.Stop("flight:spawn_special", "Wardenfall", 4.3, 117, 295.5),
				new Travel.Stop("flight:v", "V \u00b7 Village Ruins", 766.5, 226.8, -325.1),
				new Travel.Stop("waystone:v", "Village Ruins", 737.5, 219.5, -334.4),
				new Travel.Stop("flight:g+shimmer", "G \u00b7 Gemstone Grotto / Shimmer", -1.9, 48, 749.8),
				new Travel.Stop("flight:delve", "Delve Mines", -17.7, 105, -316.4),
				new Travel.Stop("waystone:delve", "Delve Mines", -32, 86, -360),
				new Travel.Stop("flight:elder_1", "Lakeside Grotto", 264.6, 129, 947.5));
		Travel.Plan village = Travel.plan(stops, stop("Village Ruins", 737.5, 219.5, -334.4), 21.5, 121, 320.5, (char) 0, true);
		about(village.flight(), 2473);
		about(village.warp(), 4876);
		check(!village.flight().spawn() && !village.warp().spawn() && village.warp().walk() == 0, "from Wardenfall " + village);
		Travel.Plan delve = Travel.plan(stops, stop("Delve Mines", -32, 86, -360), 21.5, 121, 320.5, (char) 0, true);
		about(delve.flight(), 3062);
		about(delve.warp(), 6834);
		// 341.5 blocks at 7.5 gems each.
		Travel.Plan elder = Travel.plan(stops, stop("Lakeside Grotto", 290.5, 130, 937.5), 0, 48, 740, (char) 0, true);
		about(elder.flight(), 2561);
		check(elder.warp() == null, "no waystone close to an Elder Mine");
		check(!elder.flight().spawn() && elder.flight().from().id().equals("flight:g+shimmer"), "from the closest stop " + elder);
		// Avery only flies to Wardenfall from the Delve, and warping from there is dearer than from Wardenfall.
		Travel.Plan back = Travel.plan(stops, stop("Village Ruins", 737.5, 219.5, -334.4), -900, 105, -316, (char) 0, true);
		check(back.flight().spawn() && back.warp().spawn(), "/spawn first " + back);
		about(back.flight(), 2473);
		about(back.warp(), 4876);
		about(Travel.plan(stops, stop("Village Ruins", 737.5, 219.5, -334.4), 717, 219, -434, (char) 0, true).warp(), 510);
		check(Travel.plan(stops, stop("Village Ruins", 737.5, 219.5, -334.4), 737, 219, -300, (char) 0, true).close(), "close enough to walk");
		check(Travel.plan(stops, stop("Shop", 76.3, 117, 252.4), -900, 105, -316, (char) 0, true).home() == 88, "a shop in Wardenfall");
		check(Travel.plan(List.of(), stop("Shop", 1, 2, 3), 500, 0, 0, (char) 0, true) == null, "no stops");
		// The server's /warp menu showed 1,427 gems for 570 blocks with half off.
		Travel.Plan below = Travel.plan(stops, stop("Village Ruins", 737.5, 219.5, -334.4), 737.5, 219.5, 235.6, 'W', true);
		about(below.warp(), 1425);
		check(below.warp().half() && !Travel.plan(stops, stop("Village Ruins", 737.5, 219.5, -334.4), 737.5, 219.5, 235.6, 'V', true).warp().half(),
				"half only below the own rank");
		check(!Travel.plan(stops, stop("Delve Mines", -32, 86, -360), 21.5, 121, 320.5, 'Z', true).warp().half(), "not for the Delve");
		check(village.warp().to().title().equals("V \u00b7 Village Ruins") && delve.warp().to().title().equals("Delve Mines"), "names of warps");
		Travel.Plan above = Travel.plan(stops, stop("Village Ruins", 737.5, 219.5, -334.4), 21.5, 121, 320.5, 'U', true);
		check(above.warp() == null && above.locked() && above.flight() != null, "no warp above the own rank " + above);
		check(Travel.plan(stops, stop("Delve Mines", -32, 86, -360), 21.5, 121, 320.5, 'A', true).warp() != null, "the Delve has no letter");
		check(Travel.rank("1\uF0020\uF002-\uF002E") == 'E' && Travel.rank("1\uF015\uEFCC\uE0048\uF002-\uF002A\uF06E2.01K") == 'A'
				&& Travel.rank("Wither") == 0, "the rank in the boss bar");
	}

	private static void rocks() {
		check(!Rock.gem("modelengine:shards_cluster/shard3") && Rock.gem("modelengine:gem_cluster/base")
				&& Rock.gem("modelengine:bear/head") == null && Rock.gem("minecraft:bone") == null, "models of rocks");
		Rock rock = new Rock(false, 100.5, 70, -20.5);
		check(rock.same(new Rock(false, 101, 70.5, -20)) && !rock.same(new Rock(true, 100.5, 70, -20.5))
				&& !rock.same(new Rock(false, 104.5, 70, -20.5)), "the same rock");
		check(rock.equals(Rock.of(rock.place(false))) && rock.place(true).layer() == Layer.SHARD_ROCKS && rock.place(true).name().equals("Shard Rock"), "a rock's marker");
	}

	/** Plays ticks at a spot and returns the death that was noticed, or null. */
	private static Death play(DeathWatch watch, int ticks, String world, double x, float health, Map<String, Integer> bag) {
		Death death = null;

		for (int i = 0; i < ticks; i++) {
			Death noticed = watch.tick(world, x, 70, 0, health, () -> bag, 1000);
			death = noticed == null ? death : noticed;
		}

		return death;
	}

	private static void deaths() {
		Map<String, Integer> full = Map.of("Pickaxe", 1, "Bread", 12, "Sword", 1);
		Map<String, Integer> kept = Map.of("Pickaxe", 1, "Bread", 2);
		Map<String, Integer> lost = Map.of("Bread", 10, "Sword", 1);
		DeathWatch watch = new DeathWatch();
		play(watch, 50, "a", 500, 20, full);
		check(play(watch, 30, "a", 500, 0, Map.of()) == null && watch.busy(), "waits for the respawn");
		Death death = play(watch, 100, "a", 0, 20, kept);
		check(death != null && death.x() == 500 && death.world().equals("a") && death.lost().equals(lost), "the game's own death: " + death);
		check(death.place().blocks().contains("10x Bread") && death.place().layer() == Layer.DEATHS, "its marker");

		play(watch, 50, "a", 500, 20, full);
		play(watch, 20, "a", 500, 4, full);
		death = play(watch, 100, "b", 0, 20, kept);
		check(death != null && death.x() == 500 && death.lost().equals(lost), "moved away after being hurt: " + death);

		play(watch, 300, "a", 500, 20, full);
		check(play(watch, 100, "a", 0, 20, kept) == null, "a warp is no death");
		play(watch, 300, "a", 500, 20, full);
		play(watch, 20, "a", 500, 4, full);
		check(play(watch, 100, "a", 0, 20, full) == null, "nothing lost, no marker");
		play(watch, 20, "a", 0, 4, full);
		check(play(watch, 300, "a", 0, 20, kept) == null, "eating and selling is no death");
	}

	private static Place stop(String name, double x, double y, double z) {
		return new Place(Layer.MINES, "", name, "", null, x, y, z, List.of(), List.of(), List.of(), null);
	}

	private static void about(Travel.Way way, int gems) {
		check(Math.abs(way.gems() - gems) <= 2, gems + " gems, not " + way);
	}

	/** A sea of 16x16 columns with one tower on it. */
	private static void land() throws IOException {
		int size = 16;
		byte[] file = new byte[size * size / 4 * 27];

		for (int i = 0; i < size * size; i++) {
			boolean tower = i == 8 * size + 8;
			// Heights are stored 63 higher.
			file[i * 3] = (byte) (tower ? 163 : 113);
			file[i * 3 + 1] = (byte) (tower ? 0 : 4);
			file[(size * size + i) * 3 + (tower ? 0 : 2)] = (byte) 200;
		}

		var packed = new java.io.ByteArrayOutputStream();

		try (var out = new java.util.zip.GZIPOutputStream(packed)) {
			out.write(file);
		}

		float[] gray = new float[28 * 3];
		java.util.Arrays.fill(gray, 0.5F);
		MapView view = new MapView(-50, -100, 100, 150);
		Painter painter = new Painter(Ground.read(new Ground.Info("", size, size, 0, 0, gray, new float[16], new float[4],
				new float[4]), packed.toByteArray()), view);
		int sea = pixel(painter, view.x(4, 28), view.y(4, 50, 28));
		check(sea >>> 24 == 255 && (sea & 255) > 100 && (sea >> 16 & 255) == 0, "the sea is blue: " + Integer.toHexString(sea));
		int top = pixel(painter, view.x(17, 17), view.y(17, 100, 17));
		check((top >> 16 & 255) > 150 && (top & 255) == 0, "the tower's top is red: " + Integer.toHexString(top));
		int side = pixel(painter, view.x(16, 17), view.y(16, 80, 17));
		check((side >> 16 & 255) > 50 && (side >> 16 & 255) == (side >> 8 & 255) || (side & 255) > 50,
				"the tower's side is rock: " + Integer.toHexString(side));
		double[] spot = painter.spot(view.x(17, 17), view.y(17, 100, 17));
		check(Math.abs(spot[0] - 17) < 0.01 && spot[1] == 100 && Math.abs(spot[2] - 17) < 0.01, "a spot on the tower: " + java.util.Arrays.toString(spot));
		spot = painter.spot(view.x(4, 28), view.y(4, 50, 28));
		check(Math.abs(spot[0] - 4) < 0.01 && spot[1] == 50 && Math.abs(spot[2] - 28) < 0.01, "a spot on the sea: " + java.util.Arrays.toString(spot));
		spot = painter.spot(view.x(16, 17), view.y(16, 80, 17));
		check(spot[1] == 100 && Math.abs(spot[0] - 17) <= 1 && Math.abs(spot[2] - 17) <= 1, "a spot on the tower's side: " + java.util.Arrays.toString(spot));
		check(painter.spot(view.x(-4, 17), view.y(-4, 50, 17)) == null, "no spot next to the land");
		double[] block = view.block(view.x(12, -7), view.y(12, 33, -7), 33);
		check(Math.abs(block[0] - 12) < 1e-6 && Math.abs(block[1] + 7) < 1e-6, "back from the picture to the block");
		Waypoint waypoint = new Waypoint("There", 10, 70, 10, "world");
		check(waypoint.reached(13, 65, 13) && !waypoint.reached(20, 70, 10) && !waypoint.reached(10, 120, 10), "reaching a waypoint");
		check(pixel(painter, view.x(-4, 17), view.y(-4, 50, 17)) == 0, "nothing next to the land");
		check(pixel(painter, view.x(16, 32), view.y(16, 30, 32)) == 0, "no deep sides around the land");
	}

	private static int pixel(Painter painter, double x, double y) {
		int[] pixel = new int[1];
		painter.paint(pixel, 1, 1, x - 0.05, y - 0.05, 0.1, 1, () -> false);
		return pixel[0];
	}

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
