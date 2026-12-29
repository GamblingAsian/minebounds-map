package io.github.mineboundsmap;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import io.github.mineboundsmap.core.Rock;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;

/**
 * The rocks that everyone with this mod found, from the online list in the rock-list folder of the repository. Only the
 * kind of a rock and its coordinates are sent, never who found it. Without the list, the map shows the player's own rocks.
 */
final class SharedRocks {
	/** Where the list is. Empty turns sharing off. */
	static String server = "https://minebounds-rocks.ryho7062.workers.dev";
	/** What the list held last time. */
	static List<Rock> all = List.of();

	private static final long EVERY_MS = 30_000;
	private static final Gson GSON = new Gson();
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	/** One request at a time and in order, so that a rock that was just removed is not sent again. */
	private static final ExecutorService WORK = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "MineBounds Map rocks");
		thread.setDaemon(true);
		return thread;
	});

	private static long last;

	private SharedRocks() { }

	private record Body(List<Rock> rocks) { }

	private static boolean on() {
		return !server.isEmpty() && WorldMapClient.config.shareRocks;
	}

	/** Called every tick while the map is open. */
	static void tick() {
		if (on() && (last == 0 || System.nanoTime() - last > EVERY_MS * 1_000_000)) {
			sync();
		}
	}

	/** Sends the player's rocks that the list lacks, and gets everyone's. */
	static void sync() {
		if (on()) {
			List<Rock> missing = Rocks.found().stream().filter(rock -> all.stream().noneMatch(rock::same)).toList();

			// The list takes 200 at a time.
			for (int from = 200; from < missing.size(); from += 200) {
				ask("POST", missing.subList(from, Math.min(from + 200, missing.size())));
			}

			ask(missing.isEmpty() ? "GET" : "POST", missing.subList(0, Math.min(200, missing.size())));
		}
	}

	/** Removes a rock for everyone. */
	static void remove(Rock rock) {
		all = all.stream().filter(other -> !other.same(rock)).toList();

		if (on()) {
			ask("DELETE", List.of(rock));
		}
	}

	private static void ask(String method, List<Rock> rocks) {
		last = System.nanoTime();
		HttpRequest request = HttpRequest.newBuilder(URI.create(server + "/rocks"))
				.timeout(Duration.ofSeconds(15))
				.header("User-Agent", "MineBoundsMap")
				.method(method, method.equals("GET") ? HttpRequest.BodyPublishers.noBody()
						: HttpRequest.BodyPublishers.ofString(GSON.toJson(new Body(rocks))))
				.build();

		WORK.execute(() -> {
			try {
				HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());

				if (response.statusCode() != 200) {
					throw new IOException("HTTP " + response.statusCode());
				}

				List<Rock> listed = List.copyOf(GSON.fromJson(response.body(), Body.class).rocks());

				Minecraft.getInstance().execute(() -> {
					if (!listed.equals(all)) {
						all = listed;
						WorldMap.refresh();
					}
				});
			} catch (IOException | JsonParseException | NullPointerException e) {
				// The player's own rocks are still saved here, and are sent the next time.
				WorldMapClient.LOGGER.warn("Could not reach the list of shared rocks: {}", e.toString());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
	}
}
