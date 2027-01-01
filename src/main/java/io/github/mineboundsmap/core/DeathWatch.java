package io.github.mineboundsmap.core;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Notices deaths. The server may send a player who died away without the game's own death, so this also counts: on
 * MineBounds nobody can teleport within 10 seconds of being hurt, so who is moved away in that time has died. Either
 * way, it is only a death with something to go back for if items are gone a little later.
 */
public final class DeathWatch {
	private static final int HURT = 200;
	/** Until the inventory has arrived after the respawn. */
	private static final int SETTLE = 60;
	private static final int JUMP = 16;
	private static final int BAG_EVERY = 5;
	private static final int BAGS = 5;

	/** The inventory of the last second, oldest first. Items may be gone shortly before the player is moved. */
	private final ArrayDeque<Map<String, Integer>> bags = new ArrayDeque<>();
	private int tick;
	private int hurt;
	private String world;
	private double x;
	private double y;
	private double z;
	private float health;
	private int settle;
	private Death death;

	public DeathWatch() {
		reset();
	}

	public void reset() {
		bags.clear();
		hurt = tick - HURT - 1;
		world = null;
		settle = 0;
		death = null;
	}

	/** Whether it is waiting for the inventory after a death. */
	public boolean busy() {
		return death != null;
	}

	/** Once per tick. Returns a death when it is clear what was lost, or null. */
	public Death tick(String world, double x, double y, double z, float health, Supplier<Map<String, Integer>> bag, long time) {
		tick++;
		Death result = null;

		if (death != null) {
			if (health <= 0) {
				settle = SETTLE;
			} else if (--settle <= 0) {
				Map<String, Integer> lost = more(death.lost(), bag.get());
				result = lost.isEmpty() ? null : new Death(death.world(), death.x(), death.y(), death.z(), death.time(), lost);
				reset();
			}
		} else if (this.world != null) {
			if (health < this.health) {
				hurt = tick;
			}

			boolean moved = !world.equals(this.world) || Math.hypot(Math.hypot(x - this.x, z - this.z), y - this.y) > JUMP;

			if (health <= 0 || moved && tick - hurt <= HURT) {
				death = new Death(this.world, this.x, this.y, this.z, time, bags.isEmpty() ? Map.of() : bags.getFirst());
				settle = SETTLE;
			}
		}

		if (death == null && health > 0 && tick % BAG_EVERY == 0) {
			bags.addLast(bag.get());

			if (bags.size() > BAGS) {
				bags.removeFirst();
			}
		}

		this.world = world;
		this.x = x;
		this.y = y;
		this.z = z;
		this.health = health;
		return result;
	}

	/** What the first has more of than the second. */
	public static Map<String, Integer> more(Map<String, Integer> first, Map<String, Integer> second) {
		Map<String, Integer> more = new LinkedHashMap<>();
		first.forEach((name, count) -> {
			int left = count - second.getOrDefault(name, 0);

			if (left > 0) {
				more.put(name, left);
			}
		});
		return more;
	}
}
