package io.github.mineboundsmap.core;

import java.util.ArrayList;
import java.util.List;

/** A place on the map, in block coordinates. sub and schedule can be null; the lists can be empty. */
public record Place(Layer layer, String icon, String name, String type, String sub, double x, double y, double z,
		List<Mob> mobs, List<String> blocks, List<Drop> drops, Schedule schedule) {
	/** level is 0 when the site does not give one. */
	public record Mob(String name, int count, int level) {
		public String title() {
			return level > 0 ? name + ", Lv " + level : name;
		}
	}

	/** rarity counts up from the most common. */
	public record Drop(String item, int rarity) { }

	/** Opens at start, stays open and then closed for that many minutes, and repeats. */
	public record Schedule(long start, int open, int closed) {
		private static final long MINUTE = 60_000;

		public boolean isOpen(long now) {
			return since(now) < open * MINUTE;
		}

		/** Milliseconds until it opens or closes. */
		public long untilChange(long now) {
			long since = since(now);
			return (since < open * MINUTE ? open : open + closed) * MINUTE - since;
		}

		private long since(long now) {
			return Math.floorMod(now - start, (open + closed) * MINUTE);
		}
	}

	/** What the search looks through after the name, in the site's order. */
	List<String> details() {
		List<String> details = new ArrayList<>();
		details.add(type);

		if (sub != null) {
			details.add(sub);
		}

		mobs.forEach(mob -> details.add(mob.title()));
		details.addAll(blocks);
		drops.forEach(drop -> details.add(Search.DROPS + drop.item()));
		return details;
	}
}
