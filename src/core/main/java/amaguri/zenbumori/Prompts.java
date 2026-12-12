package amaguri.zenbumori;

import amaguri.zenbumori.net.PromptPayload;
import amaguri.zenbumori.net.PromptResultPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** 1人に文字を入力してもらう（名前つけ等）。cb は空でない文字列でサーバースレッドで1回だけ呼ぶ。 */
public final class Prompts {
	private record Pending(int id, UUID player, int maxLen, Consumer<String> cb) {}

	private static final Map<Integer, Pending> PENDING = new HashMap<>();
	private static int nextId = 1;

	private Prompts() {}

	static void init() {
		ServerPlayNetworking.registerGlobalReceiver(PromptResultPayload.TYPE, (p, ctx) -> {
			Pending pd = PENDING.get(p.id());
			if (pd == null || !pd.player.equals(ctx.player().getUUID())) return;
			String t = p.text() == null ? "" : p.text().strip();
			if (t.isEmpty()) return;
			if (t.length() > pd.maxLen) t = t.substring(0, pd.maxLen);
			PENDING.remove(p.id());
			try {
				pd.cb.accept(t);
			} catch (Exception e) {
				Zenbumori.LOGGER.error("prompt callback failed", e);
			}
		});
	}

	/** 入力欄を開く。title は見出し、hint は入力欄の下の説明。 */
	public static void ask(ServerPlayer p, String title, String hint, int maxLen, Consumer<String> cb) {
		int id = nextId++;
		PENDING.put(id, new Pending(id, p.getUUID(), maxLen, cb));
		ServerPlayNetworking.send(p, new PromptPayload(id, title, hint, maxLen));
	}

	static void cancelAll() {
		PENDING.clear();
	}
}
