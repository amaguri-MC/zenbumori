package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.chameleon.ChameleonNet;
import amaguri.zenbumori.client.ActorSkins;
import amaguri.zenbumori.client.ClientEffects;
import amaguri.zenbumori.client.Sfx;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

/** 担当: chameleon（クライアント）。入口（シグネチャは変えない）。 */
public final class ChameleonClientInit {
	private ChameleonClientInit() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ChameleonNet.State.TYPE, (p, ctx) -> ChameleonClient.onState(p));
		ClientPlayNetworking.registerGlobalReceiver(ChameleonNet.PaintDown.TYPE, (p, ctx) -> ChameleonClient.onPaint(p));
		ActorSkins.register("paint:", PaintTextures::resolve);
		ClientEffects.register("chameleon.sfx", args -> {
			int bar = args.indexOf('|');
			String id = bar < 0 ? args : args.substring(0, bar);
			float pitch = 1f;
			try {
				if (bar >= 0) pitch = Float.parseFloat(args.substring(bar + 1));
			} catch (NumberFormatException ignored) {
			}
			if (!id.isEmpty()) Sfx.play(id, pitch);
		});
		ClientEffects.register("chameleon.found", args -> {
			ChameleonClient.foundAtMs = System.currentTimeMillis();
			Hints.show("found", "見つかったら自由に歩いて、みんなの隠れっぷりを見てまわれるよ");
			Sfx.play("minecraft:entity.ghast.scream", 0.55f);
			Sfx.play("minecraft:entity.enderman.stare", 0.8f);
			Sfx.play("minecraft:entity.warden.sonic_boom", 1.6f);
		});
		ClientEffects.register("chameleon.miss", args -> {
			ChameleonClient.missAtMs = System.currentTimeMillis();
			try {
				ChameleonClient.missCount = Integer.parseInt(args.trim());
			} catch (NumberFormatException e) {
				ChameleonClient.missCount++;
			}
			Hints.show("miss", "見逃された！ この回数がランキングになるよ");
			Sfx.play("minecraft:entity.experience_orb.pickup", 1.4f);
			Sfx.play("minecraft:block.note_block.xylophone", 1.8f);
		});
		HudElementRegistry.addLast(Zenbumori.id("chameleon_hud"), ChameleonHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(ChameleonClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(ChameleonClient::end));
	}
}
