package io.github.mineboundsmap;

import com.mojang.blaze3d.platform.InputConstants;
import com.sun.net.httpserver.HttpServer;
import io.github.mineboundsmap.core.Death;
import io.github.mineboundsmap.core.Layer;
import io.github.mineboundsmap.core.MapView;
import io.github.mineboundsmap.core.Picture;
import io.github.mineboundsmap.core.Place;
import io.github.mineboundsmap.core.SiteScript;
import io.github.mineboundsmap.core.Waypoint;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;

/** Checks the map with a drawn stand-in, then opens the real one from minebounds.com. */
public final class WorldMapGameTest implements FabricClientGameTest {
	private static final Place SPAWN = place(Layer.SPAWN, "Wardenfall", 21.5, 121, 320.5, List.of());
	private static final Place ISLAND = place(Layer.MINES, "Island of Isolation", -412.1, 68, 1229.2, List.of());
	private static final Place CAMP = place(Layer.HOSTILE, "Undead Crypt", -1000, 80, 0, List.of(new Place.Drop("Arcanite", 1)));

	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			world = singleplayer;
			run("gamemode creative @a");
			freeKey();
			// The made-up rocks in here must not reach the real list.
			SharedRocks.server = "";
			SiteScript script = new SiteScript(MapView.DEFAULT, List.of(SPAWN, ISLAND, CAMP), Map.of(), List.of("Common", "Rare"), null, List.of());
			var images = WorldMap.images(standIn(), script);
			context.runOnClient(client -> WorldMap.show(images, script));
			check("the map is on the graphics card", WorldMap.state == WorldMap.State.READY);
			arrow();
			moveAndZoom();
			outside();
			search();
			layers();
			waypoint();
			deaths();
			rocks();
			sharedRocks();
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
		near("it opens at the arrow", arrow.x(), width() / 2.0);
		near("it opens at the arrow", arrow.y(), height() / 2.0);
		context.takeScreenshot("opened");
		near("the arrow is at Wardenfall", arrow.pictureX(), 2221.8);
		near("the arrow is at Wardenfall", arrow.pictureY(), 1160.7);
		stand(ISLAND, 0);
		double close = screen().arrow.x() - arrow.x();
		stand(SPAWN, 0);
		zoomOut();
		stand(ISLAND, 0);
		double far = screen().arrow.x() - width() / 2.0;
		check("it opens zoomed in: " + close + " " + far, close > far * 2.5);
		stand(SPAWN, 0);
		check("both names are there", screen().names == 2);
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

	private void search() {
		stand(SPAWN, 0);
		key(InputConstants.KEY_U);
		type("u");
		check("U is a letter in the search box", screen().results().size() == 1);
		key(InputConstants.KEY_ESCAPE);
		check("Esc empties the search box first", screen().results().isEmpty());
		type("arcan");
		check("a drop is found", screen().results().size() == 1 && screen().results().getFirst().place() == CAMP);
		click(60, 50);
		check("a result is selected by a click", screen().selected() == CAMP);
		double[] camp = screen().drawn(Layer.HOSTILE).getFirst();
		check("and the map goes there", Math.abs(camp[0] - width() / 2.0) < 2 && Math.abs(camp[1] - height() / 2.0) < 2);
		context.takeScreenshot("stand-in-search");
		click(width() / 2.0, height() - 40);
		check("a click on nothing selects nothing", screen().selected() == null);
		click(camp[0], camp[1]);
		check("a click on an icon selects it", screen().selected() == CAMP);
		key(InputConstants.KEY_U);
		check("U closes the map again after searching", context.computeOnClient(client -> client.gui.screen() == null));
	}

	private void layers() {
		key(InputConstants.KEY_U);
		zoomOut();
		check("camps are there", screen().drawn(Layer.HOSTILE).size() == 1);
		// The third row of the list, under the search box.
		click(60, 25 + 15 + 2 * 14 + 7);
		check("a click turns camps off", screen().drawn(Layer.HOSTILE).isEmpty() && screen().drawn(Layer.MINES).size() == 1);
		check("which is saved", MapConfig.load().hidden.equals(Set.of("hostile")));
		type("arcan");
		check("the search leaves them out", screen().results().isEmpty() && screen().drawn(Layer.HOSTILE).isEmpty());
		context.takeScreenshot("search-layer-off");
		key(InputConstants.KEY_ESCAPE);
		click(4 + 168 - 15, 25 + 7);
		type("arcan");
		check("the search finds them again", screen().results().size() == 1);
		key(InputConstants.KEY_ESCAPE);
		check("Show All", screen().drawn(Layer.HOSTILE).size() == 1);
		click(4 + 168 - 15, 25 + 7);
		check("Hide All", screen().drawn(Layer.HOSTILE).isEmpty() && screen().drawn(Layer.SPAWN).isEmpty());
		context.takeScreenshot("all-off");
		click(4 + 168 - 15, 25 + 7);
		check("nothing is off", MapConfig.load().hidden.isEmpty());
		key(InputConstants.KEY_ESCAPE);
	}

	/** Rocks as the server builds them, at made-up spots. */
	private void rocks() {
		stand(SPAWN, 0);
		rock("shards_cluster/main", 21.5, 121, 323.5);
		rock("shards_cluster/shard1", 21.5, 121, 323.5);
		rock("gem_cluster/base", 24.5, 121, 320.5);
		context.waitTicks(10);
		check("a rock is not saved before it is hit", Rocks.places().isEmpty());
		hit();
		check("hitting a rock saves it once: " + Rocks.places(), Rocks.count(false) == 1 && Rocks.count(true) == 0);
		hit();
		check("the same rock is not saved again", Rocks.places().size() == 1);
		// East, behind a wall and then without it.
		run("tp @a 21.5 121 320.5 -90 0");
		run("fill 22 121 319 22 123 321 stone");
		context.waitTicks(10);
		hit();
		check("not through a wall", Rocks.count(true) == 0);
		run("fill 22 121 319 22 123 321 air");
		context.waitTicks(5);
		hit();
		check("the Gem Rock is saved too", Rocks.count(true) == 1);
		context.takeScreenshot("rock-saved");

		key(InputConstants.KEY_U);
		type("rock");
		check("the search finds both: " + screen().results().size(), screen().results().stream()
				.filter(result -> result.place().type().equals("Found by you")).count() == 2);
		key(InputConstants.KEY_ESCAPE);
		type("shard rock");
		key(InputConstants.KEY_RETURN);
		context.getInput().setCursorPos(2, 2);
		context.waitTicks(40);
		context.takeScreenshot("rock-marker");
		key(InputConstants.KEY_ESCAPE);
		context.takeScreenshot("rock-layers");
		key(InputConstants.KEY_DELETE);
		check("Delete removes the marker", Rocks.count(false) == 0 && screen().drawn(Layer.SHARD_ROCKS).isEmpty()
				&& screen().drawn(Layer.GEM_ROCKS).size() == 1);
		key(InputConstants.KEY_ESCAPE);
		context.runOnClient(client -> Rocks.remove(Rocks.places().getFirst()));
		check("no rocks are left", WorldMap.places.stream().noneMatch(place -> place.type().equals("Found by you")));
	}

	/** A stand-in for the online list, which holds a rock that someone else found. */
	private void sharedRocks() {
		List<String> asked = Collections.synchronizedList(new ArrayList<>());
		String theirs = "{\"gem\":true,\"x\":-60.5,\"y\":80.0,\"z\":250.5}";
		String mine = "{\"gem\":false,\"x\":21.5,\"y\":121.0,\"z\":323.5}";
		HttpServer list;

		try {
			list = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}

		list.createContext("/rocks", exchange -> {
			String method = exchange.getRequestMethod();
			asked.add(method + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			boolean has = asked.stream().anyMatch(line -> line.startsWith("POST")) && !method.equals("DELETE");
			byte[] answer = ("{\"rocks\":[" + theirs + (has ? "," + mine : "") + "]}").getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		list.start();

		try {
			context.runOnClient(client -> SharedRocks.server = "http://localhost:" + list.getAddress().getPort());
			stand(SPAWN, 0);
			key(InputConstants.KEY_U);
			context.waitTicks(20);
			check("opening the map gets the list: " + asked, asked.equals(List.of("GET ")));
			type("gem rock");
			key(InputConstants.KEY_RETURN);
			context.waitTicks(40);
			check("someone else's rock is there", screen().results().size() == 1
					&& screen().results().getFirst().place().type().equals("Found by another player"));
			context.takeScreenshot("rock-shared");
			key(InputConstants.KEY_ESCAPE);
			key(InputConstants.KEY_ESCAPE);
			hit();
			context.waitTicks(20);
			check("a new rock is sent: " + asked, asked.size() == 2 && asked.getLast().equals("POST {\"rocks\":[" + mine + "]}"));
			check("and shown once, as yours", Rocks.places().size() == 2 && Rocks.count(false) == 1);
			key(InputConstants.KEY_U);
			type("shard rock");
			key(InputConstants.KEY_RETURN);
			key(InputConstants.KEY_DELETE);
			context.waitTicks(20);
			check("Delete removes it for everyone: " + asked, asked.contains("DELETE {\"rocks\":[" + mine + "]}") && Rocks.places().size() == 1);
			key(InputConstants.KEY_ESCAPE);
			key(InputConstants.KEY_ESCAPE);
		} finally {
			list.stop(0);
			context.runOnClient(client -> {
				SharedRocks.server = "";
				SharedRocks.all = List.of();
				WorldMap.refresh();
			});
		}
	}

	private void rock(String model, double x, double y, double z) {
		run("summon item_display " + x + " " + y + " " + z
				+ " {item:{id:\"minecraft:bone\",components:{\"minecraft:item_model\":\"modelengine:" + model + "\"}}}");
	}

	private void hit() {
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(10);
	}

	private void type(String text) {
		click(60, 12);
		context.getInput().typeChars(text);
		context.waitTicks(3);
	}

	/** Until all of the map is in the window. */
	private void zoomOut() {
		int scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
		context.getInput().setCursorPos(width() / 2.0 * scale, height() / 2.0 * scale);
		context.waitTicks(2);
		context.getInput().scroll(-50);
		context.waitTicks(3);
	}

	private void waypoint() {
		stand(SPAWN, 0);
		key(InputConstants.KEY_U);
		rightClick(width() / 2.0 + 60, height() / 2.0 + 30);
		Waypoint set = WorldMapClient.waypoint;
		check("a right click sets a waypoint: " + set, set != null && set.name().equals("Waypoint"));
		double[] at = waypointAt();
		near("where the click was", at[0], width() / 2.0 + 60);
		near("where the click was", at[1], height() / 2.0 + 30);
		context.takeScreenshot("waypoint-map");
		rightClick(at[0], at[1]);
		check("a right click on it removes it", WorldMapClient.waypoint == null);
		zoomOut();
		stand(ISLAND, 0);
		double[] spawn = screen().drawn(Layer.SPAWN).getFirst();
		rightClick(spawn[0], spawn[1]);
		check("a right click on an icon goes to that place: " + WorldMapClient.waypoint, WorldMapClient.waypoint != null && WorldMapClient.waypoint.name().equals("Wardenfall")
				&& WorldMapClient.waypoint.x() == 21.5);
		check("and does not open its card", screen().selected() == null);
		key(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		check("it is at the edge when out of view: " + WaypointRenderer.last, !WaypointRenderer.last.inView() && WaypointRenderer.last.distance().endsWith("m"));
		context.takeScreenshot("waypoint-edge");
		stand(SPAWN, 0);
		// South of the player, who looks there.
		context.runOnClient(client -> WorldMapClient.waypoint = new Waypoint("Undead Crypt", 21.5, 121, 360.5, WorldMapClient.world()));
		context.waitTicks(3);
		check("it is in view: " + WaypointRenderer.last, WaypointRenderer.last.inView() && WaypointRenderer.last.distance().equals("40m")
				&& Math.abs(WaypointRenderer.last.x() - width() / 2.0) < 3);
		context.takeScreenshot("waypoint-ahead");
		run("tp @a 21.5 121 350.5 0 0");
		context.waitTicks(10);
		check("still there 10 blocks away", WorldMapClient.waypoint != null);
		run("tp @a 21.5 121 356.5 0 0");
		context.waitTicks(10);
		check("gone on arrival", WorldMapClient.waypoint == null && WaypointRenderer.last == null);
		context.takeScreenshot("waypoint-reached");
	}

	private void die() {
		stand(SPAWN, 0);
		run("clear @a");
		run("give @a bread 12");
		run("give @a iron_sword");
		context.waitTicks(40);
		run("kill @a");
		context.waitTicks(20);
		context.runOnClient(client -> {
			client.player.respawn();
			client.gui.setScreen(null);
		});
		context.waitTicks(100);
	}

	private List<Death> dead() {
		return context.computeOnClient(client -> Deaths.here());
	}

	private void deaths() {
		die();
		List<Death> all = dead();
		check("a death is marked: " + all, all.size() == 1 && Math.abs(all.getFirst().x() - 21.5) < 1 && Math.abs(all.getFirst().z() - 320.5) < 1
				&& all.getFirst().lost().equals(Map.of("Bread", 12, "Iron Sword", 1)));
		run("tp @a 21.5 121 290.5 0 0");
		context.waitTicks(3);
		check("it is seen in the world: " + WaypointRenderer.lastDeath, WaypointRenderer.lastDeath != null && WaypointRenderer.lastDeath.inView()
				&& WaypointRenderer.lastDeath.distance().equals("30m"));
		context.takeScreenshot("death-ahead");
		key(InputConstants.KEY_U);
		double[] at = screen().drawn(Layer.DEATHS).getFirst();
		click(at[0], at[1]);
		check("a click shows what was lost", screen().selected() != null && screen().selected().blocks().size() == 2);
		context.takeScreenshot("death-map");
		rightClick(at[0], at[1]);
		check("a right click deletes it and sets no waypoint", dead().isEmpty()
				&& screen().drawn(Layer.DEATHS).isEmpty() && WorldMapClient.waypoint == null);
		key(InputConstants.KEY_ESCAPE);

		die();
		// Where Vellius stands.
		stand(place(Layer.NPC, "Vellius", 137, 115, 288, List.of()), 0);
		context.waitTicks(70);
		run("give @a cobblestone 3");
		context.waitTicks(10);
		check("other items do not count", dead().size() == 1);
		run("give @a bread 12");
		context.waitTicks(10);
		check("buying back removes the marker", dead().isEmpty());
		context.takeScreenshot("death-vellius");

		die();
		// Off to the side, so that the dropped items are not picked up too.
		stand(place(Layer.NPC, "Nearby", 31.5, 121, 320.5, List.of()), 0);
		context.waitTicks(70);
		run("give @a bread 12");
		context.waitTicks(10);
		check("still there with the sword missing", dead().size() == 1);
		run("give @a iron_sword");
		context.waitTicks(10);
		check("picking everything up removes it", dead().isEmpty());
		run("clear @a");
	}

	private double[] waypointAt() {
		return context.computeOnClient(client -> ((WorldMapScreen) client.gui.screen()).waypointAt());
	}

	private void rightClick(double x, double y) {
		int scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTicks(2);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(3);
	}

	private void click(double x, double y) {
		int scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTicks(2);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	private static Place place(Layer layer, String name, double x, double y, double z, List<Place.Drop> drops) {
		return new Place(layer, layer.icon, name, layer.label, null, x, y, z, List.of(), List.of(), drops, null);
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
		context.takeScreenshot("live-picture");

		if (WorldMap.state != WorldMap.State.READY) {
			WorldMapClient.LOGGER.warn("[test] SKIPPED the real map: {}", WorldMap.state);
			return;
		}

		check("the real map has its places: " + WorldMap.places.size(), WorldMap.places.size() > 250);
		while (WorldMap.sharp == null && System.currentTimeMillis() < end) {
			context.waitTick();
		}

		check("the land is there", WorldMap.sharp != null);
		sharp("live");
		check("the real map has its icons: " + WorldMap.icons.keySet(),
				WorldMap.places.stream().allMatch(place -> WorldMap.icons.containsKey(place.icon())));

		for (Layer layer : Layer.values()) {
			// Rocks are not from the site.
			check("the real map has " + layer.label, layer == Layer.SHARD_ROCKS || layer == Layer.GEM_ROCKS || layer == Layer.DEATHS || WorldMap.places.stream().anyMatch(place -> place.layer() == layer));
		}

		check("the real map has an arrow", screen().arrow != null);
		key(InputConstants.KEY_SPACE);
		sharp("live-player");
		rightClick(width() / 2.0 + 70, height() / 2.0 + 60);
		check("a waypoint on the real land: " + WorldMapClient.waypoint, WorldMapClient.waypoint != null
				&& Math.abs(waypointAt()[0] - width() / 2.0 - 70) < 6 && Math.abs(waypointAt()[1] - height() / 2.0 - 60) < 25);
		context.runOnClient(client -> WorldMapClient.waypoint = null);
		context.getInput().scroll(6);
		context.takeScreenshot("live-close-moving");
		sharp("live-close");
		context.getInput().scroll(20);
		sharp("live-closest");
		context.getInput().scroll(-6);
		type("arcanite");
		check("the real map finds drops: " + screen().results().size(), screen().results().size() > 5);
		context.takeScreenshot("live-search");
		key(InputConstants.KEY_RETURN);
		check("Enter goes to the first result", screen().selected() == screen().results().getFirst().place());
		sharp("live-found");
		check("the real map has flight stops and waystones", WorldMap.stops.size() > 60);
		key(InputConstants.KEY_ESCAPE);
		// As the server sends it at prestige 10, rank W.
		run("bossbar add test:hud \"\"");
		run("bossbar set test:hud players @a");
		run("bossbar set test:hud name \"1\uF0020\uF002-\uF002W\"");
		check("the rank is read from the boss bar: " + WorldMapClient.rank, WorldMapClient.rank == 'W');
		type("village ruins");
		key(InputConstants.KEY_RETURN);
		sharp("live-travel");
		run("bossbar set test:hud name \"1\uF0020\uF002-\uF002E\"");
		check("a lower rank is read too", WorldMapClient.rank == 'E');
		context.waitTicks(3);
		context.takeScreenshot("live-locked");
		key(InputConstants.KEY_ESCAPE);
		context.getInput().scroll(-9);
		sharp("live-far");
		key(InputConstants.KEY_ESCAPE);
	}

	/** Waits until the map is as sharp as it gets, and takes a screenshot. */
	private void sharp(String name) {
		context.waitTicks(3);
		long start = System.currentTimeMillis();

		while (!context.computeOnClient(client -> WorldMap.sharp.finished()) && System.currentTimeMillis() < start + 60_000) {
			context.waitTick();
		}

		WorldMapClient.LOGGER.info("[test] {} was sharp after {} ms", name, System.currentTimeMillis() - start);
		check(name + " is sharp", context.computeOnClient(client -> WorldMap.sharp.finished() && WorldMap.sharp.works()));
		context.waitTicks(2);
		context.takeScreenshot(name);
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
