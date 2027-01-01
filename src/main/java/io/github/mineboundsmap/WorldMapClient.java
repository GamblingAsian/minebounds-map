package io.github.mineboundsmap;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.mineboundsmap.core.Rock;
import io.github.mineboundsmap.core.Travel;
import io.github.mineboundsmap.core.Waypoint;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WorldMapClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("mineboundsmap");

	static KeyMapping open;
	static MapConfig config;
	/** The player's rank, A to Z, or 0 while the server has not told it. */
	static char rank;
	/** Where the player wants to go, or null. Kept until they get there or close the game. */
	static Waypoint waypoint;

	@Override
	public void onInitializeClient() {
		config = MapConfig.load();

		// Every launch, with no setting to turn it off. The result is shown once you join a world.
		AutoUpdater.start();

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("mineboundsmap", "waypoint"), new WaypointRenderer());

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("mineboundsmap", "main"));
		open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mineboundsmap.open", InputConstants.KEY_U, category));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (open.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					// Tells apart the open world and places like private mines, whose coordinates mean something else.
					LOGGER.info("Map opened in {}", client.player.level().dimension());
					client.gui.setScreen(new WorldMapScreen());
				}
			}

			Deaths.tick(client);

			if (waypoint != null && here(waypoint)
					&& waypoint.reached(client.player.getX(), client.player.getY(), client.player.getZ())) {
				say("You reached " + waypoint.name() + ".", ChatFormatting.GREEN);
				waypoint = null;
			}

			if (client.gui.screen() instanceof WorldMapScreen) {
				SharedRocks.tick();
			}

			if (client.player != null && AutoUpdater.notice != null) {
				say(AutoUpdater.notice, ChatFormatting.GREEN);
				AutoUpdater.notice = null;
			}
		});

		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> {
			Rock rock = Rocks.hit(client);

			if (rock != null) {
				say(rock.name() + " saved on your map. You have found " + Rocks.count(rock.gem()) + " so far.",
						rock.gem() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA);
			}

			// The hit goes on as usual.
			return false;
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			rank = 0;
			client.execute(Deaths::disconnected);
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("updateworldmap").executes(context -> {
					say("Checking GitHub for updates...", ChatFormatting.GRAY);
					AutoUpdater.checkNow();
					return 1;
				})));
	}

	/** Called by the mixin for every boss bar the server sends or renames. */
	public static void onBossBar(String text) {
		char read = Travel.rank(text);

		if (read != 0) {
			rank = read;
		}
	}

	/** The dimension the player is in, or null. */
	static String world() {
		var player = Minecraft.getInstance().player;
		return player == null ? null : player.level().dimension().toString();
	}

	static boolean here(Waypoint waypoint) {
		return waypoint.world().equals(world());
	}

	static void say(String text, ChatFormatting color) {
		Minecraft.getInstance().gui.hud.getChat()
				.addClientSystemMessage(Component.literal("[MineBounds Map] " + text).withStyle(color));
	}
}
