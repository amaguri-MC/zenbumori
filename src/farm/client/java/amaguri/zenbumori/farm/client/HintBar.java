package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.Draw;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 画面ゲーム用の初出ヒント（View 側。sim には触らない＝決定性に影響しない）。
 * 同じキーは 1 回だけ（クライアントの起動中ずっと覚える）。6 秒で消える。
 */
public final class HintBar {
	private static final Set<String> SEEN = new HashSet<>();
	private static String current = "";
	private static long shownAt = 0;

	private HintBar() {}

	/** 画面ゲームを開いた時（前のヒントを消す。見たことは忘れない）。 */
	public static void reset() {
		current = "";
	}

	/** 初めてなら出す。 */
	public static void offer(String key, String text) {
		if (SEEN.add(key)) {
			current = text;
			shownAt = System.currentTimeMillis();
		}
	}

	public static void draw(GuiGraphicsExtractor g, Font font, int w, int y) {
		if (current.isEmpty()) return;
		if (System.currentTimeMillis() - shownAt > 6000) {
			current = "";
			return;
		}
		String t = "ヒント：" + current;
		int tw = (int) Math.min(w - 8, font.width(t) * 0.9f + 14);
		int x = (w - tw) / 2;
		g.fill(x, y, x + tw, y + 11, 0xC0102010);
		g.fill(x, y, x + 2, y + 11, 0xFF80E0A0);
		Draw.centered(g, font, t, w / 2f, y + 2, 0xFFD8FFE0, 0.9f);
	}
}
