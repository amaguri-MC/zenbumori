package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 初めての操作・仕組みが出た瞬間の短いヒント（同じヒントは 2 回出さない）。 */
final class Hints {
	private static final Set<String> SHOWN = new HashSet<>();
	private static String text = "";
	private static long atMs = 0;
	private static final long SHOW_MS = 4500;

	private Hints() {}

	static void show(String key, String t) {
		if (!SHOWN.add(key)) return;
		text = t;
		atMs = System.currentTimeMillis();
		Sfx.play("minecraft:block.note_block.chime", 1.8f);
	}

	/** 上の真ん中（カウントの下）に出す。 */
	static void draw(GuiGraphicsExtractor g, Font font, int W, int y) {
		long age = System.currentTimeMillis() - atMs;
		if (atMs == 0 || age > SHOW_MS || text.isEmpty()) return;
		float in = Pop.easeOutBack(age / 250f);
		int alpha = age > SHOW_MS - 400 ? (int) (255 * (SHOW_MS - age) / 400f) : 255;
		if (alpha < 8) return;
		int a = alpha << 24;
		String s = "ヒント　" + text;
		int w = font.width(s) + 16;
		int x = W / 2 - w / 2, yy = (int) (y - 8 + 8 * in);
		g.fill(x, yy, x + w, yy + 15, (Math.min(alpha, 0xE0) << 24) | 0x140E1E);
		g.fill(x, yy, x + 3, yy + 15, a | 0x3FE0C5);
		Draw.text(g, font, s, x + 8, yy + 4, a | 0xFFF4E0, 1f);
	}
}
