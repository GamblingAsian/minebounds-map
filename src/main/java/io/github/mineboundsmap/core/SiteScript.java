package io.github.mineboundsmap.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the picture's position and the mines from the script behind https://minebounds.com/worldmap. */
public record SiteScript(MapView view, List<Place> places) {
	private static final Pattern SCRIPT = Pattern.compile("/_nuxt/[\\w-]+\\.js");
	private static final Pattern VIEW = Pattern.compile("\\{left:(-?\\d+),top:(-?\\d+),width:(\\d+),height:(\\d+)}");
	private static final String MARKERS = "[{\"id\":";

	/** The page's scripts, without repeats. One of them holds the map's data. */
	public static List<String> scripts(String page) {
		return SCRIPT.matcher(page).results().map(result -> result.group()).distinct().toList();
	}

	/** Null if this script does not hold the map's data. */
	public static SiteScript read(String script) {
		Matcher view = VIEW.matcher(script);
		int markers = script.indexOf(MARKERS);

		if (markers < 0 || !view.find()) {
			return null;
		}

		// Reads the one list and stops there, so what follows it in the script does not matter.
		JsonArray list = JsonParser.parseReader(new JsonReader(new StringReader(script.substring(markers)))).getAsJsonArray();
		List<Place> spawn = new ArrayList<>();
		List<Place> mines = new ArrayList<>();
		List<Place> special = new ArrayList<>();

		for (JsonElement element : list) {
			JsonObject marker = element.getAsJsonObject();
			String name = marker.get("name").getAsString();

			switch (marker.get("layer").getAsString()) {
				case "spawn" -> spawn.add(place(marker, name));
				case "mines" -> mines.add(place(marker, marker.get("type").getAsString().replace("Mine ", "") + " · " + name));
				case "special" -> special.add(place(marker, name));
				default -> { }
			}
		}

		// The first ones keep their name when there is no room for all of them.
		spawn.addAll(mines);
		spawn.addAll(special);
		return new SiteScript(new MapView(Integer.parseInt(view.group(1)), Integer.parseInt(view.group(2)),
				Integer.parseInt(view.group(3)), Integer.parseInt(view.group(4))), List.copyOf(spawn));
	}

	private static Place place(JsonObject marker, String name) {
		return new Place(name, marker.get("x").getAsDouble(), marker.get("y").getAsDouble(), marker.get("z").getAsDouble());
	}
}
