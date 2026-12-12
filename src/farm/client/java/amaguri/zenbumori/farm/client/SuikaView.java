package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.game.GameView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 「コロコロ・ハーベスト」の画面。木箱・やわらかい背景・合体のポップ。状態は SuikaSim を読むだけ。 */
public final class SuikaView implements GameView {
	/** スプライト内で玉が占める割合（64px 中 46px）。 */
	private static final float SPRITE = 64f / 46f;
	private final SuikaSim sim;
	private int seenDrop = -999, seenMerge = -999, seenEnd = 0;
	private float k = 1f, ox, oy;

	public SuikaView(SuikaSim sim) {
		this.sim = sim;
	}

	@Override
	public void afterTick() {
		if (sim.lastDropTick != seenDrop) {
			seenDrop = sim.lastDropTick;
			if (sim.tick == seenDrop) Sfx.play("minecraft:block.wool.place", 1.3f);
		}
		if (sim.lastMergeTick != seenMerge) {
			seenMerge = sim.lastMergeTick;
			int lv = sim.pops.isEmpty() ? 1 : sim.pops.get(sim.pops.size() - 1).level;
			Sfx.play("minecraft:entity.experience_orb.pickup", 0.7f + lv * 0.08f);
			if (lv >= 8) Sfx.play("minecraft:block.amethyst_block.chime", 0.8f + (lv - 8) * 0.2f);
		}
		if (sim.endState != seenEnd) {
			seenEnd = sim.endState;
			if (seenEnd == 2) Sfx.play("minecraft:ui.toast.challenge_complete", 1.0f);
			else if (seenEnd == 1) Sfx.play("minecraft:entity.villager.no", 0.9f);
		}
	}

	private float sx(double x) {
		return ox + (float) x * k;
	}

	private float sy(double y) {
		return oy + (float) y * k;
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		renderGame(g, font, w, h, partial);
		if (sim.gate.open) {
			amaguri.zenbumori.farm.client.HelpCard.render(g, font, w, h, amaguri.zenbumori.farm.client.HelpPages.of("suika", null), sim.gate.shortMode, sim.gate.t);
		} else {
			amaguri.zenbumori.farm.client.HelpCard.objective(g, font, w, 2, "目的：同じ作物を合体させて黄金カブを作ろう（スコア " + sim.score + "）");
		}
	}

	private void renderGame(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		// 背景：麻袋の布目
		g.fill(0, 0, w, h, 0xFFCDB68A);
		for (int y = 0; y < h; y += 6) g.fill(0, y, w, y + 1, 0xFFC2AA7C);
		for (int x = 0; x < w; x += 6) g.fill(x, 0, x + 1, h, 0xFFD6C196);
		k = Math.max(0.8f, (h - 70f) / ((float) SuikaSim.H + 16f));
		float bw = (float) SuikaSim.W * k, bh = (float) SuikaSim.H * k;
		ox = (w - bw) / 2f;
		oy = (h - bh) / 2f + 6;
		drawCrate(g, bw, bh);
		drawInside(g, font, bw, bh);
		drawSidePanels(g, font, w, h, bw);
		Draw.centered(g, font, "選果台", w / 2f, 4, 0xFF5A3C20, 1.6f);
		Draw.centered(g, font, "←→: いどう　Z: おとす　X長押し: やめる", w / 2f, h - 12, 0xFF5A3C20, 1.0f);
		drawBanner(g, font, w, h);
	}

	private void drawCrate(GuiGraphicsExtractor g, float bw, float bh) {
		int x0 = Math.round(ox), y0 = Math.round(oy), x1 = Math.round(ox + bw), y1 = Math.round(oy + bh);
		int t = Math.max(10, Math.round(11 * k));
		// 樽の板（縦の板を並べる）
		g.fill(x0 - t - 2, y0 - 2, x1 + t + 2, y1 + t + 2, 0xFF3E2A1A);
		for (int i = 0; i < 2; i++) {
			int bx = i == 0 ? x0 - t : x1;
			g.fill(bx, y0, bx + t, y1 + t, 0xFF8A6238);
			g.fill(bx + t / 3, y0, bx + t / 3 + 1, y1 + t, 0xFF5E4026);
			g.fill(bx + 2 * t / 3, y0, bx + 2 * t / 3 + 1, y1 + t, 0xFF5E4026);
			g.fill(bx + 1, y0, bx + 3, y1 + t, 0xFFA77C4A);
		}
		g.fill(x0 - t, y1, x1 + t, y1 + t, 0xFF7A5430);
		for (int x = x0 - t; x < x1 + t; x += 24) g.fill(x, y1, x + 1, y1 + t, 0xFF50361F);
		// 鉄のたが
		for (int y = y0 + 20; y < y1; y += 90) {
			g.fill(x0 - t, y, x0, y + 5, 0xFF4B4F55);
			g.fill(x1, y, x1 + t, y + 5, 0xFF4B4F55);
			g.fill(x0 - t, y, x0, y + 1, 0xFF8A9098);
			g.fill(x1, y, x1 + t, y + 1, 0xFF8A9098);
		}
	}

	private void drawInside(GuiGraphicsExtractor g, Font font, float bw, float bh) {
		int x0 = Math.round(ox), y0 = Math.round(oy), x1 = Math.round(ox + bw), y1 = Math.round(oy + bh);
		g.fill(x0, y0, x1, y1, 0xFFE6CE8A);
		for (int y = y0 + 4; y < y1; y += 9) {
			for (int x = x0 + ((y / 9) % 2) * 7; x < x1; x += 14) g.fill(x, y, x + 6, y + 1, 0xFFD2B66C);
		}
		g.fill(x0, y1 - 6, x1, y1, 0xFFC9AA5E);
		// あふれの線
		int ly = Math.round(sy(SuikaSim.LINE_Y));
		double d = sim.danger();
		boolean blink = d > 0 && (sim.tick / 4) % 2 == 0;
		int lc = blink ? 0xFFE03030 : (d > 0 ? 0xFFFF9A9A : 0xFFE9A07A);
		for (int x = x0; x < x1; x += 12) g.fill(x, ly, Math.min(x + 7, x1), ly + 2, lc);
		// 持っている玉とガイド
		if (sim.endState == 0 && sim.cooldown == 0) {
			float hx = sx(sim.heldX());
			g.fill(Math.round(hx), Math.round(sy(SuikaSim.HOLD_Y)), Math.round(hx) + 1, y1, 0x33905A2A);
			drawBall(g, sim.cur, hx, sy(SuikaSim.HOLD_Y), 0f, 1f);
		}
		for (SuikaSim.Ball b : sim.balls) {
			float sc = b.pop > 0 ? 1f + 0.10f * b.pop / 10f : 1f;
			drawBall(g, b.level, sx(b.x), sy(b.y), (float) b.ang, sc);
		}
		for (SuikaSim.Pop p : sim.pops) drawPop(g, p);
	}

	private void drawBall(GuiGraphicsExtractor g, int level, float cx, float cy, float ang, float scale) {
		Art.Tex t = Art.get("farm/ball_" + level);
		float size = (float) SuikaSim.R[level] * 2f * k * SPRITE * scale;
		if (t == null) {
			int r = Math.round(size / 2 / SPRITE);
			g.fill(Math.round(cx) - r, Math.round(cy) - r, Math.round(cx) + r, Math.round(cy) + r, 0xFFE05040);
			return;
		}
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx, cy);
		pose.rotate(ang);
		Draw.image(g, t, -Math.round(size / 2), -Math.round(size / 2), Math.round(size), Math.round(size));
		pose.popMatrix();
	}

	private void drawPop(GuiGraphicsExtractor g, SuikaSim.Pop p) {
		int age = sim.tick - p.tick;
		if (age > 24) return;
		float cx = sx(p.x), cy = sy(p.y);
		float rad = ((float) SuikaSim.R[p.level] * 0.9f + age * 2.4f) * k;
		int a = Math.max(0, 255 - age * 11);
		for (int i = 0; i < 8; i++) {
			double ang = i * Math.PI / 4 + 0.3;
			int px = Math.round(cx + (float) Math.cos(ang) * rad), py = Math.round(cy + (float) Math.sin(ang) * rad);
			int s = Math.max(2, 5 - age / 6);
			g.fill(px - s, py - s, px + s, py + s, (a << 24) | 0xFFD84A);
			g.fill(px - s + 1, py - s + 1, px + s - 1, py + s - 1, (a << 24) | 0xFFF2A0);
		}
	}

	private void drawSidePanels(GuiGraphicsExtractor g, Font font, int w, int h, float bw) {
		int lx = Math.round(ox) - 150;
		if (lx < 6) lx = 6;
		int px = lx;
		int top = Math.round(oy) + 10;
		// 左：スコアと次の玉
		plank(g, px, top, 112, 58, 0xFFB7803F);
		Draw.text(g, font, "スコア", px + 8, top + 7, 0xFFF4E6BC, 1.0f);
		Draw.text(g, font, String.valueOf(sim.score), px + 8, top + 24, 0xFFFFFFFF, 2.0f);
		plank(g, px, top + 68, 112, 96, 0xFFB7803F);
		Draw.text(g, font, "つぎ", px + 8, top + 75, 0xFFF4E6BC, 1.0f);
		g.fill(px + 26, top + 90, px + 86, top + 150, 0xFFE6CE8A);
		float cs = k;
		k = Math.min(k, 1.0f);
		drawBall(g, sim.next, px + 56, top + 120, 0f, Math.min(1.25f, 26f / (float) SuikaSim.R[sim.next]));
		k = cs;
		// 右：進化の一覧
		int rx = Math.round(ox + bw) + 40;
		if (rx + 128 > w - 4) rx = w - 132;
		plank(g, rx, top, 124, 236, 0xFFB7803F);
		Draw.text(g, font, "じゅんばん", rx + 8, top + 6, 0xFFF4E6BC, 1.0f);
		for (int i = 0; i < SuikaSim.LEVELS; i++) {
			int yy = top + 20 + i * 19;
			boolean got = i <= sim.best;
			Art.Tex t = Art.get("farm/ball_" + i);
			if (t != null) Draw.image(g, t, rx + 6, yy - 3, 22, 22);
			Draw.text(g, font, SuikaSim.NAMES[i], rx + 32, yy + 2, got ? 0xFFFFFFFF : 0xFFD8B890, 1.0f);
		}
	}

	private static void plank(GuiGraphicsExtractor g, int x, int y, int w, int h, int c) {
		g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF4A3420);
		g.fill(x, y, x + w, y + h, 0xFF8C6A3E);
		for (int yy = y + 4; yy < y + h; yy += 5) g.fill(x, yy, x + w, yy + 1, 0xFF7C5C34);
		for (int xx = x + 4; xx < x + w; xx += 5) g.fill(xx, y, xx + 1, y + h, 0xFF9A7848);
		// ぬい目
		for (int xx = x + 3; xx < x + w - 3; xx += 6) {
			g.fill(xx, y + 2, xx + 3, y + 3, 0xFFE8D4A0);
			g.fill(xx, y + h - 3, xx + 3, y + h - 2, 0xFFE8D4A0);
		}
	}

	private void drawBanner(GuiGraphicsExtractor g, Font font, int w, int h) {
		if (sim.endState == 0) return;
		int a = Math.min(255, sim.endTimer * 18);
		int y = h / 2 - 28;
		g.fill(0, y, w, y + 56, (Math.min(a, 190) << 24) | 0x3A2410);
		if (sim.endState == 2) {
			Draw.centered(g, font, "黄金カブ！ できた！", w / 2f, y + 8, (a << 24) | 0xFFD84A, 3.0f);
		} else {
			Draw.centered(g, font, "おしまい！ スコア " + sim.score, w / 2f, y + 12, (a << 24) | 0xFFF3D0, 2.4f);
		}
	}
}
