package io.github.mineboundsmap.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The same search as on https://minebounds.com/worldmap. */
public final class Search {
	static final String DROPS = "Drops ";

	/** why is what matched when it was not the name, else null. */
	public record Result(Place place, String why, int rank) { }

	private Search() { }

	/** Names that start with the text come first, then other names, then mobs and blocks, then drops. */
	public static List<Result> find(List<Place> places, String typed) {
		String text = typed.trim().toLowerCase(Locale.ROOT);
		List<Result> results = new ArrayList<>();

		if (text.isEmpty()) {
			return results;
		}

		for (Place place : places) {
			int at = place.name().toLowerCase(Locale.ROOT).indexOf(text);

			if (at >= 0) {
				results.add(new Result(place, null, Math.min(at, 1)));
				continue;
			}

			for (String detail : place.details()) {
				if (detail.toLowerCase(Locale.ROOT).contains(text)) {
					results.add(new Result(place, detail, detail.startsWith(DROPS) ? 3 : 2));
					break;
				}
			}
		}

		results.sort(Comparator.comparingInt(Result::rank));
		return results;
	}
}
