package io.github.mineboundsmap.core;

import java.util.List;

/** A Shard Rock or Gem Rock that the player found, in block coordinates. */
public record Rock(boolean gem, double x, double y, double z) {
	/** Rocks closer than this are the same one. The server may place it a bit differently each time. */
	private static final double SAME = 1.5;

	/** Whether this item model is part of a Gem Rock, or null if it is not part of a rock. */
	public static Boolean gem(String model) {
		return model.startsWith("modelengine:gem_cluster/") ? Boolean.TRUE
				: model.startsWith("modelengine:shards_cluster/") ? Boolean.FALSE : null;
	}

	public String name() {
		return gem ? "Gem Rock" : "Shard Rock";
	}

	public boolean same(Rock other) {
		return gem == other.gem && Math.abs(x - other.x) < SAME && Math.abs(y - other.y) < SAME && Math.abs(z - other.z) < SAME;
	}

	public Place place() {
		Layer layer = gem ? Layer.GEM_ROCKS : Layer.SHARD_ROCKS;
		return new Place(layer, layer.icon, name(), "Found by you", null, x, y, z, List.of(), List.of(), List.of(), null);
	}
}
