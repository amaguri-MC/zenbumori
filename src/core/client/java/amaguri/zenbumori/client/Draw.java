package amaguri.zenbumori.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/** 描画の小道具（26.2 で確認済みの呼び方だけ）。色は ARGB（0xFF を付ける）。 */
public final class Draw {
	private Draw() {}

	/** 拡大した文字（左上が x,y）。 */
	public static void text(GuiGraphicsExtractor g, Font font, String s, float x, float y, int argb, float scale) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(scale, scale);
		g.text(font, s, 0, 0, argb, true);
		pose.popMatrix();
	}

	/** 拡大した文字（中央が cx）。 */
	public static void centered(GuiGraphicsExtractor g, Font font, String s, float cx, float y, int argb, float scale) {
		text(g, font, s, cx - font.width(s) * scale / 2f, y, argb, scale);
	}

	/** 影なしの文字。 */
	public static void plain(GuiGraphicsExtractor g, Font font, String s, int x, int y, int argb) {
		g.text(font, s, x, y, argb, false);
	}

	/** 幅 maxW に収まるように1文字ずつ折り返す（日本語向け。\n でも改行）。 */
	public static List<String> wrap(Font font, String s, int maxW) {
		List<String> out = new ArrayList<>();
		for (String para : s.split("\n", -1)) {
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < para.length(); ) {
				int cp = para.codePointAt(i);
				String ch = new String(Character.toChars(cp));
				if (b.length() > 0 && font.width(b + ch) > maxW) {
					out.add(b.toString());
					b.setLength(0);
				}
				b.append(ch);
				i += Character.charCount(cp);
			}
			out.add(b.toString());
		}
		return out;
	}

	/** 枠つきの箱（border は外側 1px）。 */
	public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, border);
		g.fill(x, y, x + w, y + h, fill);
	}

	/** 画像全体を x,y,w,h に引き伸ばして貼る。 */
	public static void image(GuiGraphicsExtractor g, Art.Tex t, int x, int y, int w, int h) {
		if (t == null) return;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, y, 0F, 0F, w, h, t.w(), t.h(), t.w(), t.h());
	}

	/** 画像の一部（u,v から rw×rh）を x,y,w,h に貼る（スプライトシート用）。 */
	public static void region(GuiGraphicsExtractor g, Art.Tex t, int x, int y, int w, int h, int u, int v, int rw, int rh) {
		if (t == null) return;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, y, (float) u, (float) v, w, h, rw, rh, t.w(), t.h());
	}

	/** 左右反転して貼る（u を右端から負の幅で）。 */
	public static void regionFlipped(GuiGraphicsExtractor g, Art.Tex t, int x, int y, int w, int h, int u, int v, int rw, int rh) {
		if (t == null) return;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x + w, y);
		pose.scale(-1f, 1f);
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), 0, 0, (float) u, (float) v, w, h, rw, rh, t.w(), t.h());
		pose.popMatrix();
	}

	/** 背景用：縦横比を保ったまま画面 (x,y,w,h) を埋める（はみ出す分は中央で切って見せる。画像そのものは変えない）。 */
	public static void cover(GuiGraphicsExtractor g, Art.Tex t, int x, int y, int w, int h) {
		if (t == null) return;
		float sw = (float) w / t.w(), sh = (float) h / t.h();
		float s = Math.max(sw, sh);
		int rw = Math.min(t.w(), Math.round(w / s)), rh = Math.min(t.h(), Math.round(h / s));
		int u = (t.w() - rw) / 2, v = (t.h() - rh) / 2;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), x, y, (float) u, (float) v, w, h, rw, rh, t.w(), t.h());
	}
}
