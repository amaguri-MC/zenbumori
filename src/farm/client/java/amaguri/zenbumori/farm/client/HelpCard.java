package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.Draw;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 「遊び方」カードの描画。全画面の暗幕＋中央のパネル（目的・操作・勝ち負け・コツ）。リトライ時は 1 行版。 */
public final class HelpCard {
	private HelpCard() {}

	/** keys は {キー, 説明} の並び。win は「勝ち／負け」の説明、tip はコツ 1 つ。oneLine はリトライ時の 1 行。 */
	public record Page(String title, int accent, String goal, String[][] keys, String win, String tip, String oneLine) {}

	/** 画面ゲームの「いまの目的」1 行（上の帯）。y は GUI 座標。 */
	public static void objective(GuiGraphicsExtractor g, Font font, int w, int y, String text) {
		int tw = (int) Math.min(w - 8, font.width(text) * 0.9f + 14);
		int x = (w - tw) / 2;
		g.fill(x, y, x + tw, y + 11, 0xB0000010);
		g.fill(x, y + 10, x + tw, y + 11, 0x80FFD070);
		Draw.centered(g, font, text, w / 2f, y + 2, 0xFFFFE9A0, 0.9f);
	}

	public static void render(GuiGraphicsExtractor g, Font font, int w, int h, Page p, boolean shortMode, int t) {
		g.fill(0, 0, w, h, shortMode ? 0xB0000000 : 0xD8000008);
		boolean blink = (t / 12) % 2 == 0;
		String prompt = "Z / Space / Enter：" + (shortMode ? "はじめる" : "わかった！ はじめる");
		if (shortMode) {
			int pw = Math.min(w - 16, 360);
			int x = (w - pw) / 2, y = h / 2 - 22;
			Draw.box(g, x, y, pw, 44, 0xFF14141C, 0xFFE8E0C0);
			g.fill(x, y, x + 4, y + 44, 0xFF000000 | p.accent());
			List<String> ls = Draw.wrap(font, p.oneLine(), pw - 20);
			int ty = y + 6;
			for (String l : ls) {
				Draw.plain(g, font, l, x + 10, ty, 0xFFFFFFFF);
				ty += 11;
			}
			if (blink) Draw.plain(g, font, prompt, x + pw - 6 - font.width(prompt), y + 44 - 12, 0xFFFFE060);
			return;
		}
		int pw = 330;
		int inner = pw - 24;
		List<String> goal = Draw.wrap(font, p.goal(), inner - 40);
		List<String> win = Draw.wrap(font, p.win(), inner - 40);
		List<String> tip = Draw.wrap(font, p.tip(), inner - 40);
		int keyW = 74;
		List<List<String>> keyLines = new ArrayList<>();
		int keysH = 0;
		for (String[] k : p.keys()) {
			List<String> d = Draw.wrap(font, k[1], inner - keyW - 8);
			keyLines.add(d);
			keysH += Math.max(12, d.size() * 10 + 2) + 2;
		}
		int total = 26 + sec(goal) + 4 + 11 + keysH + 4 + sec(win) + 4 + sec(tip) + 8 + 12 + 6;
		float f = Math.min(1.5f, Math.min((h - 12f) / total, (w - 12f) / pw));
		f = Math.max(0.5f, f);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(w / 2f - pw * f / 2f, h / 2f - total * f / 2f);
		pose.scale(f, f);
		Draw.box(g, 0, 0, pw, total, 0xFF14141C, 0xFFE8E0C0);
		g.fill(0, 0, pw, 20, 0xFF000000 | p.accent());
		Draw.text(g, font, "遊び方　" + p.title(), 10, 6, 0xFFFFFFFF, 1.1f);
		int y = 26;
		y = section(g, font, "目的", 0xFFFFD070, goal, y, 12, inner);
		y += 4;
		Draw.plain(g, font, "そうさ", 12, y, 0xFFFFD070);
		y += 11;
		for (int i = 0; i < keyLines.size(); i++) {
			List<String> d = keyLines.get(i);
			int rh = Math.max(12, d.size() * 10 + 2);
			Draw.box(g, 12, y, keyW, rh, 0xFF2A2A38, 0xFF8C8CA8);
			Draw.centered(g, font, p.keys()[i][0], 12 + keyW / 2f, y + rh / 2f - 4, 0xFFFFFFFF, 1.0f);
			int dy = y + (rh - d.size() * 10) / 2 + 1;
			for (String l : d) {
				Draw.plain(g, font, l, 12 + keyW + 8, dy, 0xFFE8E8F0);
				dy += 10;
			}
			y += rh + 2;
		}
		y += 4;
		y = section(g, font, "勝ち負け", 0xFF90E090, win, y, 12, inner);
		y += 4;
		y = section(g, font, "コツ", 0xFF80D0FF, tip, y, 12, inner);
		y += 8;
		if (blink) Draw.centered(g, font, prompt, pw / 2f, y, 0xFFFFE060, 1.0f);
		pose.popMatrix();
	}

	private static int sec(List<String> lines) {
		return Math.max(11, lines.size() * 10);
	}

	private static int section(GuiGraphicsExtractor g, Font font, String head, int headColor, List<String> lines, int y, int x, int inner) {
		Draw.plain(g, font, head, x, y, headColor);
		int ty = y + 11;
		for (String l : lines) {
			Draw.plain(g, font, l, x + 40, ty - 11, 0xFFF4F4F8);
			ty += 10;
		}
		return y + Math.max(11, lines.size() * 10);
	}
}
