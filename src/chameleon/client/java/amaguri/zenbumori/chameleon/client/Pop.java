package amaguri.zenbumori.chameleon.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** パーティーゲーム風のポップな文字（太い縁取り・落ち影・弾む動き）。 */
final class Pop {
	private Pop() {}

	/** 中央 cx・上端 y に、縁取り＋落ち影つきの大きな文字。 */
	static void number(GuiGraphicsExtractor g, Font font, String s, float cx, float y, float scale, int fill, int outline) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx - font.width(s) * scale / 2f, y);
		pose.scale(scale, scale);
		// 落ち影
		g.text(font, s, 1, 2, 0x90000000, false);
		for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) if (dx != 0 || dy != 0) g.text(font, s, dx, dy, outline, false);
		g.text(font, s, 0, 0, fill, false);
		pose.popMatrix();
	}

	/** 回転つき（deg）。中央 cx, cy。 */
	static void tilted(GuiGraphicsExtractor g, Font font, String s, float cx, float cy, float scale, float deg, int fill, int outline) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx, cy);
		pose.rotate((float) Math.toRadians(deg));
		number(g, font, s, 0, -font.lineHeight * scale / 2f, scale, fill, outline);
		pose.popMatrix();
	}

	/** 1 秒ごとの弾み（t = 秒が変わってからの割合 0..1）→ 0..1。 */
	static float pulse(float t) {
		if (t < 0 || t > 1) return 0;
		return (float) (Math.exp(-t * 7) * Math.cos(t * 14));
	}

	static float easeOutBack(float t) {
		t = Math.max(0, Math.min(1, t));
		float c1 = 1.70158f, c3 = c1 + 1;
		return 1 + c3 * (float) Math.pow(t - 1, 3) + c1 * (float) Math.pow(t - 1, 2);
	}

	static float easeOutCubic(float t) {
		t = Math.max(0, Math.min(1, t));
		return 1 - (float) Math.pow(1 - t, 3);
	}

	/** 角を 1px 落とした箱（ステッカー風）。 */
	static void chip(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int fill, int border) {
		g.fill(x0 + 1, y0 - 1, x1 - 1, y1 + 1, border);
		g.fill(x0 - 1, y0 + 1, x1 + 1, y1 - 1, border);
		g.fill(x0, y0, x1, y1, border);
		g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fill);
	}
}
