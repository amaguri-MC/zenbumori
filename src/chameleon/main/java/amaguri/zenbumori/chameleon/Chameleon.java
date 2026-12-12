package amaguri.zenbumori.chameleon;

import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;

/** 擬態かくれんぼの入口（horror が呼ぶ）。シグネチャは契約どおり。中身は chameleon 担当。 */
public final class Chameleon {
	private Chameleon() {}

	/** 全員を隠れ部屋へ → 準備 60 秒 → 鬼 60 秒 → 結果発表 → done.accept("end")。 */
	public static void start(MinecraftServer s, Consumer<String> done) {
		done.accept("end");
	}

	/** 即終了・後片付け（done は呼ばない）。 */
	public static void stop(MinecraftServer s) {
	}

	public static boolean isRunning() {
		return false;
	}
}
