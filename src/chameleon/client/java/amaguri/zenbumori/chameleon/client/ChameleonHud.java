package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.chameleon.Chameleon;
import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * かくれんぼの HUD：準備・鬼の残り時間（ポップな大きい数字）、残り人数、見つかりそう度の目、操作の案内、
 * スポイト・見落とされたの小さな知らせ、見つかった時のジャンプスケア、結果発表のランキング表。
 */
final class ChameleonHud {
	private static final int INK = 0xFF0E0A14, CREAM = 0xFFFFF4E0, PINK = 0xFFFF4F9A, YELLOW = 0xFFFFD23F, MINT = 0xFF3FE0C5, RED = 0xFFE0203C;

	private ChameleonHud() {}

	static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() instanceof PaintScreen) return;
		Font font = mc.font;
		int W = g.guiWidth(), H = g.guiHeight();
		long now = System.currentTimeMillis();
		int ph = ChameleonClient.phase;
		if (ph == Chameleon.PH_PREP || ph == Chameleon.PH_SEEK) {
			drawCountdown(g, font, W, now, ph == Chameleon.PH_SEEK);
			drawHelp(g, font, H, ph == Chameleon.PH_SEEK);
		}
		if (ph == Chameleon.PH_SEEK) {
			drawAlive(g, font, W);
			if (ChameleonClient.meter >= 0) drawEye(g, font, W, H, now);
		}
		if (ph == Chameleon.PH_PREP) drawSpoitToast(g, font, W, H, now);
		if (ph == Chameleon.PH_SEEK) drawMissToast(g, font, W, H, now);
		if (ph == Chameleon.PH_RESULT) drawBoard(g, font, W, H, now);
		drawJumpscare(g, font, W, H, now);
	}

	// ---------- 残り時間 ----------

	private static void drawCountdown(GuiGraphicsExtractor g, Font font, int W, long now, boolean seek) {
		int left = ChameleonClient.left;
		int secs = (int) Math.ceil(left / 20.0);
		boolean hurry = secs <= 10;
		int cx = W / 2;
		String label = seek ? "おにの じかん" : "かくれる じかん";
		int lw = font.width(label) + 12;
		Pop.chip(g, cx - lw / 2, 4, cx + lw / 2, 16, seek ? RED : YELLOW, INK);
		g.text(font, label, cx - font.width(label) / 2, 6, seek ? CREAM : INK, false);
		// 数字（秒が変わるたびに弾む・残り 10 秒は赤く震える）
		float frac = (left % 20) / 20f;
		float pop = Pop.pulse(1f - frac);
		float scale = (hurry ? 4.4f : 3.6f) * (1f + (hurry ? 0.35f : 0.22f) * pop);
		float shake = hurry ? (float) Math.sin(now / 30.0) * 1.5f : 0f;
		float tilt = (float) Math.sin(now / 420.0) * 3f + pop * (secs % 2 == 0 ? 6f : -6f);
		int fill = hurry ? RED : seek ? MINT : YELLOW;
		Pop.tilted(g, font, Integer.toString(Math.max(0, secs)), cx + shake, 36, scale, tilt, fill, INK);
		// 残りのゲージ
		int bw = 84;
		float r = ChameleonClient.total <= 0 ? 0 : Math.max(0, Math.min(1, left / (float) ChameleonClient.total));
		g.fill(cx - bw / 2 - 1, 55, cx + bw / 2 + 1, 60, INK);
		g.fill(cx - bw / 2, 56, cx - bw / 2 + (int) (bw * r), 59, fill);
	}

	private static void drawAlive(GuiGraphicsExtractor g, Font font, int W) {
		String s = "のこり " + ChameleonClient.alive + " / " + ChameleonClient.hiders + " 人";
		int w = font.width(s) + 22;
		int x1 = W - 6, x0 = x1 - w;
		Pop.chip(g, x0, 6, x1, 22, 0xFF2B2040, INK);
		// 小さなマネキン
		g.fill(x0 + 6, 9, x0 + 10, 13, CREAM);
		g.fill(x0 + 5, 13, x0 + 11, 18, CREAM);
		g.fill(x0 + 6, 18, x0 + 10, 21, CREAM);
		g.text(font, s, x0 + 16, 10, CREAM, true);
	}

	/** 見つかりそう度の目（見られていると開いて赤く光る）。 */
	private static void drawEye(GuiGraphicsExtractor g, Font font, int W, int H, long now) {
		float open = Math.max(0, Math.min(1, ChameleonClient.meter / 100f));
		boolean seen = ChameleonClient.seen;
		int cx = W / 2, cy = H - 74;
		if (seen) {
			int a = (int) (0x50 + 0x30 * Math.sin(now / 120.0));
			g.fillGradient(0, 0, W, 40, (a << 24) | 0xFF0020, 0x00FF0020);
			g.fillGradient(0, H - 40, W, H, 0x00FF0020, (a << 24) | 0xFF0020);
		}
		int hw = 22, hh = Math.max(1, (int) (2 + 9 * open));
		int jitter = seen ? (int) (Math.sin(now / 40.0) * 1.5) : 0;
		// まつ毛の縁（暗い）→ 白目 → 黒目
		for (int y = -hh - 1; y <= hh + 1; y++) {
			double k = 1 - (y / (double) (hh + 1)) * (y / (double) (hh + 1));
			int w = (int) Math.round((hw + 1) * Math.sqrt(Math.max(0, k)));
			g.fill(cx - w + jitter, cy + y, cx + w + jitter, cy + y + 1, INK);
		}
		for (int y = -hh; y <= hh; y++) {
			double k = 1 - (y / (double) hh) * (y / (double) hh);
			int w = (int) Math.round(hw * Math.sqrt(Math.max(0, k)));
			g.fill(cx - w + jitter, cy + y, cx + w + jitter, cy + y + 1, 0xFFEDE6F2);
		}
		if (hh >= 3) {
			int ir = Math.min(hh, 7);
			int iris = seen ? 0xFFE0203C : 0xFF5A3C8C;
			for (int y = -ir; y <= ir; y++) {
				int w = (int) Math.round(Math.sqrt(ir * ir - y * y));
				g.fill(cx - w + jitter, cy + y, cx + w + jitter, cy + y + 1, iris);
			}
			g.fill(cx - 2 + jitter, cy - 2, cx + 2 + jitter, cy + 2, INK);
			g.fill(cx + 2 + jitter, cy - 4, cx + 4 + jitter, cy - 2, 0xFFFFFFFF);
		}
		String t = seen ? "みられてる…！" : "みつかりそう " + ChameleonClient.meter + "%";
		Draw.centered(g, font, t, cx, cy + 14, seen ? 0xFFFF7088 : 0xFFCFC6E0, 1f);
	}

	private static void drawHelp(GuiGraphicsExtractor g, Font font, int H, boolean seek) {
		String poseName = ChameleonClient.POSE_NAMES[Math.max(0, Math.min(3, ChameleonClient.pose))];
		String[] lines = seek
			? new String[] {"うごかないで やりすごそう", "マウス：見まわす（首がうごく）", "C：ポーズ「" + poseName + "」→かえると目立つ"}
			: new String[] {"G：お絵かき画面", "V：見ている所の色をひろう", "C：ポーズ「" + poseName + "」"};
		if (seek && ChameleonClient.meter < 0) lines = new String[] {"みつかった…　自由に見てまわれる"};
		int w = 0;
		for (String l : lines) w = Math.max(w, font.width(l));
		int y0 = H - 14 - lines.length * 11;
		g.fill(4, y0 - 4, 4 + w + 12, H - 8, 0xB0140E1E);
		g.fill(4, y0 - 4, 6, H - 8, seek ? RED : YELLOW);
		for (int i = 0; i < lines.length; i++) g.text(font, lines[i], 10, y0 + i * 11, CREAM, true);
	}

	private static void drawSpoitToast(GuiGraphicsExtractor g, Font font, int W, int H, long now) {
		long age = now - ChameleonClient.spoitAtMs;
		if (ChameleonClient.spoitAtMs == 0 || age > 1600) return;
		float in = Pop.easeOutBack(age / 220f);
		float alpha = age > 1300 ? (1600 - age) / 300f : 1f;
		int a = (int) (alpha * 255) << 24;
		String s = "スポイト！ " + ChameleonClient.spoitName;
		int w = font.width(s) + 30;
		int cx = W / 2, y = (int) (H - 100 - 12 * in);
		g.fill(cx - w / 2, y, cx + w / 2, y + 18, (a & 0xFF000000) | 0x0E0A14);
		g.fill(cx - w / 2 + 3, y + 3, cx - w / 2 + 15, y + 15, (a & 0xFF000000) | (ChameleonClient.spoitColor & 0xFFFFFF));
		g.text(font, s, cx - w / 2 + 20, y + 5, (a & 0xFF000000) | 0x3FE0C5, false);
	}

	private static void drawMissToast(GuiGraphicsExtractor g, Font font, int W, int H, long now) {
		long age = now - ChameleonClient.missAtMs;
		if (ChameleonClient.missAtMs == 0 || age > 1400) return;
		float t = age / 1400f;
		float sc = 1.6f * Pop.easeOutBack(age / 200f);
		int alpha = (int) (255 * Math.min(1, (1 - t) * 3));
		if (alpha <= 4) return;
		int y = (int) (H / 2f + 20 - 30 * Pop.easeOutCubic(t));
		Pop.tilted(g, font, "みおとされた！ +1", W / 2f, y, sc, -4f, (alpha << 24) | 0x3FE0C5, (alpha << 24) | 0x0E0A14);
		Draw.centered(g, font, "（ぜんぶで " + ChameleonClient.missCount + " 回）", W / 2f, y + 14, (alpha << 24) | 0xFFF4E0, 1f);
	}

	// ---------- みーつけた ----------

	private static void drawJumpscare(GuiGraphicsExtractor g, Font font, int W, int H, long now) {
		long age = now - ChameleonClient.foundAtMs;
		if (ChameleonClient.foundAtMs == 0 || age > 1500) return;
		if (age < 110) {
			g.fill(0, 0, W, H, 0xFF000000);
			return;
		}
		float t = (age - 110) / 1390f;
		int alpha = age > 1150 ? (int) (255 * (1500 - age) / 350f) : 255;
		alpha = Math.max(0, Math.min(255, alpha));
		g.fill(0, 0, W, H, (Math.min(alpha, 0xE0) << 24));
		int sx = (int) (Math.sin(now / 17.0) * 6 * (1 - t)), sy = (int) (Math.cos(now / 23.0) * 6 * (1 - t));
		float zoom = 1.0f + 0.5f * Pop.easeOutCubic(t);
		Art.Tex tex = Art.get("novel/heroine_ghost");
		if (tex != null && alpha > 200) {
			int ih = (int) (H * 1.7f * zoom), iw = ih * tex.w() / Math.max(1, tex.h());
			Draw.image(g, tex, W / 2 - iw / 2 + sx, (int) (H * 0.5f - ih * 0.24f) + sy, iw, ih);
		} else if (alpha > 40) {
			drawGhostFace(g, W / 2 + sx, H / 2 + sy, (int) (H * 0.42f * zoom), alpha);
		}
		// 赤い明滅
		if ((age / 70) % 2 == 0) g.fill(0, 0, W, H, (Math.min(alpha, 0x60) << 24) | 0xC00010);
		Pop.tilted(g, font, "みーつけた", W / 2f + sx * 2, H * 0.78f + sy, 3.2f + (float) Math.sin(now / 50.0) * 0.15f, (float) Math.sin(now / 60.0) * 5f,
			(alpha << 24) | 0xFF2040, (alpha << 24) | 0x100008);
	}

	/** 絵が無いときの顔（青白い顔・黒い目・裂けた口）。 */
	private static void drawGhostFace(GuiGraphicsExtractor g, int cx, int cy, int r, int alpha) {
		int a = alpha << 24;
		for (int y = -r; y <= r; y++) {
			double k = 1 - (y / (double) r) * (y / (double) r);
			int w = (int) (r * 0.78 * Math.sqrt(Math.max(0, k)));
			g.fill(cx - w, cy + y, cx + w, cy + y + 1, a | 0xD8DCE8);
		}
		// 髪
		for (int y = -r; y <= r / 3; y++) {
			double k = 1 - (y / (double) r) * (y / (double) r);
			int w = (int) (r * 0.82 * Math.sqrt(Math.max(0, k)));
			int inner = y < -r / 2 ? 0 : (int) (r * 0.5 * Math.sqrt(Math.max(0, 1 - Math.pow((y + r / 2.0) / (r * 0.85), 2))));
			g.fill(cx - w, cy + y, cx - inner, cy + y + 1, a | 0x0A0810);
			g.fill(cx + inner, cy + y, cx + w, cy + y + 1, a | 0x0A0810);
		}
		int ew = r / 5, eh = r / 7, ey = cy - r / 8;
		for (int s = -1; s <= 1; s += 2) {
			int ex = cx + s * r / 4;
			for (int y = -eh; y <= eh; y++) {
				int w = (int) (ew * Math.sqrt(Math.max(0, 1 - (y / (double) eh) * (y / (double) eh))));
				g.fill(ex - w, ey + y, ex + w, ey + y + 1, a | 0x050307);
			}
			g.fill(ex - 2, ey - 2, ex + 2, ey + 2, a | 0xFF1030);
		}
		int mw = r / 3, my = cy + r / 3;
		for (int y = 0; y < r / 4; y++) {
			int w = (int) (mw * Math.sqrt(Math.max(0, 1 - Math.pow((y - r / 8.0) / (r / 8.0), 2))));
			g.fill(cx - w, my + y, cx + w, my + y + 1, a | 0x120008);
		}
	}

	// ---------- 結果発表 ----------

	private static void drawBoard(GuiGraphicsExtractor g, Font font, int W, int H, long now) {
		long age = now - ChameleonClient.phaseStartMs;
		float fade = Math.min(1f, age / 300f);
		g.fill(0, 0, W, H, ((int) (0xD8 * fade) << 24) | 0x120B1E);
		// 流れる光のしま
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(W / 2f, H / 2f);
		pose.rotate((float) Math.toRadians(-20));
		int diag = W + H;
		float shift = (now % 3000) / 3000f * 40f;
		for (int i = -diag / 40 - 1; i <= diag / 40 + 1; i++) {
			int x = (int) (i * 40 + shift);
			g.fill(x, -diag, x + 14, diag, 0x10FFFFFF);
		}
		pose.popMatrix();

		// 題の帯
		float in = Pop.easeOutBack(age / 350f);
		int bandY = 12;
		g.fill(0, bandY, (int) (W * Math.min(1f, age / 250f)), bandY + 30, PINK);
		g.fill(0, bandY + 30, (int) (W * Math.min(1f, age / 250f)), bandY + 32, INK);
		Pop.tilted(g, font, "けっか はっぴょう！", W / 2f, bandY + 15, 2.2f * in, -2f, CREAM, INK);
		Draw.centered(g, font, "みおとされた回数ランキング", W / 2f, bandY + 36, YELLOW, 1f);

		String[] rows = ChameleonClient.board.isEmpty() ? new String[0] : ChameleonClient.board.split("\n");
		int pw = Math.min(380, W - 30);
		int px = W / 2 - pw / 2;
		int top = bandY + 50;
		int rowH = rows.length == 0 ? 18 : Math.max(11, Math.min(20, (H - top - 22) / (rows.length + 1)));
		// 見出し
		g.fill(px, top, px + pw, top + rowH, 0xFF2B2040);
		int cRank = px + 6, cName = px + 46, cMiss = px + pw - 196, cRes = px + pw - 110;
		int ty = top + (rowH - 8) / 2;
		g.text(font, "じゅんい", cRank, ty, 0xFF9F94B8, false);
		g.text(font, "なまえ", cName, ty, 0xFF9F94B8, false);
		g.text(font, "みおとされた", cMiss, ty, 0xFF9F94B8, false);
		g.text(font, "けっか", cRes, ty, 0xFF9F94B8, false);
		for (int i = 0; i < rows.length; i++) {
			String[] f = rows[i].split("\t", -1);
			if (f.length < 4) continue;
			String name = f[0];
			int misses = parse(f[1]), order = parse(f[2]), leftSec = parse(f[3]);
			float rt = Pop.easeOutBack((age - 400 - i * 220) / 380f);
			if (age < 400 + i * 220) continue;
			int y = top + (i + 1) * rowH;
			int slide = (int) ((1 - rt) * (W - px));
			int bg = i % 2 == 0 ? 0xF0201830 : 0xF0281E3C;
			g.fill(px + slide, y, px + pw + slide, y + rowH - 1, bg);
			int rankCol = i == 0 ? 0xFFFFC83C : i == 1 ? 0xFFC8D0DC : i == 2 ? 0xFFD08A50 : 0xFF5A4C70;
			Pop.chip(g, cRank + slide, y + 1, cRank + 30 + slide, y + rowH - 2, rankCol, INK);
			String rank = (i + 1) + "位";
			g.text(font, rank, cRank + 15 - font.width(rank) / 2 + slide, y + (rowH - 8) / 2, i < 3 ? INK : CREAM, false);
			g.text(font, name, cName + slide, y + (rowH - 8) / 2, CREAM, true);
			String m = misses + " 回";
			g.text(font, m, cMiss + 34 - font.width(m) / 2 + slide, y + (rowH - 8) / 2, misses > 0 ? YELLOW : 0xFF9F94B8, true);
			if (order == 0) g.text(font, "にげきった！", cRes + slide, y + (rowH - 8) / 2, MINT, true);
			else g.text(font, order + "ばんめ（のこり" + leftSec + "秒）", cRes + slide, y + (rowH - 8) / 2, PINK, true);
		}
		Draw.centered(g, font, "※ みおとされた回数 ＝ 霊の視界に入ったのに 気づかれなかった回数", W / 2f, H - 14, 0xFF9F94B8, 0.75f);
	}

	private static int parse(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
