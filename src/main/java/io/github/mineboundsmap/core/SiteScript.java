package io.github.mineboundsmap.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the picture's position, the places and their icons (PNG files) from the script behind
 * https://minebounds.com/worldmap. rarities are the names that a drop's rarity counts through. ground is null if the
 * script no longer says how to read the land. stops are where flights and warps go.
 */
public record SiteScript(MapView view, List<Place> places, Map<String, byte[]> icons, List<String> rarities,
		Ground.Info ground, List<Travel.Stop> stops) {
	private static final Pattern SCRIPT = Pattern.compile("/_nuxt/[\\w-]+\\.js");
	/** Where the script puts its data together: C={view:xe,ground:ke,icons:Se,...}. The short names change. */
	private static final Pattern DATA = Pattern.compile("=\\{(view:[\\w$]+,[\\w$:,]*markers:[\\w$:,]+)}");
	private static final String PNG = "data:image/png;base64,";

	/** The page's scripts, without repeats. One of them holds the map's data. */
	public static List<String> scripts(String page) {
		return SCRIPT.matcher(page).results().map(MatchResult::group).distinct().toList();
	}

	/** Null if this script does not hold the map's data. */
	public static SiteScript read(String script) {
		Matcher data = DATA.matcher(script);

		if (!data.find()) {
			return null;
		}

		Map<String, String> names = new HashMap<>();

		for (String pair : data.group(1).split(",")) {
			names.put(pair.substring(0, pair.indexOf(':')), pair.substring(pair.indexOf(':') + 1));
		}

		String before = script.substring(0, data.start());
		JsonObject view = value(before, names.get("view")).getAsJsonObject();
		List<String> rarities = strings(value(before, names.get("rarities")).getAsJsonArray());
		List<String> items = strings(value(before, names.get("items")).getAsJsonArray());
		List<Place> places = new ArrayList<>();
		List<Travel.Stop> stops = new ArrayList<>();
		Map<String, byte[]> icons = new HashMap<>();

		for (JsonElement marker : value(before, names.get("markers")).getAsJsonArray()) {
			JsonObject object = marker.getAsJsonObject();
			Place place = place(object, items);

			if (Travel.Stop.is(object.get("id").getAsString())) {
				stops.add(new Travel.Stop(object.get("id").getAsString(), object.get("name").getAsString(),
						object.get("x").getAsDouble(), object.get("y").getAsDouble(), object.get("z").getAsDouble()));
			}

			if (place != null) {
				places.add(place);
			}
		}

		value(before, names.get("icons")).getAsJsonObject().asMap().forEach((name, icon) -> {
			if (icon.getAsString().startsWith(PNG)) {
				icons.put(name, Base64.getDecoder().decode(icon.getAsString().substring(PNG.length())));
			}
		});
		return new SiteScript(new MapView(view.get("left").getAsInt(), view.get("top").getAsInt(),
				view.get("width").getAsInt(), view.get("height").getAsInt()), List.copyOf(places), icons, rarities,
				ground(script, before, names.get("ground")), List.copyOf(stops));
	}

	private static Ground.Info ground(String script, String before, String name) {
		try {
			JsonObject size = value(before, name).getAsJsonObject();
			return Ground.Info.read(script, size.get("columns").getAsInt(), size.get("rows").getAsInt(),
					size.get("x").getAsInt(), size.get("z").getAsInt());
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** What the script sets this name to: a list or an object, as it is or inside JSON.parse(). */
	private static JsonElement value(String script, String name) {
		Matcher set = Pattern.compile("(?<![\\w$.])" + Pattern.quote(name) + "=(?:JSON\\.parse\\(.)?(?=[\\[{])").matcher(script);

		if (!set.find()) {
			throw new IllegalArgumentException("The script does not set " + name);
		}

		// Reads the one value and stops there, so what follows it in the script does not matter.
		return JsonParser.parseReader(new JsonReader(new StringReader(script.substring(set.end()))));
	}

	private static Place place(JsonObject marker, List<String> items) {
		Layer layer = Layer.of(marker.get("layer").getAsString());

		if (layer == null) {
			return null;
		}

		List<Place.Mob> mobs = new ArrayList<>();
		List<Place.Drop> drops = new ArrayList<>();

		for (JsonElement element : list(marker, "mobs")) {
			JsonArray mob = element.getAsJsonArray();
			mobs.add(new Place.Mob(mob.get(0).getAsString(), mob.get(1).getAsInt(),
					mob.size() > 2 && !mob.get(2).isJsonNull() ? mob.get(2).getAsInt() : 0));
		}

		for (JsonElement element : list(marker, "drops")) {
			JsonArray drop = element.getAsJsonArray();
			drops.add(new Place.Drop(items.get(drop.get(0).getAsInt()), drop.get(1).getAsInt()));
		}

		JsonObject times = marker.getAsJsonObject("schedule");
		return new Place(layer, marker.get("icon").getAsString(), marker.get("name").getAsString(), marker.get("type").getAsString(),
				marker.has("sub") ? marker.get("sub").getAsString() : null,
				marker.get("x").getAsDouble(), marker.get("y").getAsDouble(), marker.get("z").getAsDouble(),
				mobs, strings(list(marker, "blocks")), drops, times == null ? null : new Place.Schedule(
						times.get("start").getAsLong(), times.get("open").getAsInt(), times.get("closed").getAsInt()));
	}

	private static JsonArray list(JsonObject marker, String name) {
		return marker.has(name) ? marker.getAsJsonArray(name) : new JsonArray();
	}

	private static List<String> strings(JsonArray list) {
		return list.asList().stream().map(JsonElement::getAsString).toList();
	}
}
