package amaguri.zenbumori.client;

import amaguri.zenbumori.net.StatePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** サーバーから届いた進行の状態（読むだけ）。 */
public final class ClientState {
	/** 章の名前（Chapter.name()）。 */
	public static String chapter = "IDLE";
	/** ヒロインの名前（まだなら空）。 */
	public static String heroineName = "";
	/** 代表者の UUID 文字列。 */
	public static String rep = "";
	public static String objective = "";

	private ClientState() {}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (p, ctx) -> {
			chapter = p.chapter();
			heroineName = p.heroineName();
			rep = p.rep();
			objective = p.objective();
		});
	}

	/** 名前（まだ無ければ「たまご」）。 */
	public static String name() {
		return heroineName == null || heroineName.isBlank() ? "たまご" : heroineName;
	}
}
