package io.github.mineboundsmap;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mineboundsmap.core.MapView;
import io.github.mineboundsmap.core.Picture;
import io.github.mineboundsmap.core.Place;
import io.github.mineboundsmap.core.SiteScript;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;

/** Checks the map with a drawn stand-in, then opens the real one from minebounds.com. */
public final class WorldMapGameTest implements FabricClientGameTest {
	private static final Place SPAWN = new Place("Wardenfall", 21.5, 121, 320.5);
	private static final Place ISLAND = new Place("I · Island of Isolation", -412.1, 68, 1229.2);

	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			world = singleplayer;
			run("gamemode creative @a");
			freeKey();
			var levels = WorldMap.levels(standIn());
			context.runOnClient(client -> WorldMap.show(levels, new SiteScript(MapView.DEFAULT, List.of(SPAWN, ISLAND))));
			check("the map is on the graphics card", WorldMap.state == WorldMap.State.READY);
			arrow();
			moveAndZoom();
			outside();
			live();
		}
	}

	/** The key must be free in Minecraft and in Ryan's other mods. */
	private void freeKey() {
		// Debug keys only work while F3 is held.
		List<String> taken = context.computeOnClient(client -> Stream.concat(
				Arrays.stream(client.options.keyMappings)
						.filter(key -> !key.getName().startsWith("key.mineboundsmap.") && !key.getName().startsWith("key.debug."))
						.map(KeyMapping::getDefaultKey),
				Stream.of(InputConstants.KEY_H, InputConstants.KEY_J, InputConstants.KEY_M, InputConstants.KEY_K,
						InputConstants.KEY_N, InputConstants.KEY_I, InputConstants.KEY_B, InputConstants.KEY_Y, InputConstants.KEY_V)
						.map(InputConstants.Type.KEYBOARD::getOrCreate))
				.map(InputConstants.Key::getName).toList());
		String ours = WorldMapClient.open.getDefaultKey().getName();
		check("key " + ours + " is not in " + taken, !taken.contains(ours));
	}

	private void arrow() {
		stand(SPAWN, 0);
		key(InputConstants.KEY_U);
		var arrow = screen().arrow;
		check("U opens the map with an arrow: " + arrow, arrow != null);
		check("both names are there", screen().names == 2);
		near("the arrow is at Wardenfall", arrow.pictureX(), 2221.8);
		near("the arrow is at Wardenfall", arrow.pictureY(), 1160.7);
		check("all of the map is in the window", arrow.x() > 0 && arrow.x() < width() && arrow.y() > 0 && arrow.y() < height());
		near("south points to the lower right", arrow.heading(), MapView.heading(0));
		context.takeScreenshot("stand-in");
		// The map stays open and the arrow follows.
		stand(ISLAND, -135);
		near("north-east is up", screen().arrow.heading(), 0);
		near("the arrow moved to the island", screen().arrow.pictureX(), 2557.8);
		key(InputConstants.KEY_U);
		check("U closes the map", context.computeOnClient(client -> client.gui.screen() == null));
	}

	private void moveAndZoom() {
		key(InputConstants.KEY_U);
		var before = screen().arrow;
		int scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
		context.getInput().setCursorPos(before.x() * scale, before.y() * scale);
		context.getInput().scroll(4);
		context.waitTicks(3);
		check("zoom keeps the spot under the mouse: " + before + " " + screen().arrow,
				Math.abs(screen().arrow.x() - before.x()) < 1.5 && Math.abs(screen().arrow.y() - before.y()) < 1.5);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		context.getInput().setCursorPos((before.x() + 40) * scale, (before.y() - 30) * scale);
		context.waitTicks(3);
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		check("dragging moves the map: " + screen().arrow,
				Math.abs(screen().arrow.x() - before.x() - 40) < 2 && Math.abs(screen().arrow.y() - before.y() + 30) < 2);
		key(InputConstants.KEY_SPACE);
		near("Space goes to the arrow", screen().arrow.x(), width() / 2.0);
		near("Space goes to the arrow", screen().arrow.y(), height() / 2.0);
		context.getInput().scroll(-50);
		context.waitTicks(3);
		context.getInput().scroll(50);
		context.waitTicks(3);
		context.takeScreenshot("stand-in-close");
		key(InputConstants.KEY_ESCAPE);
		check("Esc closes the map", context.computeOnClient(client -> client.gui.screen() == null));
	}

	private void outside() {
		run("tp @a 9000 100 9000 0 0");
		context.waitTicks(10);
		key(InputConstants.KEY_U);
		check("no arrow off the map", screen().arrow == null);
		context.takeScreenshot("outside");
		key(InputConstants.KEY_ESCAPE);
	}

	/** Does not fail when the site cannot be reached, so that its outage does not stop a release. */
	private void live() {
		context.runOnClient(client -> WorldMap.state = WorldMap.State.NONE);
		stand(SPAWN, -135);
		key(InputConstants.KEY_U);
		context.takeScreenshot("loading");
		long end = System.currentTimeMillis() + 60_000;

		while (WorldMap.state == WorldMap.State.LOADING && System.currentTimeMillis() < end) {
			context.waitTick();
		}

		context.waitTicks(3);
		context.takeScreenshot("live");

		if (WorldMap.state != WorldMap.State.READY) {
			WorldMapClient.LOGGER.warn("[test] SKIPPED the real map: {}", WorldMap.state);
			return;
		}

		check("the real map has its places: " + WorldMap.places.size(), WorldMap.places.size() > 30);
		check("the real map has an arrow", screen().arrow != null);
		key(InputConstants.KEY_SPACE);
		context.takeScreenshot("live-player");
		context.getInput().scroll(6);
		context.waitTicks(3);
		context.takeScreenshot("live-close");
		key(InputConstants.KEY_ESCAPE);
	}

	/** Green land and blue sea, with a line every 256 pixels, see-through at the corners. */
	private static Picture standIn() {
		int width = MapView.DEFAULT.width();
		int height = MapView.DEFAULT.height();
		int[] pixels = new int[width * height];

		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				boolean corner = Math.abs(x - width / 2.0) / width + Math.abs(y - height / 2.0) / height > 0.5;
				pixels[y * width + x] = corner ? 0 : x % 256 < 4 || y % 256 < 4 ? 0xFFFFFFFF : x < width / 2 ? 0xFF3C8C46 : 0xFF3278B4;
			}
		}

		return new Picture(width, height, pixels);
	}

	private void stand(Place place, int yaw) {
		run("tp @a " + place.x() + " " + place.y() + " " + place.z() + " " + yaw + " 0");
		// Flying, so the player stays at this height.
		context.runOnClient(client -> client.player.getAbilities().flying = true);
		run("tp @a " + place.x() + " " + place.y() + " " + place.z() + " " + yaw + " 0");
		context.waitTicks(10);
	}

	private WorldMapScreen screen() {
		return context.computeOnClient(client -> (WorldMapScreen) client.gui.screen());
	}

	private int width() {
		return context.computeOnClient(client -> client.getWindow().getGuiScaledWidth());
	}

	private int height() {
		return context.computeOnClient(client -> client.getWindow().getGuiScaledHeight());
	}

	private void run(String command) {
		world.getServer().runCommand(command);
		context.waitTicks(2);
	}

	private void key(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(3);
	}

	private static void near(String what, double actual, double expected) {
		check(what + ": " + actual, Math.abs(actual - expected) < 1.5 && (Math.abs(expected) > 4 || Math.abs(actual - expected) < 0.05));
	}

	private static void check(String what, boolean ok) {
		if (!ok) {
			throw new AssertionError(what);
		}

		WorldMapClient.LOGGER.info("[test] {} OK", what);
	}
}
