package io.github.mineboundsmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.mineboundsmap.core.Death;
import io.github.mineboundsmap.core.DeathWatch;
import io.github.mineboundsmap.core.Place;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** Where the player died with items to go back for, kept in config/mineboundsmap-deaths.json until the items are back. */
final class Deaths {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mineboundsmap-deaths.json");
	private static final int MOST = 10;
	/** The NPC in Wardenfall who fetches what was dropped. https://minebounds.com/wiki/npcs/vellius */
	private static final double VELLIUS_X = 137;
	private static final double VELLIUS_Z = 285;
	private static final double VELLIUS_NEAR = 10;
	/** How far dropped items may lie from the spot. */
	private static final double DROPS_NEAR = 30;
	/** Ticks until the inventory has arrived after joining. */
	private static final int JOINED = 60;

	private static final DeathWatch WATCH = new DeathWatch();
	private static final List<Death> ALL = load();
	/** What was not picked up again yet. */
	private static final Map<Death, Map<String, Integer>> MISSING = new HashMap<>();

	private static ClientLevel level;
	private static int joined;
	/** The inventory a tick ago, or null. */
	private static Map<String, Integer> bag;

	private Deaths() { }

	static void tick(Minecraft client) {
		LocalPlayer player = client.player;

		if (player == null) {
			return;
		}

		Death death = WATCH.tick(WorldMapClient.world(), player.getX(), player.getY(), player.getZ(), player.getHealth(),
				() -> bag(player), System.currentTimeMillis());

		if (death != null) {
			add(death);
			WorldMapClient.say("You died at " + Math.round(death.x()) + ", " + Math.round(death.y()) + ", " + Math.round(death.z())
					+ " and lost " + String.join(", ", death.items()) + ". It's marked on your map.", ChatFormatting.RED);
		}

		if (client.level != level) {
			level = client.level;
			joined = JOINED;
		}

		if (ALL.isEmpty() || WATCH.busy() || joined-- > 0) {
			bag = null;
			return;
		}

		joined = 0;
		Map<String, Integer> now = bag(player);

		if (bag != null) {
			Map<String, Integer> got = DeathWatch.more(now, bag);

			if (!got.isEmpty()) {
				got(player, got);
			}
		}

		bag = now;
	}

	static void disconnected() {
		WATCH.reset();
		level = null;
	}

	private static void got(LocalPlayer player, Map<String, Integer> items) {
		// He brings everything that is left at once, so there is nothing to go back for anywhere.
		if (Math.hypot(player.getX() - VELLIUS_X, player.getZ() - VELLIUS_Z) <= VELLIUS_NEAR
				&& ALL.stream().anyMatch(death -> items.keySet().stream().anyMatch(death.lost()::containsKey))) {
			ALL.clear();
			changed();
			WorldMapClient.say("You got your items back from Vellius, so your death marker is gone.", ChatFormatting.GREEN);
			return;
		}

		for (Death death : List.copyOf(ALL)) {
			if (near(death, player, DROPS_NEAR)) {
				Map<String, Integer> missing = DeathWatch.more(MISSING.getOrDefault(death, death.lost()), items);
				MISSING.put(death, missing);

				if (missing.isEmpty()) {
					remove(death);
					WorldMapClient.say("You picked up everything you lost, so your death marker is gone.", ChatFormatting.GREEN);
				}
			}
		}
	}

	static boolean near(Death death, LocalPlayer player, double blocks) {
		return death.world().equals(WorldMapClient.world()) && player.distanceToSqr(death.x(), death.y(), death.z()) <= blocks * blocks;
	}

	static void add(Death death) {
		ALL.add(death);

		if (ALL.size() > MOST) {
			ALL.removeFirst();
		}

		changed();
	}

	static void remove(Place place) {
		ALL.stream().filter(death -> death.place().equals(place)).findFirst().ifPresent(Deaths::remove);
	}

	private static void remove(Death death) {
		ALL.remove(death);
		changed();
	}

	/** The ones in the dimension that the player is in. */
	static List<Death> here() {
		String world = WorldMapClient.world();
		return ALL.stream().filter(death -> death.world().equals(world)).toList();
	}

	private static void changed() {
		MISSING.keySet().retainAll(ALL);
		WorldMap.refresh();

		try {
			// In one step, so that a crash does not leave half a file.
			Path next = FILE.resolveSibling("mineboundsmap-deaths.json.new");
			Files.writeString(next, GSON.toJson(ALL));
			Files.move(next, FILE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			WorldMapClient.LOGGER.warn("Could not save {}", FILE, e);
		}
	}

	private static List<Death> load() {
		try {
			if (Files.exists(FILE)) {
				Death[] deaths = GSON.fromJson(Files.readString(FILE), Death[].class);

				if (deaths != null) {
					List<Death> all = new ArrayList<>(List.of(deaths));
					all.removeIf(death -> death.world() == null || death.lost() == null);
					return all;
				}
			}
		} catch (IOException | JsonParseException | NullPointerException e) {
			WorldMapClient.LOGGER.warn("Could not read {}", FILE, e);
		}

		return new ArrayList<>();
	}

	/** How many of each name the player has, with the stack on the mouse, which would look picked up when put down. */
	private static Map<String, Integer> bag(LocalPlayer player) {
		Map<String, Integer> bag = new LinkedHashMap<>();
		var inventory = player.getInventory();

		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			count(bag, inventory.getItem(slot));
		}

		count(bag, player.containerMenu.getCarried());
		return bag;
	}

	private static void count(Map<String, Integer> bag, ItemStack stack) {
		if (!stack.isEmpty()) {
			bag.merge(stack.getHoverName().getString().strip(), stack.getCount(), Integer::sum);
		}
	}
}
