package io.github.mineboundsmap.core;

/** The kinds of places, in the order of the site's list. The site also has flight points, which this map leaves out. */
public enum Layer {
	MINES("mines", "Mines", "a", 11, true),
	SPECIAL("special", "Special Mines", "special-mine", 12, true),
	HOSTILE("hostile", "Hostile Camps", "camp-hostile", 9, false),
	SAFE("safe", "Safe Camps", "camp-safe", 9, false),
	BOSS("boss", "Bosses", "boss", 13, true),
	NPC("npc", "NPCs & Shops", "npc-buy", 9, false),
	PORTAL("portal", "Portals", "portal", 11, true),
	SPAWN("spawn", "Spawn", "spawn", 11, true),
	/** Not from the site: rocks that the player found. */
	SHARD_ROCKS("shard-rocks", "Shard Rocks", "shard-rock", 11, false),
	GEM_ROCKS("gem-rocks", "Gem Rocks", "gem-rock", 11, false),
	/** Not from the site: where the player died. */
	DEATHS("deaths", "Deaths", "death", 12, true);

	/** The site's name for it. */
	public final String id;
	public final String label;
	public final String icon;
	/** How large the icon is when zoomed in. */
	public final int size;
	/** Whether names are written next to the icons. There are too many camps and shops for that. */
	public final boolean named;

	Layer(String id, String label, String icon, int size, boolean named) {
		this.id = id;
		this.label = label;
		this.icon = icon;
		this.size = size;
		this.named = named;
	}

	/** Null for a kind this map does not show. */
	public static Layer of(String id) {
		for (Layer layer : values()) {
			if (layer.id.equals(id)) {
				return layer;
			}
		}

		return null;
	}
}
