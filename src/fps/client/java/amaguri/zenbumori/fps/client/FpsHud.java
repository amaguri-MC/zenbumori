package amaguri.zenbumori.fps.client;

import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.Sfx;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/**
 * インクシューターの HUD：左上にインクタンク、右上に塗りの割合、上にボスの体力、左下に HP、右下にスペシャル。
 * 太い文字・インクの飛び散った飾り・半透明の枠。サーバーの "fps.hud" で値を受ける。
 */
public final class FpsHud {
	private FpsHud() {}

	private static final int PINK = 0xFF5CA8;
	private static final int PURPLE = 0x8A3CD8;

	private static int hp = 100;
	private static int tank = 100;
	private static int down = 0;
	private static int bossHp = 0;
	private static int bossMax = 0;
	private static int phase = 1;
	private static int kills = 0;
	private static int special = 0;
	private static int pinkPm = 0;
	private static int purplePm = 0;
	private static boolean squid = false;
	private static float dispHp = 100f;
	private static float dispBoss = 1f;

	private static long shotMs = -99999;
	private static long hitMs = -99999;
	private static int hitKind = 1;
	private static long hurtMs = -99999;
	private static long bombMs = -99999;

	private record Hurt(float srcYaw, long ms) {}

	private static final List<Hurt> HURTS = new ArrayList<>();

	// ---------- サーバーからの入力 ----------

	static void onHud(String a) {
		String[] p = a.split(",");
		if (p.length < 12) return;
		try {
			int nhp = Integer.parseInt(p[0]);
			tank = Integer.parseInt(p[1]);
			down = Integer.parseInt(p[2]);
			bossHp = Integer.parseInt(p[3]);
			bossMax = Integer.parseInt(p[4]);
			phase = Integer.parseInt(p[5]);
			kills = Integer.parseInt(p[6]);
			special = Integer.parseInt(p[7]);
			pinkPm = Integer.parseInt(p[8]);
			purplePm = Integer.parseInt(p[9]);
			squid = "1".equals(p[11]);
			if (nhp > hp) dispHp = nhp;
			hp = nhp;
		} catch (NumberFormatException ignored) {
		}
	}

	static void onShot() {
		shotMs = System.currentTimeMillis();
	}

	private static long chargedMs = -99999;

	static void onCharged() {
		chargedMs = System.currentTimeMillis();
		Sfx.play(SoundEvents.NOTE_BLOCK_PLING, 1.9f);
	}

	static void onBomb() {
		bombMs = System.currentTimeMillis();
	}

	static void onHit(String a) {
		hitMs = System.currentTimeMillis();
		hitKind = a.isEmpty() ? 1 : a.charAt(0) - '0';
		if (hitKind == 3) {
			Sfx.play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6f);
		} else if (hitKind == 2) {
			Sfx.play(SoundEvents.ARROW_HIT_PLAYER, 1.6f);
		} else {
			Sfx.play(SoundEvents.ARROW_HIT_PLAYER, 1.1f, 0.5f);
		}
	}

	static void onHurt(String a) {
		String[] p = a.split(",");
		if (p.length < 2) return;
		try {
			double dx = Double.parseDouble(p[0]);
			double dz = Double.parseDouble(p[1]);
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			long now = System.currentTimeMillis();
			HURTS.add(new Hurt(yaw, now));
			if (HURTS.size() > 6) HURTS.remove(0);
			hurtMs = now;
		} catch (NumberFormatException ignored) {
		}
	}

	static void reset() {
		hp = 100;
		tank = 100;
		down = 0;
		bossHp = 0;
		bossMax = 0;
		phase = 1;
		kills = 0;
		special = 0;
		pinkPm = 0;
		purplePm = 0;
		squid = false;
		dispHp = 100f;
		dispBoss = 1f;
		HURTS.clear();
		shotMs = hitMs = hurtMs = bombMs = -99999;
	}

	// ---------- 遊び方・ヒント・目的 ----------

	private static boolean howtoOpen = false;
	private static boolean howtoShort = false;
	private static boolean howtoSent = false;
	private static long howtoMs = 0;
	private static final java.util.Set<String> hintsShown = new java.util.HashSet<>();
	private static String hintText = null;
	private static long hintMs = 0;

	static void onHowto(String a) {
		if ("close".equals(a)) {
			howtoOpen = false;
			return;
		}
		howtoOpen = true;
		howtoShort = "short".equals(a);
		howtoSent = false;
		howtoMs = System.currentTimeMillis();
		Sfx.play(SoundEvents.NOTE_BLOCK_BELL, 1.4f);
	}

	static boolean howtoOpen() {
		return howtoOpen && !howtoSent && System.currentTimeMillis() - howtoMs > 700;
	}

	/** 閉じる操作。初めて閉じたら true（サーバーへ通知する）。 */
	static boolean howtoClose() {
		if (howtoSent) return false;
		howtoSent = true;
		Sfx.play(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f);
		return true;
	}

	static void howtoReset() {
		howtoOpen = false;
		hintsShown.clear();
		hintText = null;
	}

	/** 同じヒントは 1 回だけ。 */
	private static void hint(String key, String text) {
		if (!hintsShown.add(key)) return;
		hintText = text;
		hintMs = System.currentTimeMillis();
	}

	private static void drawHowto(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		g.fill(0, 0, w, h, argb(0.72, 0x000000));
		if (howtoShort) {
			String t = "もくてき：ピンクで床を塗って ボスをたおせ！　Enter か Z ですすむ";
			txt(g, font, t, w / 2f - tw(font, t, 1.2f) / 2f, h / 2f - 5, 1.2f, 0xFFFFFFFF);
			return;
		}
		int pw = (int) (w * 0.62);
		int px = (w - pw) / 2;
		int py = (int) (h * 0.10);
		int ph = (int) (h * 0.78);
		g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, argb(1, PINK));
		g.fill(px, py, px + pw, py + ph, 0xF0161826);
		String title = "あそびかた";
		txt(g, font, title, w / 2f - tw(font, title, 2.0f) / 2f, py + 8, 2.0f, argb(1, PINK));
		String[] lines = {
			"【うつ】　みぎクリックで ラブシューターを発射。インクで床やカベがピンクにぬれる",
			"【ぬる】　ピンクの面が多いほど、ボスに あたえるダメージが大きくなる",
			"【もぐる】しゃがむと 自分のピンクの中に もぐれる。はやく動けて、インクもたまる",
			"【かいふく】インクが切れたら もぐって回復！ 紫の床にいると動きが鈍って ダメージ",
			"【スペシャル】ぬるとゲージが たまる。いっぱいで [" + FpsClientInit.specialKeyName() + "] ラブボム！",
			"【もくてき】ボスの 3 だんかいを のりこえて、ピンクで たおせ！",
			"【コツ】しょうげき波は ジャンプでかわす。やられても すこしで ふっかつ"
		};
		float maxW = 0;
		for (String l : lines) maxW = Math.max(maxW, tw(font, l, 1f));
		float sc = Math.min(0.95f, (pw - 24) / Math.max(1f, maxW));
		int step = Math.max(12, Math.min(24, (ph - 70) / lines.length));
		int ly = py + 36;
		for (String l : lines) {
			txt(g, font, l, px + 12, ly, sc, 0xFFF0F2FF);
			ly += step;
		}
		boolean blink = (now / 500) % 2 == 0;
		String ok = "Enter か Z キーで はじめる";
		txt(g, font, ok, w / 2f - tw(font, ok, 1.3f) / 2f, py + ph - 20, 1.3f, argb(blink ? 1 : 0.4, 0xFFE04A));
	}

	private static void drawObjectiveAndHint(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		String o = "もくてき：ピンクで床をぬって ボスをたおせ！";
		txt(g, font, o, w / 2f - tw(font, o, 0.9f) / 2f, h - 14, 0.9f, argb(0.85, 0xFFFFFF));
		if (hintText != null) {
			double t = (now - hintMs) / 4500.0;
			if (t >= 1) {
				hintText = null;
			} else {
				double al = t < 0.1 ? t / 0.1 : t > 0.8 ? (1 - t) / 0.2 : 1;
				g.fill(w / 2 - (int) (tw(font, hintText, 1.1f) / 2) - 6, (int) (h * 0.66) - 4, w / 2 + (int) (tw(font, hintText, 1.1f) / 2) + 6, (int) (h * 0.66) + 14, argb(0.55 * al, 0x000000));
				txt(g, font, hintText, w / 2f - tw(font, hintText, 1.1f) / 2f, h * 0.66f, 1.1f, argb(al, 0xFFE04A));
			}
		}
		if (tank < 20 && !squid) hint("tank", "ヒント：インクが切れそう！ しゃがんで 自分の色に もぐって回復");
		if (squid) hint("squid", "ヒント：もぐり中は はやく動けて、インクも どんどん回復するよ");
		if (down > 0) hint("down", "ヒント：やられても すこしで ふっかつ。紫の床は避けよう");
		if (special >= 100) hint("special", "ヒント：スペシャルがたまった！ [" + FpsClientInit.specialKeyName() + "] ラブボムで 一気にぬろう");
	}

	static void tick(Minecraft mc) {
		if (dispHp > hp) dispHp = Math.max(hp, dispHp - 1.2f);
		float target = bossMax <= 0 ? 1f : (float) bossHp / bossMax;
		if (dispBoss > target) dispBoss = Math.max(target, dispBoss - 0.004f);
		else dispBoss = target;
	}

	// ---------- 描画の道具 ----------

	private static int argb(double alpha, int rgb) {
		int a = (int) Mth.clamp(alpha * 255, 0, 255);
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	private static Component bold(String s) {
		return Component.literal(s).withStyle(ChatFormatting.BOLD);
	}

	/** 太い文字（左上が x,y）。 */
	private static void txt(GuiGraphicsExtractor g, Font font, String s, float x, float y, float scale, int argb) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(scale, scale);
		g.text(font, bold(s), 0, 0, argb, true);
		pose.popMatrix();
	}

	private static float tw(Font font, String s, float scale) {
		return font.width(bold(s)) * scale;
	}

	/** 塗りつぶしの円。 */
	private static void blob(GuiGraphicsExtractor g, int cx, int cy, int r, int argb) {
		for (int dy = -r; dy <= r; dy++) {
			int half = (int) Math.round(Math.sqrt(Math.max(0, (double) r * r - (double) dy * dy)));
			g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, argb);
		}
	}

	/** インクの飛び散った形（真ん中の大きな玉とまわりの小さな玉としずく）。 */
	private static void splat(GuiGraphicsExtractor g, int cx, int cy, int size, int argb, int seed) {
		blob(g, cx, cy, size, argb);
		for (int i = 0; i < 6; i++) {
			double a = (seed * 1.7 + i * 1.13) % (Math.PI * 2);
			double d = size * (1.15 + 0.35 * ((seed + i * 3) % 4) / 3.0);
			int r = Math.max(1, (int) (size * (0.18 + 0.12 * ((i + seed) % 3))));
			blob(g, cx + (int) Math.round(Math.cos(a) * d), cy + (int) Math.round(Math.sin(a) * d), r, argb);
		}
	}

	// ---------- 描画 ----------

	static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (!FpsClientInit.active() || FpsFx.jigenActive()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		Font font = mc.font;
		int w = g.guiWidth();
		int h = g.guiHeight();
		long now = System.currentTimeMillis();

		drawVignette(g, w, h, now);
		drawHurtArcs(g, mc, w, h, now);
		drawBossBar(g, font, w);
		drawTank(g, font, w, h, now);
		drawObjectiveAndHint(g, font, w, h, now);
		drawPaintGauge(g, font, w, h);
		drawCrosshair(g, font, w, h, now);
		drawHp(g, font, w, h, now);
		drawSpecial(g, font, w, h, now);
		if (down > 0) drawDown(g, font, w, h);
		if (howtoOpen) drawHowto(g, font, w, h, now);
		double bomb = (now - bombMs) / 600.0;
		double ch = (now - chargedMs) / 2200.0;
		if (ch >= 0 && ch < 1) {
			String t = "スペシャル じゅんびOK！";
			float sc = 1.8f;
			txt(g, font, t, w / 2f - tw(font, t, sc) / 2f, h * 0.30f, sc, argb(1 - ch * ch, 0xFFE04A));
			String k = "[" + FpsClientInit.specialKeyName() + "] ラブボム";
			txt(g, font, k, w / 2f - tw(font, k, 1.2f) / 2f, h * 0.30f + 20, 1.2f, argb(1 - ch * ch, 0xFFFFFF));
			g.fillGradient(0, h - h / 4, w, h, argb(0, PINK), argb((1 - ch) * 0.35, PINK));
		}
		if (bomb >= 0 && bomb < 1) g.fill(0, 0, w, h, argb((1 - bomb) * 0.6, 0xFFB0D8));
	}

	private static void drawVignette(GuiGraphicsExtractor g, int w, int h, long now) {
		double age = (now - hurtMs) / 450.0;
		double a = 0;
		int col = 0xFF1020;
		if (age >= 0 && age < 1) a = (1 - age) * 0.55;
		if (hp <= 30 && down <= 0) a = Math.max(a, 0.18 + 0.12 * Math.sin(now / 160.0));
		if (squid) {
			a = Math.max(a, 0.28);
			col = PINK;
		}
		if (a <= 0.01) return;
		int band = h / 3;
		g.fillGradient(0, 0, w, band, argb(a, col), argb(0, col));
		g.fillGradient(0, h - band, w, h, argb(0, col), argb(a, col));
	}

	private static void drawHurtArcs(GuiGraphicsExtractor g, Minecraft mc, int w, int h, long now) {
		HURTS.removeIf(x -> now - x.ms() > 1000);
		if (HURTS.isEmpty()) return;
		int cx = w / 2;
		int cy = h / 2;
		double radius = Math.min(w, h) * 0.2;
		float playerYaw = mc.player.getYRot();
		for (Hurt hu : HURTS) {
			double alpha = 1 - (now - hu.ms()) / 1000.0;
			float rel = hu.srcYaw() - playerYaw;
			for (int i = -10; i <= 10; i++) {
				double ang = Math.toRadians(rel + i * 2.6);
				double fall = 1 - Math.abs(i) / 11.0;
				int px = cx + (int) Math.round(Math.sin(ang) * radius);
				int py = cy - (int) Math.round(Math.cos(ang) * radius);
				blob(g, px, py, 2, argb(alpha * fall, PURPLE));
			}
		}
	}

	private static void drawCrosshair(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		int cx = w / 2;
		int cy = h / 2;
		double kick = Math.max(0, 1 - (now - shotMs) / 160.0);
		int r = 7 + (int) Math.round(kick * 4);
		boolean empty = tank < 2 && !squid;
		int col = (down > 0) ? 0xB0A0A0A0 : empty ? 0xFFFF4A5A : (squid ? PINK | 0xFF000000 : 0xFFFFFFFF);
		for (int i = 0; i < 16; i++) {
			if (i % 4 == 0) continue; // 4 か所をあけて「リング」に見せる
			double a = Math.PI * 2 * i / 16;
			int x = cx + (int) Math.round(Math.cos(a) * r);
			int y = cy + (int) Math.round(Math.sin(a) * r);
			g.fill(x - 1, y - 1, x + 2, y + 2, 0x80000000);
			g.fill(x, y, x + 1, y + 1, col);
		}
		g.fill(cx - 1, cy - 1, cx + 1, cy + 1, argb(1, PINK));
		if (empty) {
			String s = "インクなし！ しゃがんで回復";
			txt(g, font, s, cx - tw(font, s, 0.9f) / 2f, cy + 16, 0.9f, 0xFFFF6070);
		}
		// ヒットマーカー
		double hage = (now - hitMs) / 280.0;
		if (hage >= 0 && hage < 1) {
			int c = hitKind == 3 ? 0xFF3B3B : hitKind == 2 ? 0xFFD83A : 0xFFFFFF;
			double a = 1 - hage * hage;
			int size = hitKind == 3 ? 3 : 2;
			int spread = 8 + (int) Math.round(hage * 4);
			for (int i = 0; i < 3; i++) {
				int o = spread + i * 2;
				for (int sx = -1; sx <= 1; sx += 2) {
					for (int sy = -1; sy <= 1; sy += 2) {
						int x = cx + sx * o;
						int y = cy + sy * o;
						g.fill(x - size, y - size, x + size, y + size, argb(a * 0.4, 0x000000));
						g.fill(x - size + 1, y - size + 1, x + size - 1, y + size - 1, argb(a, c));
					}
				}
			}
		}
	}

	private static void drawTank(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		int x = 10;
		int y = 34;
		int tw = Math.max(24, (int) (w * 0.055));
		int th = Math.max(40, (int) (h * 0.17));
		splat(g, x + tw / 2 + 4, y + th / 2, tw / 2 + 4, argb(0.30, PINK), 3);
		// タンク（外枠 → 中身）
		g.fill(x - 1, y + 3, x + tw + 1, y + th + 1, 0xCC10101C);
		g.fill(x + tw / 4, y - 1, x + tw * 3 / 4, y + 4, 0xCC10101C);
		g.fill(x, y + 4, x + tw, y + th, 0x88202030);
		float ratio = Mth.clamp(tank / 100f, 0f, 1f);
		int fillH = (int) ((th - 4) * ratio);
		int fy = y + th - fillH;
		int col = ratio < 0.2f ? 0xFFFF4A5A : PINK | 0xFF000000;
		g.fill(x, fy, x + tw, y + th, col);
		g.fill(x, fy, x + tw, fy + 2, 0x66FFFFFF);
		if (fillH > 6) blob(g, x + tw / 3, fy + (y + th - fy) / 2, 2, 0x55FFFFFF);
		String n = tank + "%";
		txt(g, font, n, x + tw + 6, y + th / 2f - 8, 1.5f, 0xFFFFFFFF);
		txt(g, font, "インク", x + tw + 6, y + th / 2f + 6, 0.8f, 0xFFD0D6E8);
		if (squid) txt(g, font, "もぐり中！", x + tw + 6, y + th / 2f + 16, 0.8f, argb(1, PINK));
	}

	private static void drawPaintGauge(GuiGraphicsExtractor g, Font font, int w, int h) {
		int gw = (int) (w * 0.26);
		int x = w - gw - 10;
		int y = 34;
		splat(g, x + gw - 6, y + 10, 12, argb(0.25, PURPLE), 5);
		String t = "ぬった わりあい";
		txt(g, font, t, x, y - 2, 0.85f, 0xFFE8EAF4);
		int by = y + 10;
		int bh = 9;
		g.fill(x - 1, by - 1, x + gw + 1, by + bh + 1, 0xCC05060C);
		g.fill(x, by, x + gw, by + bh, 0x88303448);
		// 左右の色で押し合う：境目はピンクと紫の量の比（まだ塗っていなければ真ん中）
		int sum = pinkPm + purplePm;
		float frac = sum <= 0 ? 0.5f : (float) pinkPm / sum;
		int bx = x + (int) (gw * frac);
		g.fill(x, by, x + gw, by + bh, PURPLE | 0xFF000000);
		g.fill(x, by, bx, by + bh, PINK | 0xFF000000);
		g.fill(x, by, x + gw, by + 2, 0x33FFFFFF);
		// ぎざぎざの境目としるし
		for (int yy = 0; yy < bh; yy += 2) {
			int off = (yy / 2) % 2 == 0 ? -2 : 2;
			g.fill(bx + off - 1, by + yy, bx + off + 2, by + yy + 2, 0xFFFFFFFF);
		}
		g.fill(bx - 1, by - 3, bx + 2, by + bh + 3, 0xFFFFFFFF);
		String ps = "ピンク " + Math.round(pinkPm / 10f) + "%";
		String us = "むらさき " + Math.round(purplePm / 10f) + "%";
		txt(g, font, ps, x, by + bh + 3, 0.8f, argb(1, PINK));
		txt(g, font, us, x + gw - tw(font, us, 0.8f), by + bh + 3, 0.8f, argb(1, 0xB070FF));
		String k = "ぶんしん撃破 " + kills;
		txt(g, font, k, x + gw - tw(font, k, 0.8f), by + bh + 14, 0.8f, 0xFFC8CCDC);
	}

	private static int hpColor(float ratio) {
		if (ratio > 0.5f) return 0xFF3CE08A;
		if (ratio > 0.25f) return 0xFFFFC83C;
		return 0xFFFF3B4A;
	}

	private static void drawHp(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		int pw = (int) (w * 0.18);
		int ph = (int) (h * 0.10);
		int x = 8;
		int y = h - 8 - ph;
		float ratio = Mth.clamp(hp / 100f, 0f, 1f);
		int col = hpColor(ratio);
		g.fill(x, y, x + pw, y + ph, 0x66000000);
		splat(g, x + 2, y + ph - 2, 5, argb(0.5, col), 2);
		boolean low = hp <= 30 && Math.sin(now / 120.0) > 0;
		String num = String.valueOf(hp);
		txt(g, font, num, x + 8, y + 2, 2.0f, low ? 0xFFFF6070 : 0xFFFFFFFF);
		txt(g, font, "HP", x + 12 + tw(font, num, 2.0f), y + 10, 0.8f, 0xFFB0B8CC);
		int bx = x + 6;
		int bw = pw - 12;
		int by = y + ph - 6;
		g.fill(bx, by, bx + bw, by + 3, 0x99101420);
		g.fill(bx, by, bx + (int) (bw * Mth.clamp(dispHp / 100f, 0f, 1f)), by + 3, 0xCCFFFFFF);
		g.fill(bx, by, bx + (int) (bw * ratio), by + 3, col);
	}

	private static void drawSpecial(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		int pw = (int) (w * 0.18);
		int ph = (int) (h * 0.10);
		int right = w - 8;
		int x = right - pw;
		int y = h - 8 - ph;
		boolean full = special >= 100;
		g.fill(x, y, right, y + ph, 0x66000000);
		splat(g, right - 2, y + ph - 2, 5, argb(0.5, PINK), 4);
		String label = "ラブボム";
		txt(g, font, label, x + 6, y + 2, 1.1f, full ? argb(1, 0xFFE04A) : 0xFFFFFFFF);
		if (full) {
			String k = "[" + FpsClientInit.specialKeyName() + "] ためた！";
			boolean on = Math.sin(now / 120.0) > -0.3;
			if (on) txt(g, font, k, right - 6 - tw(font, k, 1.0f), y + 3, 1.0f, argb(1, 0xFFE04A));
		} else {
			txt(g, font, special + "%", right - 6 - tw(font, special + "%", 1.2f), y + 2, 1.2f, 0xFFD0D6E8);
		}
		int bx = x + 6;
		int bw = pw - 12;
		int by = y + ph - 8;
		g.fill(bx, by, bx + bw, by + 5, 0x99101420);
		g.fill(bx, by, bx + (int) (bw * Mth.clamp(special / 100f, 0f, 1f)), by + 5, full ? 0xFFFFE04A : PINK | 0xFF000000);
		g.fill(bx, by, bx + (int) (bw * Mth.clamp(special / 100f, 0f, 1f)), by + 2, 0x55FFFFFF);
	}

	private static void drawBossBar(GuiGraphicsExtractor g, Font font, int w) {
		if (bossMax <= 0) return;
		int bw = (int) (w * 0.5);
		int x0 = (w - bw) / 2;
		int y0 = 22;
		int pc = phase >= 3 ? 0xFFFF2E4E : phase == 2 ? 0xFFFF8A3C : 0xFFB070FF;
		txt(g, font, ClientState.name(), x0, y0 - 12, 1.2f, 0xFFFFFFFF);
		String ph = "だんかい " + phase + "/3";
		txt(g, font, ph, x0 + bw - tw(font, ph, 0.9f), y0 - 10, 0.9f, pc);
		int bh = 6;
		g.fill(x0 - 1, y0 - 1, x0 + bw + 1, y0 + bh + 1, 0xAA05060C);
		g.fill(x0, y0, x0 + bw, y0 + bh, 0xAA2A1830);
		float ratio = Mth.clamp((float) bossHp / bossMax, 0f, 1f);
		g.fill(x0, y0, x0 + (int) (bw * Mth.clamp(dispBoss, 0f, 1f)), y0 + bh, 0xFFFFD0E8);
		g.fill(x0, y0, x0 + (int) (bw * ratio), y0 + bh, pc);
		g.fill(x0, y0, x0 + (int) (bw * ratio), y0 + 2, 0x44FFFFFF);
		g.fill(x0 + bw / 3, y0, x0 + bw / 3 + 1, y0 + bh, 0xFF05060C);
		g.fill(x0 + bw * 2 / 3, y0, x0 + bw * 2 / 3 + 1, y0 + bh, 0xFF05060C);
	}

	private static void drawDown(GuiGraphicsExtractor g, Font font, int w, int h) {
		g.fill(0, 0, w, h, 0xAA202030);
		g.fillGradient(0, 0, w, h / 2, 0x66FF1020, 0x00FF1020);
		String d = "やられた！";
		txt(g, font, d, w / 2f - tw(font, d, 5f) / 2f, h / 2f - 44, 5f, 0xFFFF3B4A);
		String s = "ふっかつまで " + ((down + 19) / 20);
		txt(g, font, s, w / 2f - tw(font, s, 2f) / 2f, h / 2f + 12, 2f, 0xFFFFFFFF);
	}
}
