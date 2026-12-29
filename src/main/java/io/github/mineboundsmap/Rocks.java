package io.github.mineboundsmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.mineboundsmap.core.Place;
import io.github.mineboundsmap.core.Rock;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Shard Rocks and Gem Rocks that the player has hit, kept in config/mineboundsmap-rocks.json. A rock that was only
 * seen is not saved, so the map never shows one that nobody found.
 */
final class Rocks {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mineboundsmap-rocks.json");
	private static final double REACH = 5;

	private static final List<Rock> FOUND = load();

	private Rocks() { }

	/** Called for every hit, and every tick while the button is held. Returns a rock that was hit for the first time, or null. */
	static Rock hit(Minecraft client) {
		var player = client.player;

		if (player == null || client.gui.screen() != null) {
			return null;
		}

		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1).scale(REACH));
		HitResult target = client.hitResult;
		double free = target != null && target.getType() == HitResult.Type.BLOCK ? target.getLocation().distanceTo(eye) : REACH;

		// The server builds a rock from item displays that all sit at its foot.
		for (Display.ItemDisplay display : player.level().getEntitiesOfClass(Display.ItemDisplay.class,
				player.getBoundingBox().inflate(REACH + 2))) {
			var state = display.itemRenderState();
			var model = state == null ? null : state.itemStack().get(DataComponents.ITEM_MODEL);
			Boolean gem = model == null ? null : Rock.gem(model.toString());

			if (gem == null) {
				continue;
			}

			Vec3 foot = display.getRootVehicle().position();
			var hit = new AABB(foot.x - 1.1, foot.y, foot.z - 1.1, foot.x + 1.1, foot.y + 2.3, foot.z + 1.1);

			// Not through a wall. Inside the rock's own space, clip gives nothing.
			if (hit.contains(eye) || hit.clip(eye, end).filter(spot -> spot.distanceTo(eye) <= free + 0.01).isPresent()) {
				Rock rock = new Rock(gem, foot.x, foot.y, foot.z);

				if (WorldMap.view.contains(WorldMap.view.x(rock.x(), rock.z()), WorldMap.view.y(rock.x(), rock.y(), rock.z()))
						&& FOUND.stream().noneMatch(rock::same)) {
					FOUND.add(rock);
					save();
					WorldMap.refresh();
					SharedRocks.sync();
					return rock;
				}
			}
		}

		return null;
	}

	static List<Place> places() {
		return Stream.concat(FOUND.stream().map(rock -> rock.place(true)), SharedRocks.all.stream()
				.filter(rock -> FOUND.stream().noneMatch(rock::same)).map(rock -> rock.place(false))).toList();
	}

	static List<Rock> found() {
		return List.copyOf(FOUND);
	}

	static long count(boolean gem) {
		return FOUND.stream().filter(rock -> rock.gem() == gem).count();
	}

	/** Forgets the rock that this marker stands for, here and in the shared list. */
	static void remove(Place place) {
		Rock removed = Rock.of(place);

		if (FOUND.removeIf(removed::same)) {
			save();
		}

		SharedRocks.remove(removed);
		WorldMap.refresh();
	}

	private static List<Rock> load() {
		try {
			if (Files.exists(FILE)) {
				Rock[] rocks = GSON.fromJson(Files.readString(FILE), Rock[].class);

				if (rocks != null) {
					return new ArrayList<>(List.of(rocks));
				}
			}
		} catch (IOException | JsonParseException | NullPointerException e) {
			WorldMapClient.LOGGER.warn("Could not read {}", FILE, e);

			// The next rock would overwrite it.
			try {
				Files.copy(FILE, FILE.resolveSibling("mineboundsmap-rocks.broken.json"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException copy) {
				WorldMapClient.LOGGER.warn("Could not keep a copy of it", copy);
			}
		}

		return new ArrayList<>();
	}

	private static void save() {
		try {
			// In one step, so that a crash does not leave half a file.
			Path next = FILE.resolveSibling("mineboundsmap-rocks.json.new");
			Files.writeString(next, GSON.toJson(FOUND));
			Files.move(next, FILE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			WorldMapClient.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
