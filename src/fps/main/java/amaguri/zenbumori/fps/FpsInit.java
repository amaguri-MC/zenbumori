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
		// ワールドの保存と同じ時点で塗りの元ブロックも保存する（再起動で塗りが残らないように）
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.BEFORE_SAVE.register((s, flush, force) -> {
			if (amaguri.zenbumori.Director.chapter(s) == amaguri.zenbumori.Chapter.FPS) FpsPaint.flush(s);
		});
		PayloadTypeRegistry.serverboundPlay().register(FpsSpecialPayload.TYPE, FpsSpecialPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(FpsReadyPayload.TYPE, FpsReadyPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(FpsReadyPayload.TYPE, (payload, context) -> FpsGame.howtoRead(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(FpsSpecialPayload.TYPE, (payload, context) -> FpsGame.special(context.player()));
		Director.register(Chapter.FPS, new FpsLogic());
	}
}
