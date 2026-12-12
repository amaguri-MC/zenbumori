package amaguri.zenbumori.ikusei.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 卵型の携帯ゲーム機の本体と、その中の液晶（40×52 ドット）を描く道具。
 * 本体の絵 body.png は 240×320。液晶の窓・ボタンの位置は assets を作る agent/tasks/ikusei/body.py と同じ数字。
 * 液晶：上のアイコン帯 8 ドット + 画面 36 ドット + 下のアイコン帯 8 ドット。
 */
final class Lcd {
	static final int BW = 240, BH = 320;
	/** 液晶 1 ドット = 本体の絵の 2.6px。窓は (40+2)×(52+2) ドット。 */
	static final float DT = 2.6f;
	static final float LCD_Y = 62f;
	static final int[] BTN_X = {66, 120, 174};
	static final int BTN_Y = 268;
	static final int COLS = 40, ROWS = 52, TOP = 8, MAT_ROWS = 36;

	static final int BG = 0xFFA8B878;
	static final int DARK = 0xFF2C3A24;
	static final int GHOST = 0xFF92A364;

	final float s;
	final int bx, by, bw, bh, dot, wx, wy, ww, wh, px, py;

	private Lcd(int w, int h) {
		float smax = Math.min(h * 0.94f / BH, w * 0.9f / BW);
		// 液晶のドットは整数 px。本体の大きさはそこから逆算する（窓がずれない）
		dot = Math.max(2, (int) (DT * smax));
		s = dot / DT;
		bw = Math.round(BW * s);
		bh = Math.round(BH * s);
		ww = (COLS + 2) * dot;
		wh = (ROWS + 2) * dot;
		bx = (w - bw) / 2;
		by = (h - bh) / 2;
		wx = bx + (bw - ww) / 2;
		wy = by + Math.round(LCD_Y * s);
		px = wx + dot;
		py = wy + dot;
	}

	static Lcd of(int w, int h) {
		return new Lcd(w, h);
	}

	/** 机の上（おもちゃ箱の底のような背景）。 */
	static void background(GuiGraphicsExtractor g, int w, int h, int t) {
		int bands = 8;
		for (int i = 0; i < bands; i++) {
			int y0 = h * i / bands, y1 = h * (i + 1) / bands;
			int r = 255 - i * 5, gg = 228 - i * 7, b = 214 - i * 4;
			g.fill(0, y0, w, y1, 0xFF000000 | (r << 16) | (gg << 8) | b);
		}
		int step = Math.max(24, h / 9);
		for (int y = -step; y < h + step; y += step) {
			for (int x = -step; x < w + step; x += step) {
				int ox = (((y / step) & 1) == 0 ? 0 : step / 2) + (t / 3) % step;
				int cx = x + ox - step / 2, cy = y;
				int r = Math.max(2, step / 9);
				g.fill(cx - r, cy - r, cx + r, cy + r, 0x22FFFFFF);
			}
		}
		g.fill(0, h - 5, w, h, 0x33702848);
	}

	void body(GuiGraphicsExtractor g) {
		// かげ
		g.fill(bx + 6, by + bh - 6, bx + bw - 6, by + bh + 4, 0x30000000);
		Draw.image(g, Art.get("ikusei/body"), bx, by, bw, bh);
		g.fill(wx, wy, wx + ww, wy + wh, BG);
	}

	void glass(GuiGraphicsExtractor g) {
		Draw.image(g, Art.get("ikusei/glass"), wx, wy, ww, wh);
	}

	void buttons(GuiGraphicsExtractor g, boolean[] pressed) {
		Art.Tex t = Art.get("ikusei/buttons");
		int sz = Math.round(36 * s);
		for (int i = 0; i < 3; i++) {
			int cx = bx + Math.round(BTN_X[i] * s), cy = by + Math.round(BTN_Y * s);
			Draw.region(g, t, cx - sz / 2, cy - sz / 2, sz, sz, pressed[i] ? 36 : 0, 0, 36, 36);
		}
	}

	void rect(GuiGraphicsExtractor g, int dx, int dy, int dw, int dh, int color) {
		g.fill(px + dx * dot, py + dy * dot, px + (dx + dw) * dot, py + (dy + dh) * dot, color);
	}

	/** 液晶の画面の中（アイコン帯の間）だけの矩形。 */
	void mat(GuiGraphicsExtractor g, int dx, int dy, int dw, int dh, int color) {
		rect(g, dx, TOP + dy, dw, dh, color);
	}

	/** 32×32 のドット絵（idx は lcd.png の番号）。 */
	void sprite(GuiGraphicsExtractor g, int idx, int dx, int dy, boolean flip, boolean ghost) {
		Art.Tex t = Art.get(ghost ? "ikusei/lcd_ghost" : "ikusei/lcd");
		int u = (idx % 8) * 32, v = (idx / 8) * 32;
		int x = px + dx * dot, y = py + dy * dot, sz = 32 * dot;
		if (flip) Draw.regionFlipped(g, t, x, y, sz, sz, u, v, 32, 32);
		else Draw.region(g, t, x, y, sz, sz, u, v, 32, 32);
	}

	/** 影つきで描く（残像っぽい薄い影を 1 ドットずらして先に）。 */
	void spriteShadow(GuiGraphicsExtractor g, int idx, int dx, int dy, boolean flip) {
		sprite(g, idx, dx + 1, dy + 1, flip, true);
		sprite(g, idx, dx, dy, flip, false);
	}

	/** 8×8 の小さな絵。 */
	void small(GuiGraphicsExtractor g, int idx, int dx, int dy, boolean light) {
		Art.Tex t = Art.get(light ? "ikusei/small_light" : "ikusei/small");
		Draw.region(g, t, px + dx * dot, py + dy * dot, 8 * dot, 8 * dot, (idx % 16) * 8, (idx / 16) * 8, 8, 8);
	}

	/** 16×16 の料理の絵（dish_small.png）。 */
	void dishIcon(GuiGraphicsExtractor g, int idx, int dx, int dy, int mul) {
		Art.Tex t = Art.get("ikusei/dish_small");
		Draw.region(g, t, px + dx * dot, py + dy * dot, 16 * dot * mul, 16 * dot * mul, idx * 16, 0, 16, 16);
	}

	/** 影なしの文字（液晶用）。 */
	void text(GuiGraphicsExtractor g, Font font, String str, int dx, int dy, int color, float mul) {
		float sc = dot / 3f * mul;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(px + dx * dot, py + dy * dot);
		pose.scale(sc, sc);
		g.text(font, str, 0, 0, color, false);
		pose.popMatrix();
	}

	int textWidthDots(Font font, String str, float mul) {
		return Math.round(font.width(str) * (dot / 3f * mul) / dot);
	}

	void textCentered(GuiGraphicsExtractor g, Font font, String str, int dy, int color, float mul) {
		int wd = textWidthDots(font, str, mul);
		text(g, font, str, Math.max(0, (COLS - wd) / 2), dy, color, mul);
	}

	/** 枠つきの箱（液晶の中）。 */
	void box(GuiGraphicsExtractor g, int dx, int dy, int dw, int dh) {
		rect(g, dx, dy, dw, dh, DARK);
		rect(g, dx + 1, dy + 1, dw - 2, dh - 2, BG);
	}

	/** 左側の操作説明（画面の下に必ず出す代わりに本体の横に出す）。 */
	static void help(GuiGraphicsExtractor g, Font font, int w, int h, String title, String[] lines) {
		int cw = Math.min(150, Math.max(104, (w - (int) (Math.min(h * 0.94f / BH, w * 0.9f / BW) * BW)) / 2 - 12));
		int x = 8, y = h / 2 - 50;
		int ch = 16 + lines.length * 12 + 6;
		Draw.box(g, x, y, cw, ch, 0xCCFFF4E6, 0xFFB86A7E);
		g.fill(x, y, x + cw, y + 13, 0xFFE0708E);
		Draw.plain(g, font, title, x + 4, y + 3, 0xFFFFFFFF);
		for (int i = 0; i < lines.length; i++) Draw.plain(g, font, lines[i], x + 5, y + 18 + i * 12, 0xFF5A3040);
	}
}
