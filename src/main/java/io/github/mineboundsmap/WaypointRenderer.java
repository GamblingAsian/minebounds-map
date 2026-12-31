package io.github.mineboundsmap;

import io.github.mineboundsmap.core.Waypoint;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/** Draws the waypoint where it is in the world, or at the edge of the screen when it is out of view. Looks like Echo Mine Waypoint's. */
final class WaypointRenderer implements HudElement {
	static final int COLOR = 0xFFFF9F2E;
	private static final int OUTLINE = 0xFF0A1428;
	private static final int WHITE = 0xFFFFFFFF;
	/** Space for the marker, the text above it and the hotbar below it. */
	private static final int EDGE_X = 30;
	private static final int EDGE_TOP = 36;
	private static final int EDGE_BOTTOM = 50;

	/** Where the marker was last drawn, for the in-game test. Null when nothing was drawn. */
	static Marker last;

	record Marker(int x, int y, boolean inView, String name, String distance) { }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		last = null;
		Minecraft client = Minecraft.getInstance();
		Waypoint waypoint = WorldMapClient.waypoint;

		// The map has its own marker for it.
		if (waypoint == null || !WorldMapClient.here(waypoint) || client.gui.screen() instanceof WorldMapScreen) {
			return;
		}

		last = place(client, waypoint, graphics.guiWidth(), graphics.guiHeight());
		Font font = client.font;
		graphics.pose().pushMatrix();
		graphics.pose().translate(last.x(), last.y());
		diamond(graphics);
		// Long names stay on the screen.
		int half = font.width(last.name()) / 2;
		int shift = Math.max(0, half + 2 - last.x()) - Math.max(0, half + 2 - (graphics.guiWidth() - last.x()));
		graphics.text(font, last.name(), shift - half, -29, COLOR, true);
		graphics.text(font, last.distance(), -font.width(last.distance()) / 2, -19, WHITE, true);
		graphics.pose().popMatrix();
	}

	/** Around 0, 0. */
	static void diamond(GuiGraphicsExtractor graphics) {
		graphics.pose().pushMatrix();
		graphics.pose().rotate((float) Math.PI / 4);
		graphics.fill(-6, -6, 6, 6, OUTLINE);
		graphics.fill(-5, -5, 5, 5, COLOR);
		graphics.fill(-2, -2, 2, 2, WHITE);
		graphics.pose().popMatrix();
	}

	private static Marker place(Minecraft client, Waypoint waypoint, int width, int height) {
		Vec3 target = new Vec3(waypoint.x(), waypoint.y() + 2, waypoint.z());
		var camera = client.gameRenderer.mainCamera();
		boolean ahead = target.subtract(camera.position()).dot(new Vec3(camera.forwardVector())) > 0;
		// -1 to 1 across the screen, up is positive. Mirrored for points behind the camera.
		Vec3 projected = client.gameRenderer.projectPointToScreen(target);
		double x = (ahead ? projected.x : -projected.x) * width / 2;
		double y = (ahead ? -projected.y : projected.y) * height / 2;

		double left = -width / 2.0 + EDGE_X;
		double top = -height / 2.0 + EDGE_TOP;
		double right = -left;
		double bottom = height / 2.0 - EDGE_BOTTOM;
		boolean inView = ahead && x >= left && x <= right && y >= top && y <= bottom;

		if (!inView) {
			// Along the line from the middle of the screen to the waypoint, up to the edge.
			double toEdge = Math.min(x == 0 ? Double.MAX_VALUE : (x < 0 ? left : right) / x,
					y == 0 ? Double.MAX_VALUE : (y < 0 ? top : bottom) / y);
			x = Math.clamp(x * toEdge, left, right);
			y = Math.clamp(y * toEdge, top, bottom);
		}

		return new Marker((int) Math.round(width / 2.0 + x), (int) Math.round(height / 2.0 + y), inView, waypoint.name(),
				Math.round(waypoint.distance(client.player.getX(), client.player.getZ())) + "m");
	}
}
