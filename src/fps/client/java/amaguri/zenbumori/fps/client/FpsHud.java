package amaguri.zenbumori.fps.client;

import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/** シューターの HUD：十字・HP・弾数・ボスの体力・被弾方向・ヒットマーカー・撃破数。サーバーの "fps.hud" で値を受ける。 */
public final class FpsHud {
	private FpsHud() {}

	private static int hp = 100;
	private static int ammo = 12;
	private static int reload = -1;
	private static int bossHp = 0;
	private static int bossMax = 0;
	private static int phase = 1;
	private static int kills = 0;
	private static int down = 0;
	private static float dispHp = 100f;
	private static float dispBoss = 1f;

	private static long shotMs = -99999;
	private static long hitMs = -99999;
	private static int hitKind = 1;
	private static long hurtMs = -99999;
	private static long downSeenMs = -99999;

	private record Hurt(float srcYaw, long ms) {}

	private static final List<Hurt> HURTS = new ArrayList<>();

	private static final int MAG = 12;

	// ---------- サーバーからの入力 ----------

	static void onHud(String a) {
		String[] p = a.split(",");
		if (p.length < 9) return;
		try {
			int nhp = Integer.parseInt(p[0]);
			ammo = Integer.parseInt(p[1]);
			reload = Integer.parseInt(p[2]);
			bossHp = Integer.parseInt(p[3]);
			bossMax = Integer.parseInt(p[4]);
			phase = Integer.parseInt(p[5]);
			kills = Integer.parseInt(p[6]);
			int ndown = Integer.parseInt(p[7]);
			if (nhp > hp) dispHp = nhp;
			hp = nhp;
			down = ndown;
			if (ndown > 0) downSeenMs = System.currentTimeMillis();
		} catch (NumberFormatException ignored) {
		}
	}

	static void onShot() {
		shotMs = System.currentTimeMillis();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.setXRot(Math.max(-90f, mc.player.getXRot() - 0.9f));
	}

	static void onHit(String a) {
		hitMs = System.currentTimeMillis();
		hitKind = a.isEmpty() ? 1 : a.charAt(0) - '0';
		if (hitKind == 3) {
			Sfx.play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6f);
		} else if (hitKind == 2) {
			Sfx.play(SoundEvents.ARROW_HIT_PLAYER, 1.6f);
		} else {
			Sfx.play(SoundEvents.ARROW_HIT_PLAYER, 1.1f, 0.6f);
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
		ammo = MAG;
		reload = -1;
		bossHp = 0;
		bossMax = 0;
		phase = 1;
		kills = 0;
		down = 0;
		dispHp = 100f;
		dispBoss = 1f;
		HURTS.clear();
		shotMs = hitMs = hurtMs = downSeenMs = -99999;
	}

	static void tick(Minecraft mc) {
		// 表示用の HP は減るときだけゆっくり追いかける
		if (dispHp > hp) dispHp = Math.max(hp, dispHp - 1.2f);
		float target = bossMax <= 0 ? 1f : (float) bossHp / bossMax;
		if (dispBoss > target) dispBoss = Math.max(target, dispBoss - 0.006f);
		else dispBoss = target;
	}

	// ---------- 描画 ----------

	private static int argb(double alpha, int rgb) {
		int a = (int) Mth.clamp(alpha * 255, 0, 255);
		return (a << 24) | (rgb & 0xFFFFFF);
	}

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
		drawCrosshair(g, w, h, now);
		drawHp(g, font, w, h, now);
		drawAmmo(g, font, w, h, now);
		drawKills(g, font, w);
		if (down > 0) drawDown(g, font, w, h, now);
	}

	private static void drawVignette(GuiGraphicsExtractor g, int w, int h, long now) {
		double age = (now - hurtMs) / 450.0;
		double a = 0;
		if (age >= 0 && age < 1) a = (1 - age) * 0.55;
		if (hp <= 30 && down <= 0) a = Math.max(a, 0.18 + 0.12 * Math.sin(now / 160.0));
		if (a <= 0.01) return;
		int band = h / 3;
		g.fillGradient(0, 0, w, band, argb(a, 0xFF1020), 0x00FF1020);
		g.fillGradient(0, h - band, w, h, 0x00FF1020, argb(a, 0xFF1020));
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
				g.fill(px - 3, py - 3, px + 3, py + 3, argb(alpha * fall, 0xFF2A2A));
				int qx = cx + (int) Math.round(Math.sin(ang) * (radius + 7));
				int qy = cy - (int) Math.round(Math.cos(ang) * (radius + 7));
				g.fill(qx - 1, qy - 1, qx + 2, qy + 2, argb(alpha * fall * 0.7, 0xFFB0B0));
			}
		}
	}

	private static void drawCrosshair(GuiGraphicsExtractor g, int w, int h, long now) {
		int cx = w / 2;
		int cy = h / 2;
		double kick = Math.max(0, 1 - (now - shotMs) / 200.0);
		int gap = 4 + (int) Math.round(kick * 9);
		int len = 6;
		int col = (reload >= 0 || down > 0) ? 0xB0A0A0A0 : 0xFFFFFFFF;
		int shadow = 0x90000000;
		// 上下左右の 4 本
		g.fill(cx - 2, cy - gap - len - 1, cx + 2, cy - gap + 1, shadow);
		g.fill(cx - 2, cy + gap - 1, cx + 2, cy + gap + len + 1, shadow);
		g.fill(cx - gap - len - 1, cy - 2, cx - gap + 1, cy + 2, shadow);
		g.fill(cx + gap - 1, cy - 2, cx + gap + len + 1, cy + 2, shadow);
		g.fill(cx - 1, cy - gap - len, cx + 1, cy - gap, col);
		g.fill(cx - 1, cy + gap, cx + 1, cy + gap + len, col);
		g.fill(cx - gap - len, cy - 1, cx - gap, cy + 1, col);
		g.fill(cx + gap, cy - 1, cx + gap + len, cy + 1, col);
		// 中心のドット
		g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFFF4FA0);

		// ヒットマーカー（×）
		double hage = (now - hitMs) / 280.0;
		if (hage >= 0 && hage < 1) {
			int c = hitKind == 3 ? 0xFF3B3B : hitKind == 2 ? 0xFFD83A : 0xFFFFFF;
			double a = 1 - hage * hage;
			int size = hitKind == 3 ? 3 : 2;
			int spread = 5 + (int) Math.round(hage * 4);
			for (int i = 0; i < 4; i++) {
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

		// リロードの進み
		if (reload >= 0 && down <= 0) {
			int bw = 44;
			int by = cy + 24;
			g.fill(cx - bw / 2 - 1, by - 1, cx + bw / 2 + 1, by + 5, 0xC0000000);
			g.fill(cx - bw / 2, by, cx - bw / 2 + bw * Mth.clamp(reload, 0, 100) / 100, by + 4, 0xFFFFD83A);
		}
	}

	private static int hpColor(float ratio) {
		if (ratio > 0.5f) return 0xFF3CE08A;
		if (ratio > 0.25f) return 0xFFFFC83C;
		return 0xFFFF3B4A;
	}

	private static void drawHp(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		int x = 20;
		int y = h - 76;
		float ratio = Mth.clamp(hp / 100f, 0f, 1f);
		int col = hpColor(ratio);
		g.fillGradient(x - 10, y - 6, x + 190, y + 66, 0x00000000, 0x99000000);
		g.fill(x - 10, y - 6, x - 7, y + 66, col);
		Draw.text(g, font, "HP", x, y, 0xFFA0A8BC, 1.2f);
		boolean low = hp <= 30 && Math.sin(now / 120.0) > 0;
		Draw.text(g, font, String.valueOf(hp), x, y + 12, low ? 0xFFFF6070 : 0xFFFFFFFF, 3.5f);
		int bx = x;
		int by = h - 28;
		int bw = 170;
		g.fill(bx - 1, by - 1, bx + bw + 1, by + 9, 0xFF05060C);
		g.fill(bx, by, bx + bw, by + 8, 0xFF1C2030);
		g.fill(bx, by, bx + (int) (bw * Mth.clamp(dispHp / 100f, 0f, 1f)), by + 8, 0xFFFFFFFF);
		g.fill(bx, by, bx + (int) (bw * ratio), by + 8, col);
		g.fill(bx, by, bx + (int) (bw * ratio), by + 3, 0x40FFFFFF);
		for (int i = 1; i < 10; i++) g.fill(bx + bw * i / 10, by, bx + bw * i / 10 + 1, by + 8, 0x66000000);
	}

	private static void drawAmmo(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		int right = w - 20;
		int y = h - 76;
		g.fillGradient(right - 220, y - 6, right + 10, y + 66, 0x00000000, 0x99000000);
		g.fill(right + 7, y - 6, right + 10, y + 66, 0xFFFF5CA8);
		String name = "ラブブラスター";
		Draw.text(g, font, name, right - font.width(name) * 1.2f, y, 0xFFA0A8BC, 1.2f);
		boolean reloading = reload >= 0;
		boolean low = ammo <= 3 && !reloading;
		String slash = " / ∞";
		float sw2 = font.width(slash) * 2.0f;
		if (reloading) {
			String t = "リロード中…";
			Draw.text(g, font, t, right - font.width(t) * 2.4f, y + 14, 0xFFFFD83A, 2.4f);
		} else {
			String num = String.valueOf(ammo);
			float nw = font.width(num) * 3.5f;
			int col = low && Math.sin(now / 110.0) > 0 ? 0xFFFF6070 : 0xFFFFFFFF;
			Draw.text(g, font, num, right - sw2 - nw, y + 12, col, 3.5f);
			Draw.text(g, font, slash, right - sw2, y + 24, 0xFFB8BED0, 2.0f);
		}
		// 弾のメモリ
		int pw = 7;
		int gap = 3;
		int total = MAG * (pw + gap) - gap;
		int px = right - total;
		int py = h - 28;
		for (int i = 0; i < MAG; i++) {
			int x0 = px + i * (pw + gap);
			boolean filled = reloading ? i < MAG * Mth.clamp(reload, 0, 100) / 100 : i < ammo;
			int c = filled ? (reloading ? 0xFFFFD83A : (low ? 0xFFFF4A5A : 0xFFFF7AC0)) : 0xFF262A3A;
			g.fill(x0 - 1, py - 1, x0 + pw + 1, py + 11, 0xFF05060C);
			g.fill(x0, py, x0 + pw, py + 10, c);
			if (filled) g.fill(x0, py, x0 + pw, py + 3, 0x50FFFFFF);
		}
	}

	private static void drawBossBar(GuiGraphicsExtractor g, Font font, int w) {
		if (bossMax <= 0) return;
		int bw = Math.min(400, (int) (w * 0.62));
		int x0 = (w - bw) / 2;
		int y0 = 26;
		String name = ClientState.name();
		int pc = phase >= 3 ? 0xFFFF2E4E : phase == 2 ? 0xFFFF8A3C : 0xFFFF5CA8;
		g.fill(x0 - 6, y0 - 20, x0 + bw + 6, y0 + 22, 0x66000000);
		Draw.text(g, font, name, x0, y0 - 17, 0xFFFFFFFF, 1.6f);
		String ph = "フェーズ " + phase + " / 3";
		Draw.text(g, font, ph, x0 + bw - font.width(ph) * 1.2f, y0 - 14, pc, 1.2f);
		int bh = 10;
		g.fill(x0 - 2, y0 - 2, x0 + bw + 2, y0 + bh + 2, 0xFF05060C);
		g.fill(x0, y0, x0 + bw, y0 + bh, 0xFF2A1830);
		float ratio = Mth.clamp((float) bossHp / bossMax, 0f, 1f);
		g.fill(x0, y0, x0 + (int) (bw * Mth.clamp(dispBoss, 0f, 1f)), y0 + bh, 0xFFFFD0E8);
		g.fill(x0, y0, x0 + (int) (bw * ratio), y0 + bh, pc);
		g.fill(x0, y0, x0 + (int) (bw * ratio), y0 + 3, 0x50FFFFFF);
		// 3 分割の目印
		g.fill(x0 + bw / 3 - 1, y0 - 2, x0 + bw / 3 + 1, y0 + bh + 2, 0xFF05060C);
		g.fill(x0 + bw * 2 / 3 - 1, y0 - 2, x0 + bw * 2 / 3 + 1, y0 + bh + 2, 0xFF05060C);
		String pct = Math.round(ratio * 100) + "%";
		Draw.text(g, font, pct, x0 + bw - font.width(pct), y0 + bh + 5, 0xFFC8CCDC, 1.0f);
	}

	private static void drawKills(GuiGraphicsExtractor g, Font font, int w) {
		String s = "撃破 " + kills;
		float sc = 1.6f;
		int tw = (int) (font.width(s) * sc);
		int x = w - tw - 24;
		g.fill(x - 8, 70, w - 12, 70 + 18, 0x88000000);
		g.fill(w - 15, 70, w - 12, 88, 0xFFFFD83A);
		Draw.text(g, font, s, x, 74, 0xFFFFFFFF, sc);
	}

	private static void drawDown(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		g.fill(0, 0, w, h, 0xAA202030);
		g.fillGradient(0, 0, w, h / 2, 0x66FF1020, 0x00FF1020);
		Draw.centered(g, font, "ダウン", w / 2f, h / 2f - 50, 0xFFFF3B4A, 6f);
		int sec = (down + 19) / 20;
		Draw.centered(g, font, "復活まで " + sec, w / 2f, h / 2f + 14, 0xFFFFFFFF, 2.2f);
	}
}
