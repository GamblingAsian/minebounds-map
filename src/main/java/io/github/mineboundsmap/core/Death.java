package io.github.mineboundsmap.core;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Where and when the player died, and the items that were gone afterwards: how many of each name. */
public record Death(String world, double x, double y, double z, long time, Map<String, Integer> lost) {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.ENGLISH);

	public List<String> items() {
		return lost.entrySet().stream().map(item -> item.getValue() + "x " + item.getKey()).toList();
	}

	public Place place() {
		return new Place(Layer.DEATHS, Layer.DEATHS.icon, "You died here",
				"Died " + TIME.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())), null, x, y, z,
				List.of(), items(), List.of(), null);
	}
}
