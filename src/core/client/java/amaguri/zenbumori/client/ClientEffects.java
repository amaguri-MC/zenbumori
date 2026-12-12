package amaguri.zenbumori.client;

import amaguri.zenbumori.net.EffectPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** サーバーの Director.effect(id, args) を受ける。担当が register(id, handler) する。handler はメインスレッドで呼ばれる。 */
public final class ClientEffects {
	private static final Map<String, Consumer<String>> HANDLERS = new HashMap<>();

	private ClientEffects() {}

	public static void register(String id, Consumer<String> handler) {
		HANDLERS.put(id, handler);
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(EffectPayload.TYPE, (p, ctx) -> {
			Consumer<String> h = HANDLERS.get(p.id());
			if (h != null) h.accept(p.args());
		});
	}
}
