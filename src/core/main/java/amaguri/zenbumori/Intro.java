package amaguri.zenbumori;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * 待機（IDLE）の世話：マップが無ければ建てる → 全員をスタート地点へ → 「/zenbu start で開始」。
 * start で INTRO へ（INTRO の中身は farm 担当）。
 */
final class Intro {
	private static boolean building = false;

	private Intro() {}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Intro::tick);
	}

	private static void tick(MinecraftServer s) {
		if (Director.chapter(s) != Chapter.IDLE || Director.serverTicks() % 20 != 0) return;
		if (Stage.level(s) == null) return;
		if (!Stage.isBuilt(s)) {
			if (!building && !s.getPlayerList().getPlayers().isEmpty()) {
				building = true;
				Director.objective(s, "マップを建設中…（少し待ってね）");
				Stage.buildAll(s, () -> {
					building = false;
					for (ServerPlayer p : Director.party(s)) {
						Stage.tp(p, "farm.spawn");
						p.setGameMode(GameType.ADVENTURE);
					}
					Director.objective(s, "準備ができたらチャットで /zenbu start");
				});
			}
			return;
		}
		if (Director.objective().isEmpty()) Director.objective(s, "準備ができたらチャットで /zenbu start");
		// 迷子防止：ステージの外にいる人をスタートへ
		for (ServerPlayer p : Director.party(s)) {
			if (p.level() != Stage.level(s)) {
				Stage.tp(p, "farm.spawn");
				p.setGameMode(GameType.ADVENTURE);
			}
		}
	}

	static void start(MinecraftServer s) {
		Director.goTo(s, Chapter.INTRO);
	}
}
