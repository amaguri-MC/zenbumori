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
