package io.github.mineboundsmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;

/** What the player chose on the map, kept in config/mineboundsmap.json. */
final class MapConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mineboundsmap.json");

	/** The layers that are off, by the site's names. */
	TreeSet<String> hidden = new TreeSet<>();
	/** Whether the list of layers is folded up. */
	boolean folded;
	/** Whether warps to mines below the player's rank cost half. A milestone bonus called Familiar Paths. */
	boolean familiarPaths = true;

	/** Whether rocks are shared with the others who use this mod. */
	boolean shareRocks = true;

	static MapConfig load() {
		try {
			if (Files.exists(FILE)) {
				MapConfig config = GSON.fromJson(Files.readString(FILE), MapConfig.class);

				if (config != null && config.hidden != null) {
					return config;
				}
			}
		} catch (IOException | JsonParseException e) {
			WorldMapClient.LOGGER.warn("Could not read {}", FILE, e);
		}

		return new MapConfig();
	}

	void save() {
		try {
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			WorldMapClient.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
