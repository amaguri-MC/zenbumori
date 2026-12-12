package amaguri.zenbumori.race.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.client.ClientEffects;
import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.race.KartEntity;
import amaguri.zenbumori.race.RaceInit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

/** 担当: race（クライアント）。入口（シグネチャは変えない）。 */
public final class RaceClientInit {
	private RaceClientInit() {}

	public static void init() {
		EntityRendererRegistry.register(RaceInit.KART, KartRenderer::new);
		EntityRendererRegistry.register(RaceInit.OBJ, RaceObjRenderer::new);
		KartEntity.clientDriver = KartControl::drive;

		ClientTickEvents.START_CLIENT_TICK.register(KartControl::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(KartControl::endTick);

		ClientEffects.register("race.hud", RaceHud::onHud);
		ClientEffects.register("race.count", RaceHud::count);
		ClientEffects.register("race.lap", RaceHud::lap);
		ClientEffects.register("race.finish", RaceHud::finish);
		ClientEffects.register("race.end", a -> {
			RaceHud.reset();
			KartControl.cutReset();
		});
		ClientEffects.register("race.cut", a -> {
			String[] p = a.split(",");
			try {
				KartControl.cutTarget = new net.minecraft.world.phys.Vec3(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]));
				KartControl.cutStartMs = System.currentTimeMillis();
			} catch (RuntimeException ignored) {
			}
		});
		ClientEffects.register("race.grow", a -> {
			KartControl.growStartMs = System.currentTimeMillis();
			KartControl.growMs = Math.max(500, parse(a, 3500));
			KartControl.shakeUntilMs = System.currentTimeMillis() + 900;
			RaceHud.flashMs = System.currentTimeMillis();
		});
		ClientEffects.register("race.shake", a -> KartControl.shakeUntilMs = System.currentTimeMillis() + 600);
		ClientEffects.register("race.spin", a -> {
			KartControl.pendingSpin = parse(a, 30);
			RaceHud.hint("spin", "スピン！ バナナやトゲボールに当たるとクルクル回って遅くなる");
		});
		ClientEffects.register("race.boost", a -> {
			KartControl.pendingBoost = parse(a, 40);
			Sfx.play(SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.7f);
		});
		ClientEffects.register("race.chibi_hit", a -> Sfx.play(SoundEvents.NOTE_BLOCK_PLING, 2.0f));
		ClientEffects.register("race.respawn", a -> {
			RaceHud.hint("respawn", "コースアウト！ コースの上に戻したよ（近道はできない）");
			String[] p = a.split(",");
			if (p.length == 4) {
				try {
					KartControl.pendingRespawn = new double[] {Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3])};
				} catch (NumberFormatException ignored) {
				}
			}
		});

		HudElementRegistry.addLast(Zenbumori.id("race_hud"), (g, delta) -> RaceHud.draw(g));
		// レース中はバニラの HUD を隠す
		Identifier[] hide = {VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR,
			VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL,
			VanillaHudElements.CROSSHAIR, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS, VanillaHudElements.OVERLAY_MESSAGE};
		for (Identifier id : hide) {
			if (id == null) continue;
			HudElementRegistry.replaceElement(id, old -> (HudElement) (g, delta) -> {
				if (!"RACE".equals(ClientState.chapter)) old.extractRenderState(g, delta);
			});
		}
	}

	private static int parse(String s, int def) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return def;
		}
	}
}
