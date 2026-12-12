package amaguri.zenbumori.fps.client;

import amaguri.zenbumori.client.Sfx;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/** 画面演出：ジゲンシンカ（3 秒）と呪い（暗転）。サーバーの Director.effect で始まる。 */
public final class FpsFx {
	private FpsFx() {}

	private static final double JIGEN_SEC = 3.1;
	private static final double CURSE_SEC = 3.2;
	private static final String JIGEN_TEXT = "ジゲン シンカ!!";

	private static long jigenStart = -1;
	private static int jigenSound = 0;
	private static long curseStart = -1;
	private static int curseSound = 0;

	// ドット状の破片（決まった乱数で作る）
	private static final int SHARDS = 190;
	private static final float[] SH_ANG = new float[SHARDS];
	private static final float[] SH_SPD = new float[SHARDS];
	private static final int[] SH_SIZE = new int[SHARDS];
	private static final int[] SH_COL = new int[SHARDS];
	private static final float[] SH_OX = new float[SHARDS];
	private static final float[] SH_OY = new float[SHARDS];
	private static final float[] SH_DELAY = new float[SHARDS];
	private static final int[] PALETTE = {0xFF2E88, 0xFFFFFF, 0xFFD84A, 0x35D6FF, 0x6A2BD8, 0xFF7AC8};

	static {
		Random r = new Random(20260101L);
		for (int i = 0; i < SHARDS; i++) {
			SH_ANG[i] = (float) (r.nextDouble() * Math.PI * 2);
			SH_SPD[i] = 0.35f + r.nextFloat() * 0.9f;
			SH_SIZE[i] = 3 + r.nextInt(4) * 2;
			SH_COL[i] = PALETTE[r.nextInt(PALETTE.length)];
			SH_OX[i] = r.nextFloat() * 2f - 1f;
			SH_OY[i] = r.nextFloat() * 2f - 1f;
			SH_DELAY[i] = r.nextFloat() * 0.18f;
		}
	}

	static void startJigen() {
		jigenStart = System.currentTimeMillis();
		jigenSound = 0;
	}

	static void stopJigen() {
		jigenStart = -1;
	}

	static void startCurse() {
		curseStart = System.currentTimeMillis();
		curseSound = 0;
	}

	static void stopAll() {
		jigenStart = -1;
		curseStart = -1;
	}

	/** ジゲンシンカ演出の最中か（その間は FPS の HUD を隠す）。 */
	static boolean jigenActive() {
		return jigenStart > 0 && (System.currentTimeMillis() - jigenStart) / 1000.0 < JIGEN_SEC;
	}

	private static int argb(double alpha, int rgb) {
		int a = (int) Mth.clamp(alpha * 255, 0, 255);
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		long now = System.currentTimeMillis();
		if (jigenStart > 0) {
			double t = (now - jigenStart) / 1000.0;
			if (t > JIGEN_SEC) jigenStart = -1;
			else renderJigen(g, t);
		}
		if (curseStart > 0) {
			double t = (now - curseStart) / 1000.0;
			if (t > CURSE_SEC) curseStart = -1;
			else renderCurse(g, t, now);
		}
	}

	// ---------- ジゲンシンカ ----------

	private static double ease(double p) {
		p = Mth.clamp(p, 0, 1);
		return 1 - Math.pow(1 - p, 3);
	}

	private static void renderJigen(GuiGraphicsExtractor g, double t) {
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int w = g.guiWidth();
		int h = g.guiHeight();
		if (jigenSound == 0) {
			Sfx.play(SoundEvents.BEACON_ACTIVATE, 1.5f);
			jigenSound = 1;
		}
		if (jigenSound == 1 && t > 0.35) {
			Sfx.play(SoundEvents.ENDER_DRAGON_GROWL, 1.7f);
			jigenSound = 2;
		}
		if (jigenSound == 2 && t > 1.55) {
			Sfx.play(SoundEvents.GENERIC_EXPLODE, 1.3f);
			jigenSound = 3;
		}

		// 画面いっぱいの白い光（0.3 秒で満ちて、1.7 秒から晴れる）
		double wa = t < 0.30 ? t / 0.30 : t < 1.7 ? 1.0 : t < 2.9 ? 1 - (t - 1.7) / 1.2 : 0;
		g.fill(0, 0, w, h, argb(wa, 0xFFFFFF));

		int cx = w / 2;
		int cy = h / 2;

		// 奥から吹き出す集中線
		if (t > 0.15 && t < 1.7) {
			double a = Math.min(1, (t - 0.15) / 0.3) * (t > 1.4 ? (1.7 - t) / 0.3 : 1);
			double base = Math.hypot(w, h) / 2;
			for (int i = 0; i < 26; i++) {
				double ang = i * Math.PI * 2 / 26 + t * 0.12;
				double fr = (i * 0.37 + t * 1.6) % 1.0;
				double r0 = base * (0.18 + 0.30 * fr);
				double r1 = base * (0.62 + 0.38 * ((i * 0.61) % 1.0));
				int col = i % 3 == 0 ? 0x7FD8FF : i % 3 == 1 ? 0xFFA0D0 : 0xFFE680;
				for (double r = r0; r < r1; r += 7) {
					int x = cx + (int) Math.round(Math.cos(ang) * r);
					int y = cy + (int) Math.round(Math.sin(ang) * r);
					int sz = 2 + (int) ((r - r0) / (r1 - r0) * 3);
					g.fill(x, y, x + sz, y + sz, argb(a * 0.8, col));
				}
			}
		}

		// 極太文字が奥から手前へ
		MutableComponent comp = Component.literal(JIGEN_TEXT).withStyle(ChatFormatting.BOLD);
		int tw = Math.max(1, font.width(comp));
		float sFinal = Math.min(w * 0.9f / tw, h * 0.42f / 9f);
		double textAlpha = t < 1.55 ? 1.0 : Math.max(0, 1 - (t - 1.55) / 0.35);
		if (t > 0.35 && textAlpha > 0) {
			// 残像（少し前の小さい自分を重ねる）
			for (int k = 6; k >= 1; k--) {
				double tt = t - k * 0.035;
				if (tt < 0.35) continue;
				double p = (tt - 0.35) / 1.15;
				if (p >= 1) continue;
				float s = sFinal * (float) (0.08 + 0.92 * ease(p));
				double a = 0.5 * (1 - k / 7.0) * Math.min(1, p * 3) * textAlpha;
				drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0x7A5CFF), 0, 0);
			}
			double p = (t - 0.35) / 1.15;
			float s = sFinal * (float) (0.08 + 0.92 * ease(p));
			double a = Math.min(1, p * 4) * textAlpha;
			float shakeX = 0;
			float shakeY = 0;
			if (t > 1.45 && t < 1.55) {
				shakeX = (float) Math.sin(t * 190) * 3f;
				shakeY = (float) Math.cos(t * 170) * 3f;
			}
			// ふち（濃い紫）→ 本体（ホットピンク）→ ハイライト（黄色）
			for (int i = 0; i < 8; i++) {
				double ang = i * Math.PI / 4;
				drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0x2A0A4A), (float) Math.cos(ang) * 1.7f * s + shakeX, (float) Math.sin(ang) * 1.7f * s + shakeY);
			}
			drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0xFFE04A), 0.9f * s + shakeX, 0.9f * s + shakeY);
			drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0xFF2E88), shakeX, shakeY);
		}

		// ドット状の破片が四方へ
		if (t > 1.55) {
			float halfW = tw * sFinal / 2f;
			float halfH = 9 * sFinal / 2f;
			for (int i = 0; i < SHARDS; i++) {
				double tt = t - 1.55 - SH_DELAY[i];
				if (tt < 0) continue;
				double alpha = 1 - tt / 1.35;
				if (alpha <= 0) continue;
				double dist = SH_SPD[i] * w * (1 - Math.exp(-2.6 * tt)) / 2.6;
				double x = cx + SH_OX[i] * halfW + Math.cos(SH_ANG[i]) * dist;
				double y = cy + SH_OY[i] * halfH + Math.sin(SH_ANG[i]) * dist + 90 * tt * tt;
				int sz = SH_SIZE[i];
				int gx = (int) (Math.floor(x / sz) * sz);
				int gy = (int) (Math.floor(y / sz) * sz);
				g.fill(gx, gy, gx + sz, gy + sz, argb(alpha, SH_COL[i]));
			}
		}
	}

	private static void drawBig(GuiGraphicsExtractor g, Font font, Component c, int tw, int cx, int cy, float scale, int argb, float ox, float oy) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx - tw * scale / 2f + ox, cy - 9 * scale / 2f + oy);
		pose.scale(scale, scale);
		g.text(font, c, 0, 0, argb, false);
		pose.popMatrix();
	}

	// ---------- 呪い ----------

	private static void renderCurse(GuiGraphicsExtractor g, double t, long nowMs) {
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int w = g.guiWidth();
		int h = g.guiHeight();
		if (curseSound == 0) {
			Sfx.play(SoundEvents.WARDEN_HEARTBEAT, 1.0f);
			curseSound = 1;
		}
		if (curseSound == 1 && t > 0.25) {
			Sfx.play(SoundEvents.AMBIENT_CAVE, 0.6f);
			curseSound = 2;
		}
		if (curseSound == 2 && t > 0.7) {
			Sfx.play(SoundEvents.ENDER_DRAGON_GROWL, 0.5f);
			curseSound = 3;
		}
		// 赤黒く暗転（1.2 秒で満ちて、2.4 秒まで保って、最後に晴れる）
		double a = t < 1.2 ? t / 1.2 : t < 2.4 ? 1.0 : Math.max(0, 1 - (t - 2.4) / 0.8);
		g.fill(0, 0, w, h, argb(a * 0.94, 0x16000A));
		g.fillGradient(0, 0, w, h / 2, argb(a * 0.65, 0x8A0010), 0x008A0010);
		g.fillGradient(0, h / 2, w, h, 0x008A0010, argb(a * 0.65, 0x8A0010));

		// ノイズ（40 ミリ秒ごとに変わる）
		Random r = new Random((nowMs / 40) * 7919L + 13);
		int n = 14 + (int) (70 * a);
		for (int i = 0; i < n; i++) {
			int x = r.nextInt(Math.max(1, w));
			int y = r.nextInt(Math.max(1, h));
			int ww = 8 + r.nextInt(Math.max(1, w / 4));
			int hh = 1 + r.nextInt(5);
			int pick = r.nextInt(5);
			int col = pick == 0 ? 0xFFFFFF : pick <= 2 ? 0x8C8C8C : 0x700014;
			double al = (0.18 + 0.4 * r.nextDouble()) * Math.min(1, 0.4 + a);
			g.fill(x, y, x + ww, y + hh, argb(al, col));
		}
		// 走査線
		for (int y = 0; y < h; y += 4) g.fill(0, y, w, y + 1, argb(0.28 * a, 0x000000));
		// ずれる帯
		if (r.nextInt(3) == 0) {
			int y = r.nextInt(Math.max(1, h));
			g.fill(0, y, w, y + 3 + r.nextInt(14), argb(0.35 * a, 0xFF2030));
		}
		// 「呪」がちらつく
		if (t > 0.6 && t < 2.5 && r.nextInt(4) != 0) {
			float sc = h / 9f * 0.55f;
			String s = "呪";
			float jx = (r.nextFloat() - 0.5f) * 14f;
			float jy = (r.nextFloat() - 0.5f) * 10f;
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(w / 2f - font.width(s) * sc / 2f + jx, h / 2f - 9 * sc / 2f + jy);
			pose.scale(sc, sc);
			g.text(font, s, 0, 0, argb(0.55 + 0.4 * r.nextDouble(), 0xD01028), false);
			pose.popMatrix();
		}
	}
}
