package amaguri.zenbumori.fps;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** 担当: fps。入口（シグネチャは変えない）。 */
public final class FpsInit {
	private FpsInit() {}

	public static void init() {
		FpsItems.init();
		PayloadTypeRegistry.serverboundPlay().register(FpsSpecialPayload.TYPE, FpsSpecialPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(FpsSpecialPayload.TYPE, (payload, context) -> FpsGame.special(context.player()));
		Director.register(Chapter.FPS, new FpsLogic());
	}
}
