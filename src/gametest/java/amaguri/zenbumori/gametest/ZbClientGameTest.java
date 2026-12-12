package amaguri.zenbumori.gametest;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.Stage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

/**
 * 実機の通し撮影。環境変数 ZB_CHAPTERS（例 "FARM,IKUSEI"）で章を絞れる（無ければ全部）。
 * 各章：/zenbu goto → 待つ → スクショ2枚。ログは ZB_TEST。スクショは run/screenshots。
 */
public class ZbClientGameTest implements FabricClientGameTest {
	private static void log(String fmt, Object... a) {
		System.out.println("ZB_TEST " + String.format(fmt, a));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext sp = context.worldBuilder()
				.setUseConsistentSettings(false)
				.adjustSettings(c -> {
					c.setSeed("20261212");
					c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
					c.setAllowCommands(true);
				})
				.create()) {
			var server = sp.getServer();
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("difficulty peaceful");
			// マップの建設を待つ（最大 60 秒）
			for (int i = 0; i < 60; i++) {
				context.waitTicks(20);
				boolean built = server.computeOnServer(s -> Stage.isBuilt(s));
				if (built) break;
			}
			boolean builtNow = server.computeOnServer(s -> Stage.isBuilt(s));
			log("built=%s", builtNow);
			context.waitTicks(40);
			sp.getConnection().waitForChunksRender();
			context.takeScreenshot("00_lobby");

			String only = System.getenv("ZB_CHAPTERS");
			for (Chapter ch : Chapter.values()) {
				if (ch == Chapter.IDLE) continue;
				if (only != null && !only.isBlank() && !(("," + only + ",").contains("," + ch.name() + ","))) continue;
				server.runCommand("zenbu goto " + ch.name().toLowerCase());
				context.waitTicks(60);
				try {
					sp.getConnection().waitForChunksRender();
				} catch (Exception ignored) {
				}
				context.takeScreenshot(String.format("%02d_%s_a", ch.ordinal(), ch.name().toLowerCase()));
				context.waitTicks(200);
				context.takeScreenshot(String.format("%02d_%s_b", ch.ordinal(), ch.name().toLowerCase()));
				String now = server.computeOnServer(s -> Director.chapter(s).name());
				log("chapter %s now=%s", ch, now);
			}
		}
	}
}
