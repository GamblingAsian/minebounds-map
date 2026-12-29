package io.github.mineboundsmap.mixin;

import io.github.mineboundsmap.WorldMapClient;
import java.util.UUID;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads the player's rank from the server's boss bar. TAIL runs once, on the client thread.
 * require = 0: if the method is renamed, the game still starts.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@Inject(method = "handleBossUpdate", at = @At("TAIL"), require = 0)
	private void mineboundsmap$bossBar(ClientboundBossEventPacket packet, CallbackInfo ci) {
		packet.dispatch(new ClientboundBossEventPacket.Handler() {
			public void add(UUID id, Component name, float progress, BossEvent.BossBarColor color,
					BossEvent.BossBarOverlay overlay, boolean darken, boolean music, boolean fog) {
				WorldMapClient.onBossBar(name.getString());
			}

			public void updateName(UUID id, Component name) {
				WorldMapClient.onBossBar(name.getString());
			}
		});
	}
}
