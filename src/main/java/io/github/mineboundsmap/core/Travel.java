package io.github.mineboundsmap.core;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What it costs to get somewhere, by the rules on https://minebounds.com/wiki/travel (read 2026-12-29): a price for
 * each block of the straight line, with a minimum. Discounts and the extra for warping often are not counted.
 */
public final class Travel {
	private static final String FLIGHT = "flight:";
	private static final String WAYSTONE = "waystone:";
	private static final String SPAWN = "warp:spawn";
	private static final String SPAWN_FLIGHT = "flight:spawn_special";
	/**
	 * The badge in the server's boss bar, such as 8-A: prestige 8, rank A. Spacing characters (F0xx) can be between the
	 * two digits of 10 and up, and icons and spacing around the dash.
	 */
	private static final Pattern RANK = Pattern.compile(
			"(?<![0-9.])[0-9](?:[\\uF000-\\uF0FF]*[0-9])?[\\uE000-\\uF8FF]*-[\\uE000-\\uF8FF]*([A-Z])(?![A-Za-z])");
	/** Within this many blocks nobody needs to pay to get there, and Avery is worth walking to. */
	private static final double NEAR = 100;
	private static final double WALK = 200;
	/** Around Wardenfall, everything without its own stop is reached on foot. */
	private static final double TOWN = 250;
	/** A warp that ends further away than this is no way to get to a place if a flight ends closer. */
	private static final int FAR = 150;

	/** A flight stop, a waystone or Wardenfall, with the id from the site. */
	public record Stop(String id, String name, double x, double y, double z) {
		double distance(double toX, double toY, double toZ) {
			return Math.sqrt((toX - x) * (toX - x) + (toY - y) * (toY - y) + (toZ - z) * (toZ - z));
		}

		private double distance(Stop to) {
			return distance(to.x, to.y, to.z);
		}

		static boolean is(String id) {
			return id.startsWith(FLIGHT) || id.startsWith(WAYSTONE) || id.equals(SPAWN);
		}

		/** The name to look for in the server's lists. The site gives flight stops their letter, but not waystones. */
		public String title() {
			return id.startsWith(WAYSTONE) && letter() ? Travel.letter(this) + " \u00b7 " + name : name;
		}

		/** Mines A to Z have the cheapest rates. A stop with two names counts by its letter. */
		private boolean letter() {
			String key = id.substring(id.indexOf(':') + 1);
			return key.length() == 1 || key.startsWith("+", 1);
		}
	}

	/**
	 * One way to go. to is where it ends, walk blocks from the place. from is the flight stop to start at, or null for a
	 * warp. spawn tells to use /spawn first, because that is free and makes it cheaper. half tells
	 * that the price is halved because the mine is below the player's rank.
	 */
	public record Way(int gems, Stop to, int walk, Stop from, boolean spawn, boolean half) { }

	/**
	 * away is how far the place is in blocks. close is true when it is not worth paying to get there. home is how far the
	 * place is from Wardenfall if /spawn is all it takes, or -1. flight and warp can be null. locked tells that the warp
	 * is missing because the mine is above the player's rank.
	 */
	public record Plan(int away, boolean close, int home, Way flight, Way warp, boolean locked) { }

	private Travel() { }

	/** The rank in the text of a boss bar, or 0. */
	public static char rank(String text) {
		Matcher badge = RANK.matcher(text);
		return badge.find() ? badge.group(1).charAt(0) : 0;
	}

	/**
	 * Null if the site gives no stops. rank is the player's, or 0 if it is not known. half tells that warps to mines
	 * below it cost half. The server does not warp to mines above it.
	 */
	public static Plan plan(List<Stop> stops, Place place, double x, double y, double z, char rank, boolean half) {
		Stop spawn = stops.stream().filter(stop -> stop.id().equals(SPAWN)).findFirst().orElse(null);
		Stop spawnFlight = stops.stream().filter(stop -> stop.id().equals(SPAWN_FLIGHT)).findFirst().orElse(null);

		if (spawn == null || spawnFlight == null) {
			return null;
		}

		int away = (int) Math.round(Math.sqrt(Math.pow(place.x() - x, 2) + Math.pow(place.y() - y, 2) + Math.pow(place.z() - z, 2)));

		if (away <= NEAR) {
			return new Plan(away, true, -1, null, null, false);
		}

		Stop landing = closest(stops, FLIGHT, place);
		Stop waystone = closest(stops, WAYSTONE, place);
		double home = spawn.distance(place.x(), place.y(), place.z());

		if (landing == spawnFlight || home <= TOWN && Math.min(walk(landing, place), walk(waystone, place)) > NEAR) {
			return new Plan(away, false, (int) Math.round(home), null, null, false);
		}

		if (walk(waystone, place) > FAR && walk(landing, place) < walk(waystone, place)) {
			waystone = null;
		}

		boolean locked = waystone != null && rank != 0 && waystone.letter() && letter(waystone) > rank;
		return new Plan(away, false, -1, flight(stops, landing, spawnFlight, place, x, y, z), locked ? null : warp(waystone, spawn, place, x, y, z, half ? rank : 0), locked);
	}

	private static Way flight(List<Stop> stops, Stop to, Stop spawn, Place place, double x, double y, double z) {
		if (to == null) {
			return null;
		}

		// Avery only flies back to Wardenfall from stops that are not at a mine from A to Z.
		Stop near = stops.stream().filter(stop -> stop.id().startsWith(FLIGHT) && (stop == spawn || stop.letter()))
				.min(Comparator.comparingDouble(stop -> stop.distance(x, y, z))).orElse(spawn);

		if (near == to && near.distance(x, y, z) <= WALK) {
			return null;
		}

		double rate = to.letter() ? 2.5 : to.id().startsWith("flight:elder") ? 7.5 : 5;
		int least = to.letter() ? 50 : to.id().startsWith("flight:elder") ? 250 : 100;
		int fromSpawn = gems(spawn.distance(to), rate, least);
		int fromNear = gems(near.distance(to), rate, least);
		boolean walkable = near.distance(x, y, z) <= WALK;
		boolean here = walkable && fromNear <= fromSpawn;
		return new Way(here ? fromNear : fromSpawn, to, walk(to, place), here ? near : spawn, !here, false);
	}

	private static Way warp(Stop to, Stop spawn, Place place, double x, double y, double z, char halfBelow) {
		if (to == null) {
			return null;
		}

		double rate = to.letter() ? 5 : 10;
		int least = to.letter() ? 100 : 250;
		int fromHere = gems(to.distance(x, y, z), rate, least);
		int fromSpawn = gems(spawn.distance(to), rate, least);
		boolean half = to.letter() && letter(to) < halfBelow;
		return new Way(Math.min(fromHere, fromSpawn) / (half ? 2 : 1), to, walk(to, place), null, fromSpawn < fromHere, half);
	}

	private static char letter(Stop waystone) {
		return Character.toUpperCase(waystone.id().charAt(WAYSTONE.length()));
	}

	private static int gems(double distance, double rate, int least) {
		return (int) Math.max(least, distance * rate);
	}

	private static int walk(Stop stop, Place place) {
		return stop == null ? Integer.MAX_VALUE : (int) Math.round(stop.distance(place.x(), place.y(), place.z()));
	}

	/** The one with the place's own name, or else the closest one. */
	private static Stop closest(List<Stop> stops, String kind, Place place) {
		return stops.stream().filter(stop -> stop.id().startsWith(kind))
				.min(Comparator.comparing((Stop stop) -> !stop.name().contains(place.name()))
						.thenComparingDouble(stop -> stop.distance(place.x(), place.y(), place.z()))).orElse(null);
	}
}
