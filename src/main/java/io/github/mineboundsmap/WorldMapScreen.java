package io.github.mineboundsmap;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import io.github.mineboundsmap.core.MapView;
import io.github.mineboundsmap.core.Place;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The whole window is the map. Drag to move, scroll to zoom. The arrow is the player and nobody else. */
public final class WorldMapScreen extends Screen {
	/** Where the arrow was last drawn, in the window and in the picture. */
	record Arrow(double x, double y, double pictureX, double pictureY, double heading) { }

	private static final double ZOOM_STEP = 1.25;
	/** Closest zoom, in screen pixels per block. */
	private static final double CLOSEST = 8;
	private static final int BACKGROUND = 0xFF0B0E14;
	private static final int BAR = 0xB0000000;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFB8B8B8;
	private static final int ARROW = 0xFFFF3030;
	private static final int BAR_HEIGHT = 14;

	/** What is in the middle of the window, in pixels of the picture, and window pixels per picture pixel. */
	private double middleX;
	private double middleY;
	private double zoom;

	// For the in-game test.
	Arrow arrow;
	int names;

	public WorldMapScreen() {
		super(Component.translatable("screen.mineboundsmap.title"));
		WorldMap.load();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		graphics.fill(0, 0, width, height, BACKGROUND);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		arrow = null;
		names = 0;

		if (WorldMap.state != WorldMap.State.READY) {
			graphics.centeredText(font, Component.translatable(WorldMap.state == WorldMap.State.FAILED
					? "screen.mineboundsmap.failed" : "screen.mineboundsmap.loading"), width / 2, height / 2 - 4, WHITE);
			return;
		}

		if (zoom == 0) {
			middleX = WorldMap.view.width() / 2.0;
			middleY = WorldMap.view.height() / 2.0;
		}

		// Also after the window changed size.
		zoom = Math.clamp(zoom, whole(), closest());
		drawMap(graphics);
		// Text and boxes are drawn in groups. This keeps the names on top of the map and the arrow on top of the names.
		graphics.nextStratum();
		drawPlaces(graphics);
		graphics.nextStratum();
		Component where = drawPlayer(graphics);
		graphics.nextStratum();
		graphics.fill(0, height - BAR_HEIGHT, width, height, BAR);
		graphics.text(font, where, 4, height - 11, WHITE, true);
		Component help = Component.translatable("screen.mineboundsmap.help");

		if (font.width(where) + font.width(help) + 16 < width) {
			graphics.text(font, help, width - 4 - font.width(help), height - 11, GRAY, true);
		}
	}

	private void drawMap(GuiGraphicsExtractor graphics) {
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

	private record Dot(Place place, int x, int y, ScreenRectangle box) { }

	/** A dot for every mine, with its name, or just its letter, where there is room. */
	private void drawPlaces(GuiGraphicsExtractor graphics) {
		List<Dot> dots = new ArrayList<>();
		Dot hovered = null;

		for (Place place : WorldMap.places) {
			int x = (int) Math.round(windowX(WorldMap.view.x(place.x(), place.z())));
			int y = (int) Math.round(windowY(WorldMap.view.y(place.x(), place.y(), place.z())));

			if (x < 0 || y < 0 || x > width || y > height) {
				continue;
			}

			Dot dot = new Dot(place, x, y, new ScreenRectangle(x - 2, y - 2, 5, 5));
			dots.add(dot);
			graphics.fill(x - 2, y - 2, x + 3, y + 3, 0xFF000000);
			graphics.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFD36B);

			if (Math.abs(graphics.mouseX() - x) <= 4 && Math.abs(graphics.mouseY() - y) <= 4) {
				hovered = dot;
			}
		}

		List<ScreenRectangle> taken = new ArrayList<>(dots.stream().map(Dot::box).toList());

		for (Dot dot : dots) {
			String name = dot.place().name();

			if (!drawName(graphics, dot, name, taken) && name.contains(" · ")) {
				drawName(graphics, dot, name.substring(0, name.indexOf(" · ")), taken);
			}
		}

		if (hovered != null) {
			Place place = hovered.place();
			graphics.setTooltipForNextFrame(Component.literal(place.name() + "  " + coordinates(place.x(), place.y(), place.z())),
					graphics.mouseX(), graphics.mouseY());
		}
	}

	private boolean drawName(GuiGraphicsExtractor graphics, Dot dot, String name, List<ScreenRectangle> taken) {
		ScreenRectangle room = new ScreenRectangle(dot.x() + 4, dot.y() - 5, font.width(name) + 3, 11);

		if (taken.stream().anyMatch(other -> other.intersection(room) != null)) {
			return false;
		}

		taken.add(room);
		names++;
		graphics.fill(room.left(), room.top(), room.right(), room.bottom(), 0x90000000);
		graphics.text(font, name, room.left() + 2, room.top() + 2, WHITE, true);
		return true;
	}

	/** Returns what to say about where the player is. */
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

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (zoom == 0) {
			return super.mouseDragged(event, dragX, dragY);
		}

		moveTo(middleX - dragX / zoom, middleY - dragY / zoom);
		return true;
	}

	/** Keeps the spot under the mouse where it is. */
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (zoom == 0) {
			return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		}

		double old = zoom;
		zoom = Math.clamp(zoom * Math.pow(ZOOM_STEP, scrollY), whole(), closest());
		double shift = 1 / old - 1 / zoom;
		moveTo(middleX + (mouseX - width / 2.0) * shift, middleY + (mouseY - height / 2.0) * shift);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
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
