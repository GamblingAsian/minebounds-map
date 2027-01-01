package io.github.mineboundsmap;

import static io.github.mineboundsmap.MenuHook.heading;
import static io.github.mineboundsmap.MenuHook.toggle;

import io.github.mineboundsmap.core.Layer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** This mod's page in the MineBounds Mod Menu. Only loaded when that mod is installed. */
public final class MenuEntry implements Supplier<Map<String, Object>> {
	@Override
	public Map<String, Object> get() {
		MapConfig config = WorldMapClient.config;
		List<Map<String, Object>> settings = new ArrayList<>(List.of(
				toggle("Share rocks", () -> config.shareRocks, value -> config.shareRocks = value),
				toggle("Familiar Paths (half price warps)", () -> config.familiarPaths, value -> config.familiarPaths = value),
				heading("Shown on the map")));

		for (Layer layer : Layer.values()) {
			settings.add(toggle(layer.label, () -> !config.hidden.contains(layer.id), value -> {
				if (value) {
					config.hidden.remove(layer.id);
				} else {
					config.hidden.add(layer.id);
				}
			}));
		}

		return MenuHook.page(config::save, null, settings);
	}
}
