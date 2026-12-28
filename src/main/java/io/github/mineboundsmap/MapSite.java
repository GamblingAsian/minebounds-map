package io.github.mineboundsmap;

import io.github.mineboundsmap.core.Ground;
import io.github.mineboundsmap.core.Picture;
import io.github.mineboundsmap.core.SiteScript;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Gets the map from minebounds.com. The picture belongs to MineBounds, so it is not part of this mod. A copy stays in
 * the game's folder, like in a browser's cache, and is only downloaded again when the site has a new one.
 */
final class MapSite {
	private static final String SITE = "https://minebounds.com";
	private static final Path CACHE = FabricLoader.getInstance().getGameDir().resolve("mineboundsmap");
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(10))
			.build();

	private MapSite() { }

	static Picture picture() throws IOException, InterruptedException {
		Path file = CACHE.resolve("worldmap.webp");
		Path tag = CACHE.resolve("worldmap.etag");
		HttpRequest.Builder request = request("/assets/worldmap.webp");

		if (Files.exists(file) && Files.exists(tag)) {
			request.header("If-None-Match", Files.readString(tag));
		}

		try {
			HttpResponse<byte[]> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());

			if (response.statusCode() == 200) {
				// Read first, so that a broken download does not replace a good copy.
				Picture picture = Picture.readWebp(response.body());
				Files.createDirectories(CACHE);
				Files.deleteIfExists(tag);
				Files.write(file, response.body());

				if (response.headers().firstValue("etag").isPresent()) {
					Files.writeString(tag, response.headers().firstValue("etag").get());
				}

				return picture;
			}

			if (response.statusCode() != 304) {
				throw new IOException("The map got HTTP " + response.statusCode());
			}
		} catch (IOException e) {
			if (!Files.exists(file)) {
				throw e;
			}

			WorldMapClient.LOGGER.warn("Using the saved map", e);
		}

		return Picture.readWebp(Files.readAllBytes(file));
	}

	/** The map's position and the mines, or null. The map also works without them. */
	static SiteScript script() throws InterruptedException {
		Path file = CACHE.resolve("worldmap.js");
		Path name = CACHE.resolve("worldmap.js.name");

		try {
			var scripts = SiteScript.scripts(text("/worldmap"));

			// A script's name changes whenever what is in it does.
			if (Files.exists(file) && Files.exists(name) && scripts.contains(Files.readString(name))) {
				return SiteScript.read(Files.readString(file));
			}

			for (String script : scripts) {
				String content = text(script);
				SiteScript read = SiteScript.read(content);

				if (read != null) {
					Files.createDirectories(CACHE);
					Files.deleteIfExists(name);
					Files.writeString(file, content);
					Files.writeString(name, script);
					return read;
				}
			}

			WorldMapClient.LOGGER.warn("None of {} has the map's places", scripts);
		} catch (IOException | RuntimeException e) {
			WorldMapClient.LOGGER.warn("Could not read the map's places from the site", e);
		}

		try {
			return Files.exists(file) ? SiteScript.read(Files.readString(file)) : null;
		} catch (IOException | RuntimeException e) {
			WorldMapClient.LOGGER.warn("Could not read the saved places", e);
			return null;
		}
	}

	/** The land that the map is drawn from. */
	static Ground ground(Ground.Info info) throws IOException, InterruptedException {
		Path file = CACHE.resolve("ground.bin");
		Path name = CACHE.resolve("ground.bin.name");

		// Its name also changes whenever what is in it does.
		if (Files.exists(file) && Files.exists(name) && info.path().equals(Files.readString(name))) {
			try {
				return Ground.read(info, Files.readAllBytes(file));
			} catch (IOException e) {
				WorldMapClient.LOGGER.warn("The saved land is broken", e);
			}
		}

		HttpResponse<byte[]> response = HTTP.send(request(info.path()).build(), HttpResponse.BodyHandlers.ofByteArray());

		if (response.statusCode() != 200) {
			throw new IOException(info.path() + " got HTTP " + response.statusCode());
		}

		Ground ground = Ground.read(info, response.body());
		Files.createDirectories(CACHE);
		Files.deleteIfExists(name);
		Files.write(file, response.body());
		Files.writeString(name, info.path());
		return ground;
	}

	private static String text(String path) throws IOException, InterruptedException {
		HttpResponse<String> response = HTTP.send(request(path).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

		if (response.statusCode() != 200) {
			throw new IOException(path + " got HTTP " + response.statusCode());
		}

		return response.body();
	}

	private static HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create(SITE + path)).header("User-Agent", "mineboundsmap").timeout(Duration.ofSeconds(30));
	}
}
