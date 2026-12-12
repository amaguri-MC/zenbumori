package amaguri.zenbumori.fps.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.client.ClientEffects;
import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.fps.FpsReadyPayload;
import amaguri.zenbumori.fps.FpsSpecialPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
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

	private static KeyMapping specialKey;

	/** スペシャルのキーの名前（HUD に出す）。 */
	static String specialKeyName() {
		return specialKey == null ? "R" : specialKey.getTranslatedKeyMessage().getString();
	}

	/** 肩越しカメラを効かせるか（Mixin から呼ぶ）。 */
	public static boolean shoulderActive() {
		Minecraft mc = Minecraft.getInstance();
		return active() && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK;
	}

	/** FPS 章の間か。 */
	public static boolean active() {
		return "FPS".equals(ClientState.chapter);
	}

	public static void init() {
		ClientEffects.register("fps.jigen", a -> FpsFx.startJigen());
		ClientEffects.register("fps.curse", FpsFx::startCurse);
		ClientEffects.register("fps.howto", FpsHud::onHowto);
		ClientEffects.register("fps.hud", FpsHud::onHud);
		ClientEffects.register("fps.shot", a -> FpsHud.onShot());
		ClientEffects.register("fps.bomb", a -> FpsHud.onBomb());
		ClientEffects.register("fps.charged", a -> FpsHud.onCharged());
		KeyMapping.Category category = KeyMapping.Category.register(Zenbumori.id("fps"));
		specialKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.zenbumori.fps_special", InputConstants.KEY_R, category));
		ClientEffects.register("fps.hit", FpsHud::onHit);
		ClientEffects.register("fps.hurt", FpsHud::onHurt);
		ClientEffects.register("fps.reset", a -> {
			FpsHud.howtoReset();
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
			// 三人称の後ろ視点に固定（画面中央が照準）
			if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			FpsHud.tick(mc);
			if (FpsHud.howtoOpen() && (com.mojang.blaze3d.platform.InputConstants.isKeyDown(mc.getWindow(), com.mojang.blaze3d.platform.InputConstants.KEY_RETURN)
				|| com.mojang.blaze3d.platform.InputConstants.isKeyDown(mc.getWindow(), com.mojang.blaze3d.platform.InputConstants.KEY_Z))) {
				if (FpsHud.howtoClose()) ClientPlayNetworking.send(new FpsReadyPayload());
			}
			float pitch = FpsFx.lookPitch(mc.player.getXRot());
			if (!Float.isNaN(pitch)) mc.player.setXRot(pitch);
			while (specialKey.consumeClick()) ClientPlayNetworking.send(new FpsSpecialPayload());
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
