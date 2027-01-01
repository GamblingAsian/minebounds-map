package io.github.mineboundsmap;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import io.github.mineboundsmap.core.Layer;
import io.github.mineboundsmap.core.MapView;
import io.github.mineboundsmap.core.Place;
import io.github.mineboundsmap.core.Search;
import io.github.mineboundsmap.core.Travel;
import io.github.mineboundsmap.core.Waypoint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

/** The whole window is the map. Drag to move, scroll to zoom, point at an icon to read about it. The arrow is the player and nobody else. */
public final class WorldMapScreen extends Screen {
	/** Where the arrow was last drawn, in the window and in the picture. */
	record Arrow(double x, double y, double pictureX, double pictureY, double heading) { }

	private static final double ZOOM_STEP = 1.25;
	/** How much closer than all of the map it opens. */
	private static final double OPENED = 3;
	/** Closest zoom, in screen pixels per block. */
	private static final double CLOSEST = 24;
	private static final int BACKGROUND = 0xFF0B0E14;
	private static final int BAR = 0xB0000000;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFB8B8B8;
	private static final int ARROW = 0xFFFF3030;
	private static final int BAR_HEIGHT = 14;
	private static final int PANEL = 0xEC101820;
	private static final int CYAN = 0xFF44C0CC;
	private static final int YELLOW = 0xFFFFD36B;
	private static final int GREEN = 0xFF6CE89B;
	/** From common to extremely rare, in the site's colors. */
	private static final int[] RARITIES = {0xC8D0DC, 0x6CE89B, 0x4CB5F2, 0xE08BEA, 0xFF8FB0};

	private static final int MARGIN = 4;
	private static final int PANEL_WIDTH = 168;
	private static final int SEARCH_HEIGHT = 18;
	private static final int PANEL_TOP = MARGIN + SEARCH_HEIGHT + 3;
	private static final int HEADER = 15;
	private static final int LAYER_ROW = 14;
	private static final int RESULT_ROW = 22;
	private static final int DETAILS_WIDTH = 200;
	private static final int LINE = 10;
	/** Longer details are cut off under the mouse, but not after a click. */
	private static final int HOVER_LINES = 12;

	private record Marker(Place place, int x, int y, int size, boolean faded) {
		boolean touches(double mouseX, double mouseY) {
			double reach = size / 2.0 + 1;
			return Math.abs(mouseX - x) <= reach && Math.abs(mouseY - y) <= reach;
		}
	}

	/** What is in the middle of the window, in pixels of the picture, and window pixels per picture pixel. */
	private double middleX;
	private double middleY;
	private double zoom;

	/** Whether there are places to search and choose from. */
	private boolean panel;
	private EditBox search;
	private String typed = "";
	private List<Search.Result> results = List.of();
	private Set<Place> found = Set.of();
	/** Whether the search only matches places in layers that are off. */
	private boolean onlyHidden;
	private int firstResult;
	private int firstLine;
	/** The place that was clicked, on the map or in the results. */
	private Place selected;
	private List<Marker> markers = List.of();
	/** Whether the mouse button went down on the map, and how far the mouse went since. */
	private boolean pressed;
	private double dragged;

	// For the in-game test.
	Arrow arrow;
	int names;

	List<Search.Result> results() {
		return results;
	}

	Place selected() {
		return selected;
	}

	/** Where these places are drawn now. */
	List<double[]> drawn(Layer layer) {
		return markers.stream().filter(marker -> marker.place().layer() == layer)
				.map(marker -> new double[] {marker.x(), marker.y()}).toList();
	}

	public WorldMapScreen() {
		super(Component.translatable("screen.mineboundsmap.title"));
		WorldMap.load();
		// Which deaths are shown depends on the dimension.
		WorldMap.refresh();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		graphics.fill(0, 0, width, height, BACKGROUND);
	}

	@Override
	protected void init() {
		search = new EditBox(font, MARGIN, MARGIN, PANEL_WIDTH, SEARCH_HEIGHT, Component.translatable("screen.mineboundsmap.search"));
		search.setHint(Component.translatable("screen.mineboundsmap.search"));
		search.setMaxLength(60);
		search.setValue(typed);
		// Set after the value, so that a new window size keeps the place in the list.
		search.setResponder(this::search);
		search.setVisible(false);
		addRenderableWidget(search);
	}

	private List<Place> shown;

	private void search(String text) {
		typed = text;
		// Layers that are off stay off. If that leaves nothing, the list says so.
		var all = Search.find(WorldMap.places, text);
		results = all.stream().filter(result -> !WorldMapClient.config.hidden.contains(result.place().layer().id)).toList();
		onlyHidden = results.isEmpty() && !all.isEmpty();
		found = Collections.newSetFromMap(new IdentityHashMap<>());
		results.forEach(result -> found.add(result.place()));
		firstResult = 0;
	}

	private boolean searching() {
		return !typed.isBlank();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		arrow = null;
		names = 0;
		panel = WorldMap.state == WorldMap.State.READY && !WorldMap.places.isEmpty();
		search.setVisible(panel);

		if (WorldMap.state != WorldMap.State.READY) {
			graphics.centeredText(font, Component.translatable(WorldMap.state == WorldMap.State.FAILED
					? "screen.mineboundsmap.failed" : "screen.mineboundsmap.loading"), width / 2, height / 2 - 4, WHITE);
			return;
		}

		if (zoom == 0) {
			var player = minecraft.player;
			double x = player == null ? -1 : WorldMap.view.x(player.getX(), player.getZ());
			double y = player == null ? -1 : WorldMap.view.y(player.getX(), player.getY(), player.getZ());

			if (WorldMap.placed && WorldMap.view.contains(x, y)) {
				moveTo(x, y);
				zoom = whole() * OPENED;
			} else {
				middleX = WorldMap.view.width() / 2.0;
				middleY = WorldMap.view.height() / 2.0;
			}
		}

		// The rocks can change while the map is open.
		if (shown != WorldMap.places) {
			shown = WorldMap.places;
			int first = firstResult;
			search(typed);
			firstResult = Math.min(first, Math.max(0, results.size() - 1));
			selected = shown.stream().filter(place -> place.equals(selected)).findFirst().orElse(null);
		}

		// Also after the window changed size.
		zoom = Math.clamp(zoom, whole(), closest());
		drawMap(graphics);
		// Each group is drawn on top of the ones before it.
		graphics.nextStratum();
		drawPlaces(graphics);
		graphics.nextStratum();
		drawWaypoint(graphics);
		Component where = drawPlayer(graphics);
		graphics.nextStratum();
		graphics.fill(0, height - BAR_HEIGHT, width, height, BAR);
		graphics.text(font, where, 4, height - 11, WHITE, true);
		Component help = Component.translatable(WorldMapClient.waypoint == null ? "screen.mineboundsmap.help" : "screen.mineboundsmap.help_waypoint");

		if (font.width(where) + font.width(help) + 16 < width) {
			graphics.text(font, help, width - 4 - font.width(help), height - 11, GRAY, true);
		}

		if (panel) {
			graphics.fill(MARGIN, PANEL_TOP, MARGIN + PANEL_WIDTH, panelBottom(), PANEL);

			if (searching()) {
				drawResults(graphics);
			} else {
				drawLayers(graphics);
			}
		}

		super.extractRenderState(graphics);
		drawDetails(graphics);
	}

	private void drawMap(GuiGraphicsExtractor graphics) {
		SharpMap sharp = WorldMap.sharp;

		if (sharp != null) {
			var window = minecraft.getWindow();
			double step = 1 / (zoom * window.getGuiScale());
			sharp.update(middleX - width / 2.0 / zoom, middleY - height / 2.0 / zoom, step, window.getWidth(), window.getHeight());
		}

		// The picture fills what is not drawn sharp yet.
		if (sharp == null || !sharp.covers(middleX - width / 2.0 / zoom, middleY - height / 2.0 / zoom,
				middleX + width / 2.0 / zoom, middleY + height / 2.0 / zoom)) {
			drawPicture(graphics);
		}

		if (sharp != null && sharp.texture() != null) {
			var pose = graphics.pose();
			pose.pushMatrix();
			pose.translate((float) windowX(sharp.left()), (float) windowY(sharp.top()));
			pose.scale((float) (zoom * sharp.step()), (float) (zoom * sharp.step()));
			graphics.blit(sharp.texture(), RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
					AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false),
					0, 0, sharp.width(), sharp.height(), 0, 1, 0, 1);
			pose.popMatrix();
		}
	}

	private void drawPicture(GuiGraphicsExtractor graphics) {
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate((float) windowX(0), (float) windowY(0));
		pose.scale((float) zoom, (float) zoom);
		// Smooth when zoomed out, and square pixels, like the picture itself, when zoomed in.
		graphics.blit(WorldMap.texture, RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
				AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true),
				0, 0, WorldMap.view.width(), WorldMap.view.height(), 0, 1, 0, 1);
		pose.popMatrix();
	}

	private boolean shown(Place place) {
		return !WorldMapClient.config.hidden.contains(place.layer().id) || place == selected;
	}

	/** Every icon that is on, and the names of mines and the like where there is room. */
	private void drawPlaces(GuiGraphicsExtractor graphics) {
		// Pixels on the screen per block. Zoomed out, large icons would cover the map.
		double detail = zoom * minecraft.getWindow().getGuiScale();
		double shrink = detail < 0.7 ? 0.6 : detail < 2 ? 0.8 : 1;
		List<Marker> all = new ArrayList<>();
		List<ScreenRectangle> taken = new ArrayList<>();

		for (Place place : WorldMap.places) {
			int x = (int) Math.round(windowX(WorldMap.view.x(place.x(), place.z())));
			int y = (int) Math.round(windowY(WorldMap.view.y(place.x(), place.y(), place.z())));

			if (x < 0 || y < 0 || x > width || y > height || !shown(place)) {
				continue;
			}

			int size = (int) Math.round(place.layer().size * shrink);
			all.add(new Marker(place, x, y, size, searching() && !found.contains(place)));
			taken.add(new ScreenRectangle(x - size / 2, y - size / 2, size, size));
		}

		// Mines and bosses in front of camps and shops.
		all.sort(Comparator.comparing((Marker marker) -> !marker.faded()).thenComparing(marker -> marker.place().layer().named));
		markers = all;

		for (Marker marker : all) {
			int left = marker.x() - marker.size() / 2;
			int top = marker.y() - marker.size() / 2;

			if (marker.place() == selected) {
				graphics.fill(left - 2, top - 2, left + marker.size() + 2, top + marker.size() + 2, YELLOW);
				graphics.fill(left - 1, top - 1, left + marker.size() + 1, top + marker.size() + 1, 0xFF000000);
			}

			drawIcon(graphics, marker.place().icon(), left, top, marker.size(), marker.faded());
		}

		graphics.nextStratum();

		for (Marker marker : all) {
			if (marker.place().layer().named && !marker.faded()) {
				drawName(graphics, marker, taken);
			}
		}
	}

	private void drawName(GuiGraphicsExtractor graphics, Marker marker, List<ScreenRectangle> taken) {
		String name = marker.place().name();
		ScreenRectangle room = new ScreenRectangle(marker.x() + marker.size() / 2 + 2, marker.y() - 5, font.width(name) + 3, 11);

		if (taken.stream().anyMatch(other -> other.intersection(room) != null)) {
			return;
		}

		taken.add(room);
		names++;
		graphics.fill(room.left(), room.top(), room.right(), room.bottom(), 0x90000000);
		graphics.text(font, name, room.left() + 2, room.top() + 2, WHITE, true);
	}

	private void drawIcon(GuiGraphicsExtractor graphics, String name, int x, int y, int size, boolean faded) {
		// The site has no icons for these, so they are drawn here: blue and purple crystals.
		if (name.equals(Layer.SHARD_ROCKS.icon) || name.equals(Layer.GEM_ROCKS.icon)) {
			drawCrystal(graphics, x, y, size, name.equals(Layer.GEM_ROCKS.icon) ? 0xB04CF0 : 0x3C9CFF, faded ? 0x40000000 : 0xFF000000);
			return;
		}

		if (name.equals(Layer.DEATHS.icon)) {
			drawCross(graphics, x, y, size, faded ? 0x40000000 : 0xFF000000);
			return;
		}

		WorldMap.Icon icon = WorldMap.icons.get(name);

		if (icon == null) {
			graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, faded ? 0x40000000 : 0xFF000000);
			graphics.fill(x + 2, y + 2, x + size - 2, y + size - 2, faded ? 0x40FFD36B : YELLOW);
			return;
		}

		float top = faded ? 0.5F : 0;
		graphics.blit(WorldMap.iconTexture, RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
				AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, false),
				x, y, x + size, y + size, icon.left(), icon.right(), top, top + icon.bottom());
	}

	/** A red cross with a dark edge. */
	private static void drawCross(GuiGraphicsExtractor graphics, int x, int y, int size, int alpha) {
		for (int edge = 1; edge >= 0; edge--) {
			int color = edge == 1 ? alpha : alpha | 0xFF4040;

			for (int row = 2; row < size - 1; row++) {
				graphics.fill(x + row - 1 - edge, y + row - edge, x + row + 1 + edge, y + row + 1 + edge, color);
				graphics.fill(x + size - row - 1 - edge, y + row - edge, x + size - row + 1 + edge, y + row + 1 + edge, color);
			}
		}
	}

	/** A diamond shape with a dark edge, lighter on its left side. */
	private static void drawCrystal(GuiGraphicsExtractor graphics, int x, int y, int size, int color, int alpha) {
		int light = alpha | (color >> 1 & 0x7F7F7F) + 0x7F7F7F;

		for (int row = 0; row < size; row++) {
			int half = Math.max(1, (int) Math.round((Math.min(row, size - 1 - row) + 1) * 0.8));
			int middle = x + size / 2;
			graphics.fill(middle - half, y + row, middle + half, y + row + 1, alpha);

			if (half > 1 && row > 0 && row < size - 1) {
				graphics.fill(middle - half + 1, y + row, middle, y + row + 1, light);
				graphics.fill(middle, y + row, middle + half - 1, y + row + 1, alpha | color);
			}
		}
	}

	private int panelBottom() {
		if (searching()) {
			return PANEL_TOP + HEADER + Math.min(results.size(), visibleResults()) * RESULT_ROW;
		}

		return PANEL_TOP + HEADER + (WorldMapClient.config.folded ? 0 : Layer.values().length * LAYER_ROW);
	}

	private int visibleResults() {
		return Math.max(1, (height - BAR_HEIGHT - MARGIN - PANEL_TOP - HEADER) / RESULT_ROW);
	}

	private boolean overPanel(double x, double y) {
		return panel && x >= MARGIN && x < MARGIN + PANEL_WIDTH && y >= MARGIN && y < panelBottom();
	}

	private void drawLayers(GuiGraphicsExtractor graphics) {
		MapConfig config = WorldMapClient.config;
		int right = MARGIN + PANEL_WIDTH - 5;
		graphics.text(font, (config.folded ? "+ " : "- ") + Component.translatable("screen.mineboundsmap.layers").getString(),
				MARGIN + 5, PANEL_TOP + 4, WHITE, true);
		Component all = allButton();
		graphics.text(font, all, right - font.width(all), PANEL_TOP + 4, CYAN, true);

		if (config.folded) {
			return;
		}

		for (Layer layer : Layer.values()) {
			int y = PANEL_TOP + HEADER + layer.ordinal() * LAYER_ROW;
			boolean on = !config.hidden.contains(layer.id);

			if (graphics.mouseY() >= y && graphics.mouseY() < y + LAYER_ROW && overPanel(graphics.mouseX(), graphics.mouseY())) {
				graphics.fill(MARGIN, y, MARGIN + PANEL_WIDTH, y + LAYER_ROW, 0x30FFFFFF);
			}

			drawIcon(graphics, layer.icon, MARGIN + 5, y + 2, 10, !on);
			graphics.text(font, layer.label, MARGIN + 20, y + 3, on ? WHITE : GRAY, true);
			String count = Long.toString(WorldMap.places.stream().filter(place -> place.layer() == layer).count());
			graphics.text(font, count, right - 14 - font.width(count), y + 3, GRAY, true);
			graphics.fill(right - 9, y + 3, right, y + 12, on ? CYAN : GRAY);
			graphics.fill(right - 8, y + 4, right - 1, y + 11, 0xFF101820);

			if (on) {
				graphics.fill(right - 7, y + 5, right - 2, y + 10, CYAN);
			}
		}
	}

	private Component allButton() {
		return Component.translatable(WorldMapClient.config.hidden.isEmpty() ? "screen.mineboundsmap.hide_all" : "screen.mineboundsmap.show_all");
	}

	private void drawResults(GuiGraphicsExtractor graphics) {
		graphics.text(font, results.isEmpty()
				? Component.translatable(onlyHidden ? "screen.mineboundsmap.only_hidden" : "screen.mineboundsmap.none")
				: Component.translatable("screen.mineboundsmap.found", results.size()), MARGIN + 5, PANEL_TOP + 4, GRAY, true);
		int visible = visibleResults();
		firstResult = Math.clamp(firstResult, 0, Math.max(0, results.size() - visible));
		int right = MARGIN + PANEL_WIDTH - 5;

		for (int row = 0; row < Math.min(visible, results.size()); row++) {
			Search.Result result = results.get(firstResult + row);
			Place place = result.place();
			int y = PANEL_TOP + HEADER + row * RESULT_ROW;

			if (place == selected || graphics.mouseY() >= y && graphics.mouseY() < y + RESULT_ROW
					&& overPanel(graphics.mouseX(), graphics.mouseY())) {
				graphics.fill(MARGIN, y, MARGIN + PANEL_WIDTH, y + RESULT_ROW, 0x30FFFFFF);
			}

			drawIcon(graphics, place.icon(), MARGIN + 4, y + 5, 12, false);
			String at = Math.round(place.x()) + ", " + Math.round(place.z());
			graphics.text(font, at, right - font.width(at), y + 2, GRAY, true);
			shortened(graphics, place.name(), MARGIN + 20, y + 2, right - font.width(at) - 4 - MARGIN - 20, WHITE);
			shortened(graphics, result.why() == null ? place.type() : result.why(), MARGIN + 20, y + 12, right - MARGIN - 20, GRAY);
		}

		if (results.size() > visible) {
			int track = visible * RESULT_ROW;
			int thumb = Math.max(8, track * visible / results.size());
			int top = PANEL_TOP + HEADER + (track - thumb) * firstResult / (results.size() - visible);
			graphics.fill(MARGIN + PANEL_WIDTH - 2, top, MARGIN + PANEL_WIDTH, top + thumb, GRAY);
		}
	}

	private void shortened(GuiGraphicsExtractor graphics, String text, int x, int y, int room, int color) {
		if (font.width(text) > room) {
			text = font.plainSubstrByWidth(text, room - font.width("...")) + "...";
		}

		graphics.text(font, text, x, y, color, true);
	}

	/** The marker under the mouse, the front one first, or null. */
	private Marker markerAt(double x, double y) {
		if (overPanel(x, y) || overCard(x, y) || y >= height - BAR_HEIGHT) {
			return null;
		}

		return markers.reversed().stream().filter(marker -> marker.touches(x, y)).findFirst().orElse(null);
	}

	/** What the site tells about the place that was clicked, on the right, and about the one under the mouse. */
	private void drawDetails(GuiGraphicsExtractor graphics) {
		if (selected != null) {
			List<FormattedCharSequence> lines = details(selected);
			int left = cardLeft();
			int visible = Math.min(lines.size(), cardLines());
			firstLine = Math.clamp(firstLine, 0, lines.size() - visible);
			graphics.fill(left, MARGIN, width - MARGIN, cardBottom(), PANEL);

			for (int row = 0; row < visible; row++) {
				graphics.text(font, lines.get(firstLine + row), left + 5, MARGIN + 5 + row * LINE, WHITE, true);
			}

			if (lines.size() > visible) {
				int track = cardBottom() - MARGIN;
				int thumb = Math.max(8, track * visible / lines.size());
				int top = MARGIN + (track - thumb) * firstLine / (lines.size() - visible);
				graphics.fill(width - MARGIN - 2, top, width - MARGIN, top + thumb, GRAY);
			}
		}

		Marker marker = markerAt(graphics.mouseX(), graphics.mouseY());

		if (marker != null && marker.place() != selected) {
			List<FormattedCharSequence> lines = details(marker.place());

			if (lines.size() > HOVER_LINES) {
				lines = new ArrayList<>(lines.subList(0, HOVER_LINES - 1));
				lines.add(colored("Click to see everything", GRAY).getVisualOrderText());
			}

			graphics.setTooltipForNextFrame(lines, graphics.mouseX(), graphics.mouseY());
		}
	}

	private int cardLeft() {
		return width - MARGIN - DETAILS_WIDTH - 12;
	}

	/** How many lines fit between the top of the window and the bar at the bottom. */
	private int cardLines() {
		return Math.max(1, (height - BAR_HEIGHT - 2 * MARGIN - 9) / LINE);
	}

	private int cardBottom() {
		return MARGIN + 9 + Math.min(details(selected).size(), cardLines()) * LINE;
	}

	private boolean overCard(double x, double y) {
		return selected != null && x >= cardLeft() && x < width - MARGIN && y >= MARGIN && y < cardBottom();
	}

	private List<FormattedCharSequence> details(Place place) {
		List<Component> lines = new ArrayList<>();
		lines.add(colored(place.name(), YELLOW));
		lines.add(colored(place.type(), CYAN));

		if (place.sub() != null) {
			lines.add(colored(place.sub(), GRAY));
		}

		lines.add(colored(coordinates(place.x(), place.y(), place.z()), WHITE));

		if (place.schedule() != null) {
			long now = System.currentTimeMillis();
			long minutes = place.schedule().untilChange(now) / 60_000 + 1;
			String time = minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min";
			boolean open = place.schedule().isOpen(now);
			lines.add(colored(open ? "Open now, closes in " + time : "Closed, opens in " + time, open ? 0xFF6CE89B : 0xFFFF8578));
		}

		if (place.layer() == Layer.DEATHS) {
			lines.add(colored("Right-click to delete this marker", GRAY));
		}

		// Only after a click, because it is long.
		if (place == selected) {
			if (isRock(place)) {
				lines.add(colored("Press Delete to remove it for everyone", GRAY));
			}

			addTravel(lines, place);
		}

		place.mobs().forEach(mob -> lines.add(colored(mob.count() + "x " + mob.title(), 0xFFFFB0A8)));

		if (!place.blocks().isEmpty()) {
			lines.add(colored(place.layer() == Layer.DEATHS ? "You lost: " : "Blocks: ", GRAY).append(colored(String.join(", ", place.blocks()), WHITE)));
		}

		// The rarest first.
		for (int rarity = WorldMap.rarities.size() - 1; rarity >= 0; rarity--) {
			int wanted = rarity;
			String items = place.drops().stream().filter(drop -> drop.rarity() == wanted).map(Place.Drop::item)
					.collect(Collectors.joining(", "));

			if (!items.isEmpty()) {
				lines.add(colored(WorldMap.rarities.get(rarity) + ": ", GRAY)
						.append(colored(items, RARITIES[Math.min(rarity, RARITIES.length - 1)])));
			}
		}

		return lines.stream().flatMap(line -> font.split(line, DETAILS_WIDTH).stream()).toList();
	}

	private static boolean isRock(Place place) {
		return place.layer() == Layer.SHARD_ROCKS || place.layer() == Layer.GEM_ROCKS;
	}

	/** What a flight and a warp cost from where the player is, and which is cheaper. */
	private void addTravel(List<Component> lines, Place place) {
		var player = minecraft.player;
		Travel.Plan plan = player == null || !WorldMap.placed ? null
				: Travel.plan(WorldMap.stops, place, player.getX(), player.getY(), player.getZ(),
						WorldMapClient.rank, WorldMapClient.config.familiarPaths);

		if (plan == null) {
			return;
		}

		if (plan.close()) {
			lines.add(colored("You are " + plan.away() + " blocks away", GREEN));
			return;
		}

		if (plan.home() >= 0) {
			lines.add(colored("Get there: ", GRAY).append(colored("/spawn, free", GREEN))
					.append(colored(", then walk " + plan.home() + " blocks", GRAY)));
			return;
		}

		Travel.Way flight = plan.flight();
		Travel.Way warp = plan.warp();
		boolean both = flight != null && warp != null;
		// Prices are not exact, so a small difference says nothing.
		boolean same = both && Math.abs(flight.gems() - warp.gems()) * 20 <= Math.max(flight.gems(), warp.gems());
		boolean fly = both && !same && flight.gems() < warp.gems();

		if (flight != null) {
			lines.add(way("Flight: ", flight, fly));
			lines.add(colored((flight.spawn() ? "  /spawn first, then Avery to " : "  From Avery at " + flight.from().title() + " to ")
					+ flight.to().title()
					+ landing(flight), GRAY));
		}

		if (warp != null) {
			lines.add(way("Warp: ", warp, both && !same && !fly));
			if (warp.half()) {
				lines.add(colored("  -50%, below your rank " + WorldMapClient.rank, GREEN));
			}

			lines.add(colored((warp.spawn() ? "  /spawn first, then /warp (" : "  /warp (") + warp.to().title() + ")" + landing(warp), GRAY));
		} else if (!plan.locked()) {
			lines.add(colored("Warp: no waystone close by", GRAY));
		}

		if (same) {
			lines.add(colored("About the same, but a warp is instant", GREEN));
		} else if (both) {
			lines.add(colored((fly ? "The flight" : "The warp") + " saves about "
					+ number(Math.abs(warp.gems() - flight.gems())) + " gems", GREEN));
		}

		lines.add(colored("Store rank and repeat warps not counted", GRAY));
	}

	private static Component way(String name, Travel.Way way, boolean cheaper) {
		return colored(name, WHITE).append(colored("about " + number(way.gems()) + " gems", cheaper ? GREEN : YELLOW))
				.append(colored(cheaper ? " (cheaper)" : "", GREEN));
	}

	private static String landing(Travel.Way way) {
		return way.walk() < 10 ? "" : ", lands " + way.walk() + " blocks away";
	}

	private static String number(int number) {
		return String.format(Locale.ROOT, "%,d", number);
	}

	private static MutableComponent colored(String text, int color) {
		return Component.literal(text).withStyle(style -> style.withColor(color & 0xFFFFFF));
	}

	/** Returns what to say about where the player is. */
	/** Its place in the window, or null. */
	double[] waypointAt() {
		Waypoint waypoint = WorldMapClient.waypoint;
		return waypoint == null || !WorldMap.placed || !WorldMapClient.here(waypoint) ? null
				: new double[] {windowX(WorldMap.view.x(waypoint.x(), waypoint.z())),
						windowY(WorldMap.view.y(waypoint.x(), waypoint.y(), waypoint.z()))};
	}

	private void drawWaypoint(GuiGraphicsExtractor graphics) {
		double[] at = waypointAt();

		if (at != null) {
			graphics.pose().pushMatrix();
			graphics.pose().translate((float) at[0], (float) at[1]);
			WaypointRenderer.diamond(graphics, WaypointRenderer.COLOR);
			graphics.pose().popMatrix();
			graphics.nextStratum();
		}
	}

	/** Sets the waypoint to the place or the land under the mouse, or removes it when it is there already. */
	private void clickWaypoint(double x, double y) {
		String world = WorldMapClient.world();

		if (!WorldMap.placed || world == null || overPanel(x, y) || overCard(x, y) || y >= height - BAR_HEIGHT) {
			return;
		}

		double[] old = waypointAt();

		if (old != null && Math.hypot(x - old[0], y - old[1]) < 9) {
			WorldMapClient.waypoint = null;
			return;
		}

		Marker marker = markerAt(x, y);

		if (marker != null) {
			Place place = marker.place();

			if (place.layer() == Layer.DEATHS) {
				Deaths.remove(place);
				return;
			}

			WorldMapClient.waypoint = new Waypoint(place.name(), place.x(), place.y(), place.z(), world);
			return;
		}

		double pictureX = middleX + (x - width / 2.0) / zoom;
		double pictureY = middleY + (y - height / 2.0) / zoom;

		if (!WorldMap.view.contains(pictureX, pictureY)) {
			return;
		}

		double[] spot = WorldMap.sharp == null ? null : WorldMap.sharp.spot(pictureX, pictureY);

		if (spot == null) {
			// Without the land's heights, the player's own is the best guess.
			double level = minecraft.player.getY();
			double[] block = WorldMap.view.block(pictureX, pictureY, level);
			spot = new double[] {block[0], level, block[1]};
		}

		WorldMapClient.waypoint = new Waypoint("Waypoint", spot[0], spot[1], spot[2], world);
	}

	private Component drawPlayer(GuiGraphicsExtractor graphics) {
		var player = minecraft.player;

		if (player == null) {
			return Component.empty();
		}

		if (!WorldMap.placed) {
			return Component.translatable("screen.mineboundsmap.changed");
		}

		double pictureX = WorldMap.view.x(player.getX(), player.getZ());
		double pictureY = WorldMap.view.y(player.getX(), player.getY(), player.getZ());
		String at = coordinates(player.getX(), player.getY(), player.getZ());

		if (!WorldMap.view.contains(pictureX, pictureY)) {
			return Component.translatable("screen.mineboundsmap.outside", at);
		}

		arrow = new Arrow(windowX(pictureX), windowY(pictureY), pictureX, pictureY, MapView.heading(player.getYRot()));
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate((float) arrow.x(), (float) arrow.y());
		pose.rotate((float) arrow.heading());
		drawArrow(graphics, 1, WHITE);
		graphics.nextStratum();
		drawArrow(graphics, 0, ARROW);
		pose.popMatrix();
		return Component.translatable("screen.mineboundsmap.you", at);
	}

	/** An arrowhead with a notch, pointing up, with its middle at 0, 0. */
	private static void drawArrow(GuiGraphicsExtractor graphics, int border, int color) {
		for (int row = 0; row < 14; row++) {
			int half = row / 2 + 1;
			int notch = Math.max(0, (row - 9) * 3 / 2);
			int y = row - 8;

			if (notch == 0) {
				graphics.fill(-half - border, y - border, half + border, y + 1 + border, color);
			} else {
				graphics.fill(-half - border, y - border, -notch + border, y + 1 + border, color);
				graphics.fill(notch - border, y - border, half + border, y + 1 + border, color);
			}
		}
	}

	private static String coordinates(double x, double y, double z) {
		return (int) Math.floor(x) + ", " + (int) Math.floor(y) + ", " + (int) Math.floor(z);
	}

	private double windowX(double pictureX) {
		return width / 2.0 + (pictureX - middleX) * zoom;
	}

	private double windowY(double pictureY) {
		return height / 2.0 + (pictureY - middleY) * zoom;
	}

	/** The zoom that shows all of the map. */
	private double whole() {
		return Math.min((double) width / WorldMap.view.width(), (double) height / WorldMap.view.height());
	}

	private double closest() {
		return Math.max(whole(), CLOSEST / minecraft.getWindow().getGuiScale());
	}

	private void moveTo(double x, double y) {
		middleX = Math.clamp(x, 0.0, WorldMap.view.width());
		middleY = Math.clamp(y, 0.0, WorldMap.view.height());
	}

	/** Selects a place and goes there. */
	private void show(Place place) {
		selected = place;
		firstLine = 0;
		zoom = Math.clamp(Math.max(zoom, 3.0 / minecraft.getWindow().getGuiScale()), whole(), closest());
		moveTo(WorldMap.view.x(place.x(), place.z()), WorldMap.view.y(place.x(), place.y(), place.z()));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		pressed = false;

		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}

		// Typing goes to the search box only until something else is clicked.
		setFocused(null);

		if (WorldMap.state == WorldMap.State.READY && event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			clickWaypoint(event.x(), event.y());
			return true;
		}

		if (WorldMap.state != WorldMap.State.READY || !event.isLeftMouse()) {
			return false;
		}

		if (overPanel(event.x(), event.y())) {
			clickPanel(event.x(), event.y());
		} else if (!overCard(event.x(), event.y())) {
			pressed = true;
			dragged = 0;
		}

		return true;
	}

	private void clickPanel(double x, double y) {
		int row = (int) Math.floor((y - PANEL_TOP - HEADER) / (searching() ? RESULT_ROW : LAYER_ROW));

		if (searching()) {
			if (y >= PANEL_TOP + HEADER && firstResult + row < results.size()) {
				show(results.get(firstResult + row).place());
			}

			return;
		}

		MapConfig config = WorldMapClient.config;

		if (y < PANEL_TOP) {
			return;
		}

		if (y >= PANEL_TOP + HEADER) {
			String id = Layer.values()[Math.min(row, Layer.values().length - 1)].id;

			if (!config.hidden.remove(id)) {
				config.hidden.add(id);
			}
		} else if (x < MARGIN + PANEL_WIDTH - 9 - font.width(allButton())) {
			config.folded = !config.folded;
		} else if (config.hidden.isEmpty()) {
			for (Layer layer : Layer.values()) {
				config.hidden.add(layer.id);
			}
		} else {
			config.hidden.clear();
		}

		config.save();
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (!pressed) {
			return super.mouseDragged(event, dragX, dragY);
		}

		dragged += Math.abs(dragX) + Math.abs(dragY);
		moveTo(middleX - dragX / zoom, middleY - dragY / zoom);
		return true;
	}

	/** A click that did not drag the map selects the place under the mouse, or nothing. */
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (pressed && dragged < 3) {
			Marker marker = markerAt(event.x(), event.y());
			selected = marker == null ? null : marker.place();
			firstLine = 0;
		}

		pressed = false;
		return super.mouseReleased(event);
	}

	/** Keeps the spot under the mouse where it is. */
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (zoom == 0) {
			return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		}

		if (overPanel(mouseX, mouseY)) {
			firstResult = Math.clamp(firstResult - (int) Math.signum(scrollY), 0, Math.max(0, results.size() - visibleResults()));
			return true;
		}

		if (overCard(mouseX, mouseY)) {
			firstLine = Math.max(0, firstLine - 3 * (int) Math.signum(scrollY));
			return true;
		}

		double old = zoom;
		zoom = Math.clamp(zoom * Math.pow(ZOOM_STEP, scrollY), whole(), closest());
		double shift = 1 / old - 1 / zoom;
		moveTo(middleX + (mouseX - width / 2.0) * shift, middleY + (mouseY - height / 2.0) * shift);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Also right after choosing a rock in the search, unless the key has something to delete in there.
		boolean typing = search.isFocused() && (search.getCursorPosition() < search.getValue().length() || !search.getHighlighted().isEmpty());

		if (event.key() == InputConstants.KEY_DELETE && selected != null && isRock(selected) && !typing) {
			Rocks.remove(selected);
			selected = null;
			search(typed);
			return true;
		}

		if (search.isFocused()) {
			// The keys below are letters in here.
			if (event.key() == InputConstants.KEY_ESCAPE) {
				search.setValue("");
				setFocused(null);
				return true;
			}

			if (event.key() == InputConstants.KEY_RETURN && !results.isEmpty()) {
				show(results.getFirst().place());
				return true;
			}

			return super.keyPressed(event);
		}

		if (WorldMapClient.open.matches(event)) {
			onClose();
			return true;
		}

		if (event.key() == InputConstants.KEY_SPACE && arrow != null) {
			zoom = Math.max(zoom, 2.0 / minecraft.getWindow().getGuiScale());
			moveTo(arrow.pictureX(), arrow.pictureY());
			return true;
		}

		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
