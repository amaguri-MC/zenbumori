package amaguri.zenbumori.mystery.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.mystery.Evidence;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;

/**
 * 調査パートの HUD：右上の「証拠 3/5」（5 つの枠）と、証拠を拾った時の証拠カードの演出
 * （「証拠を手に入れた！」の帯 → カードがスライドして入る → 証拠ファイルの枠へ飛んでいく）。
 * ClientState.chapter が MYSTERY のときだけ描く。
 */
final class MysteryHud {
	private record Card(int n, String title, String text) {}

	private static int evMask = 0;
	private static int talkMask = 0;
	private static int life = 0;
	private static final Deque<Card> QUEUE = new ArrayDeque<>();
	private static Card current = null;
	private static long startMs = 0;

	private static final int PW = 164;
	private static final int CARD_IN_MS = 380;
	private static final int CARD_HOLD_MS = 2300;
	private static final int CARD_FLY_MS = 560;

	private MysteryHud() {}

	static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, Zenbumori.id("mystery_hud"),
			(g, delta) -> draw(g, Minecraft.getInstance().font));
	}

	/** args: "ev=<mask>;talk=<mask>" */
	static void onState(String args) {
		for (String p : args.split(";")) {
			int i = p.indexOf('=');
			if (i <= 0) continue;
			try {
				int v = Integer.parseInt(p.substring(i + 1).trim());
				if (p.startsWith("ev")) evMask = v;
				else if (p.startsWith("talk")) talkMask = v;
				else if (p.startsWith("life")) life = v;
			} catch (NumberFormatException ignored) {
			}
		}
	}

	/** args: "n\ttitle\ttext" */
	static void onEvidence(String args) {
		String[] p = args.split("\t", 3);
		if (p.length < 3) return;
		try {
			int n = Integer.parseInt(p[0].trim());
			if (QUEUE.size() < 8) QUEUE.add(new Card(n, p[1], p[2]));
		} catch (NumberFormatException ignored) {
		}
	}

	static void onReset(String args) {
		evMask = 0;
		talkMask = 0;
		life = 0;
		QUEUE.clear();
		current = null;
	}

	private static float easeOut(float x) {
		x = Mth.clamp(x, 0f, 1f);
		return 1f - (1f - x) * (1f - x) * (1f - x);
	}

	private static float easeOutBack(float x) {
		x = Mth.clamp(x, 0f, 1f);
		float c1 = 1.70158f, c3 = c1 + 1f, k = x - 1f;
		return 1f + c3 * k * k * k + c1 * k * k;
	}

	private static void img(GuiGraphicsExtractor g, Art.Tex t, float x, float y, float w, float h, int tint) {
		if (t == null) return;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), Math.round(x), Math.round(y), 0f, 0f, Math.round(w), Math.round(h), t.w(), t.h(), t.w(), t.h(), tint);
	}

	private static void draw(GuiGraphicsExtractor g, Font font) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.hud.isHidden() || !"MYSTERY".equals(ClientState.chapter)) return;
		int w = g.guiWidth();
		int h = g.guiHeight();
		drawPanel(g, font, w);
		drawCard(g, font, w, h);
	}

	/** 右上のパネル。 */
	private static void drawPanel(GuiGraphicsExtractor g, Font font, int w) {
		int x = w - PW - 4;
		int y = 6;
		g.fill(x, y, x + PW, y + 44, 0xDD10102A);
		g.fill(x, y, x + PW, y + 2, 0xFFFFC83C);
		int c = Evidence.count(evMask);
		Draw.text(g, font, "証拠 " + c + "/" + Evidence.COUNT, x + 6, y + 6, c >= Evidence.COUNT ? 0xFF8CF08C : 0xFFFFFFFF, 1.2f);
		for (int i = 0; i < Evidence.COUNT; i++) {
			int sx = slotX(w, i);
			int sy = y + 22;
			boolean have = (evMask & (1 << i)) != 0;
			g.fill(sx, sy, sx + 20, sy + 20, have ? 0xFFFFC83C : 0xFF3A3C5C);
			g.fill(sx + 1, sy + 1, sx + 19, sy + 19, have ? 0xFF2C3470 : 0xFF181A30);
			if (have) {
				Art.Tex t = Art.get("mystery/ev_" + (i + 1));
				if (t != null) img(g, t, sx + 2, sy + 2, 16, 16, 0xFFFFFFFF);
				else Draw.centered(g, font, String.valueOf(i + 1), sx + 10, sy + 6, 0xFFFFFFFF, 1.0f);
			} else {
				Draw.centered(g, font, "?", sx + 10, sy + 6, 0xFF5A5E86, 1.0f);
			}
		}
		int t = Integer.bitCount(talkMask & 7);
		if (life > 0) drawLife(g, font, x, y + 48);
		Draw.text(g, font, "聞き込み " + t + "/3", x + 76, y + 7, t >= 3 ? 0xFF8CF08C : 0xFFC8D2FF, 0.85f);
	}

	private static void drawLife(GuiGraphicsExtractor g, Font font, int x, int y) {
		g.fill(x, y, x + PW, y + 17, 0xDD10102A);
		Draw.text(g, font, "LIFE", x + 6, y + 5, 0xFFFFDC78, 0.9f);
		int[] cols = {0xFFE63C34, 0xFFF08228, 0xFFECC83C, 0xFF96DC46, 0xFF46DC6E};
		for (int i = 0; i < 5; i++) {
			int cx = x + 36 + i * 24;
			g.fill(cx, y + 3, cx + 20, y + 14, 0xFF0A0818);
			g.fill(cx + 1, y + 4, cx + 19, y + 13, i < life ? cols[Math.max(0, Math.min(4, life - 1))] : 0xFF322E46);
		}
	}

	private static int slotX(int w, int i) {
		return w - PW - 4 + 6 + i * 22;
	}

	private static void drawCard(GuiGraphicsExtractor g, Font font, int w, int h) {
		long now = System.currentTimeMillis();
		long total = CARD_IN_MS + CARD_HOLD_MS + CARD_FLY_MS;
		if (current != null && now - startMs >= total) current = null;
		if (current == null) {
			current = QUEUE.pollFirst();
			if (current == null) return;
			startMs = now;
			Sfx.play("minecraft:ui.toast.in", 1.0f);
			Sfx.play("minecraft:entity.experience_orb.pickup", 1.3f);
		}
		long age = now - startMs;
		Card c = current;
		int cw = 190, ch = 70;
		int tx = w / 2 - cw / 2;
		int ty = h / 2 - 20;
		float x, y, scale = 1f;
		float alpha = 1f;
		if (age < CARD_IN_MS) {
			float k = easeOut(age / (float) CARD_IN_MS);
			x = w + 10 + (tx - (w + 10)) * k;
			y = ty;
		} else if (age < CARD_IN_MS + CARD_HOLD_MS) {
			x = tx;
			y = ty + (float) Math.sin(age * 0.004) * 1.5f;
		} else {
			float k = easeOut((age - CARD_IN_MS - CARD_HOLD_MS) / (float) CARD_FLY_MS);
			float ex = slotX(w, c.n() - 1) + 10 - cw * 0.1f;
			float ey = 28 + 6 - ch * 0.1f;
			x = tx + (ex - tx) * k;
			y = ty + (ey - ty) * k;
			scale = 1f - 0.9f * k;
			alpha = 1f - 0.4f * k;
		}
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(scale, scale);
		int a = (int) (alpha * 255) << 24;
		g.fill(-2, -2, cw + 2, ch + 2, a | 0xFFC83C);
		g.fill(0, 0, cw, ch, a | 0x161C48);
		g.fill(0, 0, cw, 14, a | 0x2C3678);
		Draw.text(g, font, "証拠ファイル", 6, 3, a | 0xFFDC78, 0.85f);
		Art.Tex t = Art.get("mystery/ev_" + c.n());
		g.fill(8, 20, 48, 60, a | 0x0C0E2A);
		if (t != null) img(g, t, 10, 22, 36, 36, a | 0xFFFFFF);
		else Draw.centered(g, font, String.valueOf(c.n()), 28, 34, a | 0xFFFFFF, 1.8f);
		Draw.text(g, font, c.title(), 54, 19, a | 0xFFDC78, 1.0f);
		List<String> lines = Draw.wrap(font, c.text(), 128 * 100 / 85);
		for (int i = 0; i < lines.size() && i < 3; i++) Draw.text(g, font, lines.get(i), 54, 31 + i * 10, a | 0xFFFFFF, 0.85f);
		pose.popMatrix();
		// 「証拠を手に入れた！」の帯
		if (age < CARD_IN_MS + CARD_HOLD_MS) {
			float p = easeOutBack(age / 220f);
			float fade = age > CARD_IN_MS + CARD_HOLD_MS - 300 ? (CARD_IN_MS + CARD_HOLD_MS - age) / 300f : 1f;
			int ba = (int) (Mth.clamp(fade, 0f, 1f) * 255) << 24;
			pose.pushMatrix();
			pose.translate(w / 2f, ty - 30);
			pose.scale(p, p);
			g.fill(-120, -12, 120, 14, ((int) (Mth.clamp(fade, 0f, 1f) * 215) << 24) | 0x0A081E);
			g.fill(-120, -13, 120, -11, ba | 0xFFC83C);
			g.fill(-120, 13, 120, 15, ba | 0xFFC83C);
			Draw.centered(g, font, "証拠を手に入れた！", 0, -7, ba | 0xFFFFFF, 1.7f);
			pose.popMatrix();
		}
	}
}
