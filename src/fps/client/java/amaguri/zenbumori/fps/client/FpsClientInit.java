package amaguri.zenbumori.fps.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.client.ClientEffects;
import amaguri.zenbumori.client.ClientState;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** 担当: fps（クライアント）。入口（シグネチャは変えない）。 */
public final class FpsClientInit {
	private FpsClientInit() {}

	/** 章に入る前のカメラ（FPS の間だけ一人称に固定し、出たら戻す）。 */
	private static CameraType previousCamera = null;

	/** FPS 章の間か。 */
	public static boolean active() {
		return "FPS".equals(ClientState.chapter);
	}

	public static void init() {
		ClientEffects.register("fps.jigen", a -> FpsFx.startJigen());
		ClientEffects.register("fps.curse", a -> FpsFx.startCurse());
		ClientEffects.register("fps.hud", FpsHud::onHud);
		ClientEffects.register("fps.shot", a -> FpsHud.onShot());
		ClientEffects.register("fps.hit", FpsHud::onHit);
		ClientEffects.register("fps.hurt", FpsHud::onHurt);
		ClientEffects.register("fps.reset", a -> {
			FpsFx.stopJigen();
			FpsHud.reset();
		});

		ClientTickEvents.END_CLIENT_TICK.register(FpsClientInit::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			FpsFx.stopAll();
			FpsHud.reset();
			restoreCamera(client);
		});

		// バニラの HUD（ホットバー・ハート・空腹・経験値・十字・手持ち名など）は FPS の間だけ描かない
		List<Identifier> vanilla = List.of(VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR,
			VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
			VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP,
			VanillaHudElements.MOB_EFFECTS);
		for (Identifier id : vanilla) {
			try {
				HudElementRegistry.replaceElement(id, previous -> (g, delta) -> {
					if (!active()) previous.extractRenderState(g, delta);
				});
			} catch (RuntimeException e) {
				Zenbumori.LOGGER.warn("fps: could not wrap HUD element {}", id, e);
			}
		}
		HudElementRegistry.addLast(Zenbumori.id("fps_hud"), FpsHud::render);
		HudElementRegistry.addLast(Zenbumori.id("fps_fx"), FpsFx::render);
	}

	private static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			return;
		}
		if (active()) {
			if (previousCamera == null) previousCamera = mc.options.getCameraType();
			if (mc.options.getCameraType() != CameraType.FIRST_PERSON) mc.options.setCameraType(CameraType.FIRST_PERSON);
			FpsHud.tick(mc);
		} else {
			restoreCamera(mc);
		}
	}

	private static void restoreCamera(Minecraft mc) {
		if (previousCamera != null) {
			mc.options.setCameraType(previousCamera);
			previousCamera = null;
		}
	}
}
