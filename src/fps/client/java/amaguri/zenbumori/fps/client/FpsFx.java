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

	private static final double JIGEN_SEC = 9.6;
	private static final double CURSE_SEC = 14.0;
	private static final double VOICE_T1 = 4.0;
	private static final double VOICE_T2 = 8.5;
	private static String curseWho = "";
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

	static void startCurse(String who) {
		curseWho = who == null ? "" : who;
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

	// ---------- ジゲンシンカ（約 9.6 秒） ----------
	// 0〜4.0 秒：白い光 →「ジゲン シンカ!!」が奥から迫る →（3.4〜）ひびが走る
	// 4.0〜5.6 秒：ガラスのように割れて破片が落ちる → アリーナが見える
	// 5.0〜9.4 秒：黒帯（映画風）・カメラが下から見上げる・巨大なヒロインが降りてくる（サーバー）
	// 9.5 秒：「ぶっとばせ！」（サーバーのテロップ）

	private static double ease(double p) {
		p = Mth.clamp(p, 0, 1);
		return 1 - Math.pow(1 - p, 3);
	}

	/** 見上げる角度（演出中だけ）。なければ NaN。 */
	static float lookPitch(float current) {
		if (jigenStart <= 0) return Float.NaN;
		double t = (System.currentTimeMillis() - jigenStart) / 1000.0;
		if (t < 5.0 || t > 9.6) {
			lookStartPitch = Float.NaN;
			return Float.NaN;
		}
		if (Float.isNaN(lookStartPitch)) lookStartPitch = current;
		double up = -30;
		double k;
		if (t < 6.4) k = ease((t - 5.0) / 1.4);
		else if (t < 8.7) k = 1;
		else k = 1 - ease((t - 8.7) / 0.8);
		return (float) (lookStartPitch + (up - lookStartPitch) * k);
	}

	private static float lookStartPitch = Float.NaN;

	private static void renderJigen(GuiGraphicsExtractor g, double t) {
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int w = g.guiWidth();
		int h = g.guiHeight();
		if (jigenSound == 0) {
			Sfx.play(SoundEvents.BEACON_ACTIVATE, 1.5f);
			jigenSound = 1;
		}
		if (jigenSound == 1 && t > 0.5) {
			Sfx.play(SoundEvents.ENDER_DRAGON_GROWL, 1.7f);
			jigenSound = 2;
		}
		if (jigenSound == 2 && t > 3.4) {
			Sfx.play(SoundEvents.GLASS_HIT, 0.6f);
			jigenSound = 3;
		}
		if (jigenSound == 3 && t > 4.0) {
			Sfx.play(SoundEvents.GLASS_BREAK, 0.8f);
			Sfx.play(SoundEvents.GENERIC_EXPLODE, 1.4f);
			jigenSound = 4;
		}

		int cx = w / 2;
		int cy = h / 2;

		// 画面いっぱいの白い光（0.4 秒で満ちて、4.0 秒でガラスが割れるまで）
		double wa = t < 0.4 ? t / 0.4 : t < 4.0 ? 1.0 : 0;
		if (wa > 0) g.fill(0, 0, w, h, argb(wa, 0xFFFFFF));

		// 奥から吹き出す集中線
		if (t > 0.3 && t < 4.0) {
			double a = Math.min(1, (t - 0.3) / 0.5) * (t > 3.6 ? (4.0 - t) / 0.4 : 1);
			double base = Math.hypot(w, h) / 2;
			for (int i = 0; i < 26; i++) {
				double ang = i * Math.PI * 2 / 26 + t * 0.12;
				double fr = (i * 0.37 + t * 1.2) % 1.0;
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

		// 極太文字が奥から手前へ（2.8 秒かけて迫る）
		MutableComponent comp = Component.literal(JIGEN_TEXT).withStyle(ChatFormatting.BOLD);
		int tw = Math.max(1, font.width(comp));
		float sFinal = Math.min(w * 0.9f / tw, h * 0.42f / 9f);
		double textAlpha = t < 4.0 ? 1.0 : 0;
		if (t > 0.5 && textAlpha > 0) {
			for (int k = 7; k >= 1; k--) {
				double tt = t - k * 0.06;
				if (tt < 0.5) continue;
				double p = (tt - 0.5) / 2.8;
				if (p >= 1) continue;
				float s = sFinal * (float) (0.06 + 0.94 * ease(p));
				double a = 0.5 * (1 - k / 8.0) * Math.min(1, p * 3);
				drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0x7A5CFF), 0, 0);
			}
			double p = (t - 0.5) / 2.8;
			float s = sFinal * (float) (0.06 + 0.94 * ease(p));
			double a = Math.min(1, p * 4);
			float shakeX = 0;
			float shakeY = 0;
			if (t > 3.3) {
				double amp = t < 3.4 ? 3.0 : 1.2 + (t - 3.4) * 3.0;
				shakeX = (float) (Math.sin(t * 190) * amp);
				shakeY = (float) (Math.cos(t * 170) * amp);
			}
			for (int i = 0; i < 8; i++) {
				double ang = i * Math.PI / 4;
				drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0x2A0A4A), (float) Math.cos(ang) * 0.9f * s + shakeX, (float) Math.sin(ang) * 0.9f * s + shakeY);
			}
			drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0xFFE04A), 0.45f * s + shakeX, 0.45f * s + shakeY);
			drawBig(g, font, comp, tw, cx, cy, s, argb(a, 0xFF2E88), shakeX, shakeY);
		}

		// ひび（3.4〜4.0 秒で中心から走る）
		if (t > 3.4 && t < 4.0 || t >= 4.0 && t < 4.15) {
			double prog = Math.min(1, (t - 3.4) / 0.55);
			for (int i = 0; i < 16; i++) {
				double ang = i * Math.PI * 2 / 16 + (i % 3) * 0.17;
				double x = cx;
				double y = cy;
				double len = Math.hypot(w, h) * 0.55 * prog;
				for (double d = 0; d < len; d += 5) {
					ang += (((i * 7 + (int) (d / 5) * 13) % 9) - 4) * 0.025;
					x += Math.cos(ang) * 5;
					y += Math.sin(ang) * 5;
					int sz = d < len * 0.5 ? 3 : 2;
					g.fill((int) x, (int) y, (int) x + sz, (int) y + sz, 0xFF2A0A4A);
					g.fill((int) x - 1, (int) y - 1, (int) x + 1, (int) y + 1, 0xFF7FD8FF);
				}
			}
		}

		// ガラスが割れて落ちる（4.0〜5.7 秒）
		if (t >= 4.0 && t < 5.7) {
			int cols = 14;
			int rows = 8;
			for (int r = 0; r < rows; r++) {
				for (int c = 0; c < cols; c++) {
					int x0 = c * w / cols;
					int x1 = (c + 1) * w / cols;
					int y0 = r * h / rows;
					int y1 = (r + 1) * h / rows;
					double dist = Math.hypot((x0 + x1) / 2.0 - cx, (y0 + y1) / 2.0 - cy) / Math.hypot(w, h);
					double tt = t - 4.0 - dist * 0.35 - ((c * 7 + r * 13) % 5) * 0.03;
					if (tt < 0) {
						g.fill(x0, y0, x1, y1, 0xF0E8F4FF);
						g.fill(x0, y0, x1, y0 + 1, 0xFF7FB8E0);
						g.fill(x0, y0, x0 + 1, y1, 0xFF7FB8E0);
						continue;
					}
					double alpha = 1 - tt / 1.2;
					if (alpha <= 0) continue;
					int dy = (int) (140 * tt * tt);
					int dx = (int) (((c * 5 + r * 3) % 7 - 3) * 18 * tt);
					g.fill(x0 + dx, y0 + dy, x1 + dx, y1 + dy, argb(alpha * 0.85, 0xE8F4FF));
					g.fill(x0 + dx, y0 + dy, x1 + dx, y0 + dy + 1, argb(alpha, 0x7FB8E0));
					g.fill(x0 + dx, y0 + dy, x0 + dx + 1, y1 + dy, argb(alpha, 0x7FB8E0));
				}
			}
			// ドット状の破片も四方へ
			for (int i = 0; i < SHARDS; i++) {
				double tt = t - 4.0 - SH_DELAY[i];
				if (tt < 0) continue;
				double alpha = 1 - tt / 1.4;
				if (alpha <= 0) continue;
				double dist = SH_SPD[i] * w * (1 - Math.exp(-2.6 * tt)) / 2.6;
				double x = cx + SH_OX[i] * w * 0.3 + Math.cos(SH_ANG[i]) * dist;
				double y = cy + SH_OY[i] * h * 0.2 + Math.sin(SH_ANG[i]) * dist + 90 * tt * tt;
				int sz = SH_SIZE[i];
				int gx = (int) (Math.floor(x / sz) * sz);
				int gy = (int) (Math.floor(y / sz) * sz);
				g.fill(gx, gy, gx + sz, gy + sz, argb(alpha, SH_COL[i]));
			}
		}

		// 映画のような黒帯（5.0 秒から入って、9.3 秒から引く）
		if (t > 5.0 && t < 9.6) {
			double k = t < 5.8 ? ease((t - 5.0) / 0.8) : t > 9.3 ? 1 - ease((t - 9.3) / 0.3) : 1;
			int bar = (int) (h * 0.11 * k);
			g.fill(0, 0, w, bar, 0xFF000000);
			g.fill(0, h - bar, w, h, 0xFF000000);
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

	// ---------- 扉が閉まる（閉じ込められる） ----------

	private static final String VOICE_1 = "私は奥の部屋で待ってるわ…";
	private static final String VOICE_2 = "恐怖を乗り越えて私たちもっと愛しあえると思うの";

	private static void renderCurse(GuiGraphicsExtractor g, double t, long nowMs) {
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int w = g.guiWidth();
		int h = g.guiHeight();
		if (curseSound == 0) {
			Sfx.play(SoundEvents.AMBIENT_CAVE, 0.7f);
			curseSound = 1;
		}
		if (curseSound == 1 && t > 1.0) {
			Sfx.play(SoundEvents.IRON_DOOR_CLOSE, 0.6f);
			Sfx.play(SoundEvents.WOODEN_DOOR_CLOSE, 0.5f);
			curseSound = 2;
		}
		if (curseSound == 2 && t > 1.3) {
			Sfx.play(SoundEvents.ANVIL_LAND, 0.5f);
			curseSound = 3;
		}
		if (curseSound == 3 && t > 2.4) {
			Sfx.play(SoundEvents.TRIPWIRE_CLICK_ON, 1.6f);
			curseSound = 4;
		}
		if (curseSound == 4 && t > 2.7) {
			Sfx.play(SoundEvents.IRON_TRAPDOOR_CLOSE, 1.2f);
			curseSound = 5;
		}
		if (curseSound == 5 && t > VOICE_T1 + 0.1) {
			Sfx.play(SoundEvents.NOTE_BLOCK_CHIME, 0.7f);
			curseSound = 6;
		}
		if (curseSound == 6 && t > VOICE_T2 + 0.1) {
			Sfx.play(SoundEvents.NOTE_BLOCK_CHIME, 0.6f);
			curseSound = 7;
		}
		// 暗転：1.0 秒で真っ暗、扉の音のあと最後まで保つ
		double a = t < 1.0 ? t / 1.0 : t < CURSE_SEC - 1.0 ? 1.0 : Math.max(0, (CURSE_SEC - t));
		g.fill(0, 0, w, h, argb(a, 0x000000));
		// 扉が閉まる：左右から黒い扉が中央へ（1.0〜1.3 秒）
		if (t > 0.9 && t < 3.0) {
			double c = Math.min(1.0, (t - 0.9) / 0.4);
			int half = (int) (w / 2 * c);
			g.fill(0, 0, half, h, 0xFF0C0A08);
			g.fill(w - half, 0, w, h, 0xFF0C0A08);
			g.fill(half - 2, 0, half, h, 0xFF3A3028);
			g.fill(w - half, 0, w - half + 2, h, 0xFF3A3028);
			if (t > 1.3 && t < 1.5) {
				// 閉まった衝撃で少し白く揺れる
				g.fill(0, 0, w, h, argb(0.18 * (1.5 - t) / 0.2, 0xFFFFFF));
			}
		}
		// 鍵の音のときだけ小さな金色の光
		if (t > 2.4 && t < 2.8) {
			g.fill(w / 2 - 3, h / 2 - 3, w / 2 + 3, h / 2 + 3, argb(1 - (t - 2.4) / 0.4, 0xFFD060));
		}
		// {NAME} の声だけ（絵は出さない）
		String line = t >= VOICE_T2 ? VOICE_2 : t >= VOICE_T1 ? VOICE_1 : null;
		if (line != null) {
			double st = t >= VOICE_T2 ? VOICE_T2 : VOICE_T1;
			double fa = Math.min(1.0, (t - st) / 0.8);
			if (t > CURSE_SEC - 1.0) fa *= Math.max(0, CURSE_SEC - t);
			float sc = line.length() > 16 ? 1.4f : 2.0f;
			float lw = font.width(line) * sc;
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(w / 2f - lw / 2f, h / 2f - 4 * sc);
			pose.scale(sc, sc);
			g.text(font, line, 0, 0, argb(fa, 0xF0E8E8), false);
			pose.popMatrix();
			String who = curseWho + "の声";
			g.text(font, who, (int) (w / 2f - font.width(who) / 2f), (int) (h / 2f + 10 * sc), argb(fa * 0.7, 0xFF8AB8), false);
		}
	}
}
