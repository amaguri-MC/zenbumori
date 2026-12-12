package amaguri.zenbumori.chameleon;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** 担当: chameleon。入口（シグネチャは変えない）。 */
public final class ChameleonInit {
	private ChameleonInit() {}

	public static void init() {
		amaguri.zenbumori.ScreenGames.addSkipHandler(Chameleon::skipNow);
		ChameleonNet.register();
		ServerPlayNetworking.registerGlobalReceiver(ChameleonNet.PaintUp.TYPE, (p, ctx) -> Chameleon.onPaint(ctx.player(), p.data()));
		ServerPlayNetworking.registerGlobalReceiver(ChameleonNet.Action.TYPE, (p, ctx) -> Chameleon.onAction(ctx.player(), p.action()));
		ServerTickEvents.END_SERVER_TICK.register(Chameleon::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> s.execute(() -> Chameleon.onJoin(handler.getPlayer())));
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> Chameleon.onServerStopped());
	}
}
