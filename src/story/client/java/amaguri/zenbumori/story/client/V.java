package amaguri.zenbumori.story.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Sfx;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** 480×270 の仮想画面に描くための小道具（story の 2 つの画面で共通）。 */
final class V {
	static final int W = 480;
	static final int H = 270;

	private V() {}

	/** 画面全体（w,h）に 480×270 を収めて原点を移す。戻り値は拡大率。呼んだら pop() で戻す。 */
	static float begin(GuiGraphicsExtractor g, int w, int h) {
		float s = Math.min(w / (float) W, h / (float) H);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate((w - W * s) / 2f, (h - H * s) / 2f);
		pose.scale(s, s);
		return s;
	}

	static void end(GuiGraphicsExtractor g) {
		g.pose().popMatrix();
	}

	static int argb(float a, int rgb) {
		int al = Math.max(0, Math.min(255, (int) (a * 255f + 0.5f)));
		return (al << 24) | (rgb & 0xFFFFFF);
	}

	/** 画像（tint は ARGB。白 0xFFFFFFFF でそのまま）。 */
	static void img(GuiGraphicsExtractor g, Art.Tex t, int x, int y, int w, int h, int tint) {
		if (t == null) return;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, y, 0F, 0F, w, h, t.w(), t.h(), t.w(), t.h(), tint);
	}

	/** 背景用：縦横比を保って (x,y,w,h) を埋める（はみ出しは中央で切る。画像そのものは変えない）。 */
	static void cover(GuiGraphicsExtractor g, Art.Tex t, int x, int y, int w, int h, int tint) {
		if (t == null) return;
		float s = Math.max((float) w / t.w(), (float) h / t.h());
		int rw = Math.min(t.w(), Math.round(w / s)), rh = Math.min(t.h(), Math.round(h / s));
		part(g, t, x, y, w, h, (t.w() - rw) / 2, (t.h() - rh) / 2, rw, rh, tint);
	}

	/** 画像の一部。 */
	static void part(GuiGraphicsExtractor g, Art.Tex t, int x, int y, int w, int h, int u, int v, int rw, int rh, int tint) {
		if (t == null) return;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, y, (float) u, (float) v, w, h, rw, rh, t.w(), t.h(), tint);
	}

	static void text(GuiGraphicsExtractor g, Font f, String s, int x, int y, int argb) {
		g.text(f, s, x, y, argb, true);
	}

	static void textC(GuiGraphicsExtractor g, Font f, String s, int cx, int y, int argb) {
		g.text(f, s, cx - f.width(s) / 2, y, argb, true);
	}

	static void textR(GuiGraphicsExtractor g, Font f, String s, int rx, int y, int argb) {
		g.text(f, s, rx - f.width(s), y, argb, true);
	}

	/** 「遊び方」画面（キー入力で閉じる）。lines は操作、goal は目的、tip はコツ。 */
	static void howto(GuiGraphicsExtractor g, Font f, String title, String[] lines, String goal, String tip, int ticks) {
		g.fill(0, 0, V.W, V.H, 0xD0080A18);
		frame(g, 50, 20, 380, 230, 0xF0141C38, 0xFFE8CF8A, 0xFF8A6A2A);
		textS(g, f, "遊び方  " + title, 70, 32, 0xFFE8CF8A, 1.5f);
		g.fill(66, 52, 414, 53, 0xFF8A6A2A);
		int y = 62;
		for (String l : lines) {
			textS(g, f, l, 72, y, 0xFFFFFFFF, 1.1f);
			y += 17;
		}
		y += 6;
		textS(g, f, "もくてき", 72, y, 0xFFFFC870, 1.1f);
		textS(g, f, goal, 128, y, 0xFFFFFFFF, 1.1f);
		y += 20;
		textS(g, f, "コツ", 72, y, 0xFF9CE8A8, 1.1f);
		textS(g, f, tip, 128, y, 0xFFFFFFFF, 1.1f);
		if ((ticks / 12) % 2 == 0 || ticks < 10) textC(g, f, "Z で はじめる", V.W / 2, 228, 0xFFE8CF8A);
	}

	/** 画面上の「もくてき」1 行。 */
	static void goalLine(GuiGraphicsExtractor g, Font f, String s, int rx, int y) {
		textRS(g, f, "もくてき  " + s, rx, y, 0xFFFFFFFF, 0.9f);
	}

	/** 拡大した文字（影なし・\n 対応）。 */
	static void textS(GuiGraphicsExtractor g, Font f, String s, float x, float y, int argb, float scale) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(scale, scale);
		String[] ls = s.split("\n", -1);
		for (int i = 0; i < ls.length; i++) g.text(f, ls[i], 0, i * 11, argb, false);
		pose.popMatrix();
	}

	/** 右揃えの拡大した文字。 */
	static void textRS(GuiGraphicsExtractor g, Font f, String s, float rx, float y, int argb, float scale) {
		textS(g, f, s, rx - f.width(s) * scale, y, argb, scale);
	}

	/** 二重枠の装飾ウィンドウ。 */
	static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int light, int dark) {
		g.fill(x, y, x + w, y + h, dark);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, light);
		g.fill(x + 2, y + 2, x + w - 2, y + h - 2, dark);
		g.fill(x + 3, y + 3, x + w - 3, y + h - 3, fill);
		// 角の飾り
		g.fill(x + 1, y + 1, x + 5, y + 5, light);
		g.fill(x + w - 5, y + 1, x + w - 1, y + 5, light);
		g.fill(x + 1, y + h - 5, x + 5, y + h - 1, light);
		g.fill(x + w - 5, y + h - 5, x + w - 1, y + h - 1, light);
		g.fill(x + 2, y + 2, x + 4, y + 4, dark);
		g.fill(x + w - 4, y + 2, x + w - 2, y + 4, dark);
		g.fill(x + 2, y + h - 4, x + 4, y + h - 2, dark);
		g.fill(x + w - 4, y + h - 4, x + w - 2, y + h - 2, dark);
	}

	/** 音（音量つき）。 */
	static void sfx(String id, float pitch, float vol) {
		SoundEvent ev = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
		Sfx.play(ev, pitch, vol);
	}

	static void sfx(String id, float pitch) {
		sfx(id, pitch, 1f);
	}

	/** 単色の矢印（▶）。 */
	static void arrowRight(GuiGraphicsExtractor g, int x, int y, int size, int argb) {
		for (int i = 0; i < size; i++) g.fill(x + i, y + i, x + i + 1, y + size * 2 - i, argb);
	}

	/** 下向き矢印（▼）。 */
	static void arrowDown(GuiGraphicsExtractor g, int x, int y, int size, int argb) {
		for (int i = 0; i < size; i++) g.fill(x + i, y + i, x + size * 2 - i, y + i + 1, argb);
	}
}
