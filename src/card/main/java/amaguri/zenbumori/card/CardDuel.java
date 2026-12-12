package amaguri.zenbumori.card;

import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;

/** 呪いのカードデュエルの入口（horror が呼ぶ）。シグネチャは契約どおり。中身は card 担当。 */
public final class CardDuel {
	private CardDuel() {}

	/** 画面ゲーム card を開く（代表者・観戦）。勝ち/skip で done(true)、負けで done(false)。 */
	public static void start(MinecraftServer s, Consumer<Boolean> done) {
		done.accept(true);
	}

	public static boolean isRunning() {
		return false;
	}
}
