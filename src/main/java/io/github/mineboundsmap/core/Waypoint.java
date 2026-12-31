package io.github.mineboundsmap.core;

/** A spot to run to, in block coordinates. world is the dimension it is in, because others have the same coordinates. */
public record Waypoint(String name, double x, double y, double z, String world) {
	private static final double NEAR = 6;
	/** High enough for a tree or a roof, whose top is what the map shows. Lower than the next island above or below. */
	private static final double NEAR_UP = 20;

	/** Blocks to walk, without the height. */
	public double distance(double fromX, double fromZ) {
		return Math.hypot(x - fromX, z - fromZ);
	}

	public boolean reached(double fromX, double fromY, double fromZ) {
		return distance(fromX, fromZ) <= NEAR && Math.abs(y - fromY) <= NEAR_UP;
	}
}
