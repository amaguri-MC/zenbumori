package amaguri.zenbumori.race.client;

import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.race.RaceMath;
import amaguri.zenbumori.race.RaceTrack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/** レースゲーム風の HUD：順位・周回とタイム・アイテム枠（ルーレット）・ミニマップ・スピード・カウントダウン。 */
public final class RaceHud {
	private RaceHud() {}

	// サーバーから（race.hud）
	static String st = "none";
	static int lap = 1, rank = 1, count = 1, item = 0, roll = 0, me = 0, tries = 0;
	static long time = 0;
	static long hudAtMs = 0;
	static final List<float[]> dots = new ArrayList<>();
	// 演出
	static String bigText = null;
	static int bigColor = 0xFFFFFF;
	static long bigStartMs = 0;
	static int bigDurMs = 1000;
	static String lapText = null;
	static long lapStartMs = 0;
	static String finish = null;
	static long finishMs = 0;
	static int lastItem = 0;
	static long itemPopMs = 0;
	static int prevRoll = 0;
	static long flashMs = 0;
	/** 遊び方を閉じて送った。 */
	static boolean readySent = false;
	// 初めての時だけ出すヒント
	static final java.util.Set<String> shownHints = new java.util.HashSet<>();
	static String hintText = null;
	static long hintMs = 0;

	static final int[] KART_COLORS = {0xDE2834, 0x1E62E2, 0x24B054, 0xFAC81E, 0xFA7A18, 0x8C40DC, 0xF060AA, 0x18BED2, 0xFF3048};

	static void reset() {
		st = "none";
		flashMs = 0;
		bigText = null;
		lapText = null;
		finish = null;
		dots.clear();
	}

	static boolean active() {
		return "RACE".equals(ClientState.chapter) && !"none".equals(st);
	}

	static void onHud(String args) {
		for (String kv : args.split(";")) {
			int i = kv.indexOf('=');
			if (i < 0) continue;
			String k = kv.substring(0, i), v = kv.substring(i + 1);
			try {
				switch (k) {
					case "st" -> {
						if ("intro".equals(v) && !"intro".equals(st)) readySent = false;
						st = v;
						if ("count".equals(v)) KartControl.cutReset();
					}
					case "lap" -> lap = Integer.parseInt(v);
					case "rank" -> rank = Integer.parseInt(v);
					case "n" -> count = Integer.parseInt(v);
					case "t" -> time = Long.parseLong(v);
					case "item" -> item = Integer.parseInt(v);
					case "roll" -> roll = Integer.parseInt(v);
					case "me" -> me = Integer.parseInt(v);
					case "tries" -> tries = Integer.parseInt(v);
					case "mm" -> {
						dots.clear();
						if (!v.isEmpty()) for (String d : v.split("/")) {
							String[] p = d.split(":");
							if (p.length == 3) dots.add(new float[] {Float.parseFloat(p[0]), Float.parseFloat(p[1]), Integer.parseInt(p[2])});
						}
					}
					default -> {
					}
				}
			} catch (NumberFormatException ignored) {
			}
		}
		hudAtMs = System.currentTimeMillis();
		if (item != lastItem) {
			lastItem = item;
			if (item != 0) {
				itemPopMs = System.currentTimeMillis();
				hint("item", "アイテムを取った！ 右クリックで使おう（キノコ＝ダッシュ／バナナ＝後ろに置く／トゲボール＝前に投げる）");
			}
		}
		if ("race".equals(st) && time > 60) hint("drift", "カーブでは Space を押しっぱなしでドリフト！ 火花が 青→橙→紫 になったら離すとミニターボ");
		if ("race".equals(st) && time > 600) hint("box", "コースの「？」の箱を取るとアイテムがもらえる");
		if (prevRoll > 0 && roll == 0 && item != 0) Sfx.play(SoundEvents.NOTE_BLOCK_BIT, 1.5f);
		else if (roll > 0) Sfx.play(SoundEvents.NOTE_BLOCK_HAT, 1.2f + (roll % 8) * 0.05f);
		prevRoll = roll;
	}

	static void count(String s) {
		bigStartMs = System.currentTimeMillis();
		if ("GO".equals(s)) {
			bigText = "GO!";
			bigColor = 0x4CFF6A;
			bigDurMs = 1100;
			Sfx.play(SoundEvents.NOTE_BLOCK_BELL, 1.5f);
			Sfx.play(SoundEvents.FIREWORK_ROCKET_BLAST, 1.0f);
		} else {
			bigText = s;
			bigColor = 0xFFE040;
			bigDurMs = 950;
			Sfx.play(SoundEvents.NOTE_BLOCK_BELL, 0.75f);
		}
	}

	static void lap(String s) {
		lapStartMs = System.currentTimeMillis();
		lapText = "FINAL".equals(s) ? "FINAL LAP!" : "LAP " + s;
		Sfx.play(SoundEvents.NOTE_BLOCK_PLING, "FINAL".equals(s) ? 1.6f : 1.2f);
		if ("FINAL".equals(s)) Sfx.play(SoundEvents.NOTE_BLOCK_PLING, 2.0f);
	}

	static void finish(String s) {
		finishMs = System.currentTimeMillis();
		finish = s.startsWith("win") ? "FINISH!" : "LOSE…";
		if (s.startsWith("win")) Sfx.play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
		else Sfx.play(SoundEvents.NOTE_BLOCK_BASEDRUM, 0.5f);
	}

	/** 初めての時だけ短いヒント（同じものは 2 回出さない）。 */
	static void hint(String id, String text) {
		if (!shownHints.add(id)) return;
		hintText = text;
		hintMs = System.currentTimeMillis();
		Sfx.play(SoundEvents.NOTE_BLOCK_PLING, 1.8f);
	}

	// ---------- 描画 ----------

	static void draw(GuiGraphicsExtractor g) {
		if (!active()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		Font font = mc.font;
		int w = g.guiWidth(), h = g.guiHeight();
		long now = System.currentTimeMillis();
		if (KartControl.cutTarget != null) {
			drawCut(g, font, w, h, now);
			return;
		}
		if ("intro".equals(st)) {
			drawHowTo(g, font, w, h, now);
			return;
		}
		drawLapTime(g, font, w);
		drawRank(g, font, w);
		// 今の目的（常に 1 行）
		String goal = "目的：チビより先に " + RaceMath.LAPS + " 周してゴール！";
		int gw = font.width(goal);
		g.fill(w / 2 - gw / 2 - 6, 38, w / 2 + gw / 2 + 6, 50, 0x99000000);
		g.text(font, goal, w / 2 - gw / 2, 40, 0xFFFFE08A, false);
		if (hintText != null) {
			long age = now - hintMs;
			if (age > 5500) hintText = null;
			else {
				int a = age > 5000 ? (int) (255 * (5500 - age) / 500f) : 255;
				int tw = font.width(hintText);
				int y = 56;
				g.fill(w / 2 - tw / 2 - 8, y - 3, w / 2 + tw / 2 + 8, y + 11, (Math.min(a, 0xCC) << 24) | 0x10305A);
				g.fill(w / 2 - tw / 2 - 8, y - 3, w / 2 - tw / 2 - 6, y + 11, (a << 24) | 0x5AE0FF);
				g.text(font, hintText, w / 2 - tw / 2, y, (a << 24) | 0xFFFFFF, false);
			}
		}
		drawItem(g, font, now);
		drawMinimap(g, w, h);
		drawSpeed(g, font, h);
		// 操作説明
		String help = "W/S アクセル・ブレーキ　A/D ハンドル　Space ドリフト　右クリック アイテム";
		int hw = font.width(help);
		g.fill(w / 2 - hw / 2 - 6, h - 14, w / 2 + hw / 2 + 6, h - 2, 0x88000000);
		g.text(font, help, w / 2 - hw / 2, h - 12, 0xFFD8DCE8, false);
		// カウントダウン
		if (bigText != null) {
			long age = now - bigStartMs;
			if (age > bigDurMs) bigText = null;
			else {
				float pop = Mth.clamp(age / 140f, 0f, 1f);
				float sc = 9f * (1.35f - 0.35f * easeOut(pop));
				int a = age > bigDurMs - 250 ? (int) (255 * (bigDurMs - age) / 250f) : 255;
				outlined(g, font, bigText, w / 2f, h / 2f - 30 - font.lineHeight * sc / 2, sc, (a << 24) | bigColor, (a << 24) | 0x1A1020);
			}
		}
		if ("count".equals(st) && bigText == null) {
			centeredBand(g, font, w, h / 2 - 60, "チビ を追いかけろ！", 0xFFFFFFFF, 2f);
			if (tries > 0) centeredBand(g, font, w, h / 2 - 34, "挑戦 " + (tries + 1) + " 回目（チビ 少しおそくなった）", 0xFFB8D0FF, 1.2f);
		}
		// 周回の知らせ
		if (lapText != null) {
			long age = now - lapStartMs;
			if (age > 1800) lapText = null;
			else {
				float x = w / 2f + (age < 250 ? (1 - easeOut(age / 250f)) * w * 0.6f : age > 1500 ? -easeIn((age - 1500) / 300f) * w * 0.6f : 0);
				outlined(g, font, lapText, x, h * 0.3f, 3.5f, lapText.startsWith("FINAL") ? 0xFFFF5A5A : 0xFFFFFFFF, 0xFF141020);
			}
		}
		if (finish != null && ("win".equals(st) || "lose".equals(st))) {
			long age = now - finishMs;
			float sc = 6f * (0.6f + 0.4f * easeOut(Mth.clamp(age / 300f, 0f, 1f)));
			int col = finish.startsWith("FINISH") ? 0xFFFFD23C : 0xFF8EA8FF;
			outlined(g, font, finish, w / 2f, h * 0.36f, sc, col, 0xFF141020);
		}
	}

	private static void drawLapTime(GuiGraphicsExtractor g, Font font, int w) {
		int cx = w / 2;
		// 斜めのパネル
		for (int i = 0; i < 30; i++) {
			int sk = (30 - i) / 3;
			g.fill(cx - 78 - sk, 4 + i, cx + 78 + sk, 5 + i, 0xAA0E1220);
		}
		g.fill(cx - 88, 33, cx + 88, 35, 0xFFFFC83C);
		Draw.text(g, font, "LAP", cx - 70, 10, 0xFFFFC83C, 1.2f);
		Draw.text(g, font, lap + "/" + RaceMath.LAPS, cx - 46, 7, 0xFFFFFFFF, 2.2f);
		String t = RaceMath.time(time + (("race".equals(st)) ? (System.currentTimeMillis() - hudAtMs) / 50 : 0));
		Draw.text(g, font, t, cx + 76 - font.width(t) * 1.6f, 10, 0xFFFFFFFF, 1.6f);
	}

	private static void drawRank(GuiGraphicsExtractor g, Font font, int w) {
		String num = String.valueOf(rank);
		String suf = RaceMath.rankName(rank).substring(num.length());
		int col = rank == 1 ? 0xFFFFD23C : rank == 2 ? 0xFFD8E0EC : rank == 3 ? 0xFFE09858 : 0xFF9AB4FF;
		float sc = 5f;
		float nw = font.width(num) * sc;
		float x = w - 18 - nw - font.width(suf) * 2.2f;
		outlinedLeft(g, font, num, x, 8, sc, col, 0xFF141020);
		outlinedLeft(g, font, suf, x + nw + 1, 8 + font.lineHeight * (sc - 2.2f) - 2, 2.2f, col, 0xFF141020);
		String of = "/ " + count;
		Draw.text(g, font, of, w - 14 - font.width(of) * 1.2f, 8 + font.lineHeight * sc + 2, 0xFFE0E4F0, 1.2f);
	}

	private static void drawItem(GuiGraphicsExtractor g, Font font, long now) {
		int x = 10, y = 10, s = 44;
		// 二重の枠
		g.fill(x - 3, y - 3, x + s + 3, y + s + 3, 0xFFFFFFFF);
		g.fill(x - 1, y - 1, x + s + 1, y + s + 1, 0xFF2A3350);
		for (int i = 0; i < s; i++) g.fill(x, y + i, x + s, y + i + 1, lerpColor(0xFF3C4C7A, 0xFF1A2038, i / (float) s));
		int show = item;
		if (roll > 0) {
			int k = (int) ((now / 70) % 3);
			show = k + 1;
		}
		if (show != 0) {
			float pop = roll > 0 ? 1f : easeOut(Mth.clamp((now - itemPopMs) / 200f, 0f, 1f));
			int px = 2;
			int sz = 16 * px;
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(x + s / 2f, y + s / 2f);
			pose.scale(0.6f + 0.4f * pop, 0.6f + 0.4f * pop);
			Icons.draw(g, show, -sz / 2, -sz / 2, px);
			pose.popMatrix();
		}
		if (item != 0 && roll == 0) Draw.text(g, font, "右クリック", x, y + s + 6, 0xFFFFFFFF, 0.9f);
	}

	private static void drawMinimap(GuiGraphicsExtractor g, int w, int h) {
		RaceTrack tr = RaceTrack.get();
		int size = 96;
		int x0 = w - size - 10, y0 = h - size - 22;
		g.fill(x0 - 2, y0 - 2, x0 + size + 2, y0 + size + 2, 0x66FFFFFF);
		g.fill(x0, y0, x0 + size, y0 + size, 0xAA0C1020);
		double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (int i = 0; i < tr.size(); i++) {
			minX = Math.min(minX, tr.xs[i]);
			maxX = Math.max(maxX, tr.xs[i]);
			minZ = Math.min(minZ, tr.zs[i]);
			maxZ = Math.max(maxZ, tr.zs[i]);
		}
		double span = Math.max(maxX - minX, maxZ - minZ);
		if (span < 1) return;
		double sc = (size - 12) / span;
		double ox = x0 + size / 2.0 - (minX + maxX) / 2 * sc, oz = y0 + size / 2.0 - (minZ + maxZ) / 2 * sc;
		for (int i = 0; i < tr.size(); i++) {
			int px = (int) (ox + tr.xs[i] * sc), pz = (int) (oz + tr.zs[i] * sc);
			g.fill(px - 2, pz - 2, px + 2, pz + 2, 0xFF5A6478);
		}
		for (int i = 0; i < tr.size(); i++) {
			int px = (int) (ox + tr.xs[i] * sc), pz = (int) (oz + tr.zs[i] * sc);
			g.fill(px - 1, pz - 1, px + 1, pz + 1, 0xFFC8D0E0);
		}
		// スタートライン
		int sx = (int) (ox + tr.xs[0] * sc), sz = (int) (oz + tr.zs[0] * sc);
		g.fill(sx - 3, sz - 1, sx + 3, sz + 1, 0xFFFFFFFF);
		long now = System.currentTimeMillis();
		for (float[] d : dots) {
			int c = (int) d[2];
			int px = (int) (ox + d[0] * sc), pz = (int) (oz + d[1] * sc);
			boolean chibi = c == 8, mine = c == me;
			int r = mine ? 4 : 3;
			if (chibi && (now / 250) % 2 == 0) r = 4;
			g.fill(px - r - 1, pz - r - 1, px + r + 1, pz + r + 1, mine ? 0xFFFFFFFF : 0xFF101018);
			g.fill(px - r, pz - r, px + r, pz + r, 0xFF000000 | (chibi ? 0xFF2030 : KART_COLORS[c % 8]));
		}
	}

	private static void drawSpeed(GuiGraphicsExtractor g, Font font, int h) {
		double kmh = KartControl.speed * 5.0;
		int x = 12, y = h - 66;
		// ゲージ（斜めの棒）
		int bars = 16;
		int lit = (int) Math.round(Mth.clamp(kmh / 160.0, 0, 1) * bars);
		for (int i = 0; i < bars; i++) {
			int bh = 4 + i;
			int col = i < lit ? (i > 12 ? 0xFFFF4A3C : i > 9 ? 0xFFFFC83C : 0xFF5AE0FF) : 0x55FFFFFF;
			g.fill(x + i * 6, y + 20 - bh, x + i * 6 + 4, y + 20, col);
		}
		String v = String.valueOf((int) Math.round(kmh));
		outlinedLeft(g, font, v, x, y + 24, 2.6f, 0xFFFFFFFF, 0xFF141020);
		Draw.text(g, font, "km/h", x + font.width(v) * 2.6f + 4, y + 34, 0xFFC8D0E0, 1f);
		int lv = KartControl.driftLevel;
		if (lv > 0) {
			String name = lv == 1 ? "MINI TURBO" : lv == 2 ? "SUPER TURBO" : "ULTRA TURBO";
			int col = lv == 1 ? 0xFF3FA9FF : lv == 2 ? 0xFFFF8A1E : 0xFFC24BFF;
			Draw.text(g, font, name, x + 100, y + 8, col, 1.1f);
		}
	}

	/** 遊び方（初回は全文で Space を押すまで。やり直しは 1 行だけ）。 */
	private static void drawHowTo(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		if (tries > 0) {
			centeredBand(g, font, w, h / 2 - 20, "もう一度！ ドリフトのミニターボとアイテムでチビを抜け！", 0xFFFFFFFF, 1.5f);
			return;
		}
		String[] lines = {
			"§e目的§r：逃げる チビ より先に " + RaceMath.LAPS + " 周してゴールしよう！",
			"§bW§r アクセル　§bS§r ブレーキ・バック　§bA / D§r ハンドル",
			"§bSpace§r 押しっぱなしでドリフト → 火花が 青→橙→紫 で離すとミニターボ",
			"§b？の箱§r を取るとアイテム：キノコ（ダッシュ）・バナナ（後ろに置く）・トゲボール（前に投げる）",
			"§b右クリック§r でアイテムを使う　当たるとスピンするので注意",
			"§a勝ち§r：だれか 1 人でもチビより先にゴール　§c負け§r：チビが先にゴール → もう一度",
			"§dコツ§r：カーブはドリフト、直線はミニターボとキノコでチビを抜け！",
		};
		int pw = 0;
		for (String l : lines) pw = Math.max(pw, font.width(l));
		pw += 40;
		int ph = 44 + lines.length * 14 + 24;
		g.fill(0, 0, w, h, 0x66000000);
		// 画面に収まるように縮める
		float sc = Math.min(1f, Math.min((w - 16) / (float) (pw + 4), (h - 16) / (float) (ph + 4)));
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(w / 2f, h / 2f);
		pose.scale(sc, sc);
		pose.translate(-w / 2f, -h / 2f);
		int x0 = w / 2 - pw / 2, y0 = h / 2 - ph / 2;
		g.fill(x0 - 2, y0 - 2, x0 + pw + 2, y0 + ph + 2, 0xFFFFC83C);
		for (int i = 0; i < ph; i++) g.fill(x0, y0 + i, x0 + pw, y0 + i + 1, lerpColor(0xF0202A48, 0xF00C1020, i / (float) ph));
		outlined(g, font, "遊び方", w / 2f, y0 + 10, 2f, 0xFFFFD23C, 0xFF141020);
		for (int i = 0; i < lines.length; i++) g.text(font, lines[i], x0 + 20, y0 + 40 + i * 14, 0xFFE8ECF6, false);
		String foot = readySent ? "ほかの人を待っています…" : "Space で はじめる";
		int a = readySent ? 0xFFB0B8C8 : ((now / 400) % 2 == 0 ? 0xFFFFFFFF : 0xFFFFD23C);
		Draw.centered(g, font, foot, w / 2f, y0 + ph - 18, a, 1.2f);
		pose.popMatrix();
	}

	/** 演出中：映画の黒帯・白い光・FINISH の残り。 */
	private static void drawCut(GuiGraphicsExtractor g, Font font, int w, int h, long now) {
		float in = Mth.clamp((now - KartControl.cutStartMs) / 600f, 0f, 1f);
		int bar = (int) (h * 0.12f * easeOut(in));
		g.fill(0, 0, w, bar, 0xFF000000);
		g.fill(0, h - bar, w, h, 0xFF000000);
		float gk = KartControl.growK();
		if (gk > 0 && gk < 1) {
			// 光のにじみ（巨大化の間ずっと薄く）
			int a = (int) (40 + 40 * Math.sin(now / 90.0));
			g.fill(0, bar, w, h - bar, (a << 24) | 0xFFF4D0);
		}
		if (flashMs > 0) {
			long age = now - flashMs;
			if (age < 900) {
				int a = (int) (255 * (1 - age / 900f));
				g.fill(0, 0, w, h, (a << 24) | 0xFFFFFF);
			}
		}
		if (gk >= 1) outlined(g, font, "キョダイマックス！", w / 2f, h * 0.7f, 3f, 0xFFFF4060, 0xFF141020);
	}

	// ---------- 小道具 ----------

	static float easeOut(float t) {
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	static float easeIn(float t) {
		return t * t;
	}

	static int lerpColor(int a, int b, float t) {
		int r = 0;
		for (int s = 0; s < 32; s += 8) {
			int ca = (a >>> s) & 0xFF, cb = (b >>> s) & 0xFF;
			r |= ((int) (ca + (cb - ca) * t) & 0xFF) << s;
		}
		return r;
	}

	/** 縁取りした大きな文字（中央そろえ）。 */
	static void outlined(GuiGraphicsExtractor g, Font font, String s, float cx, float y, float sc, int col, int edge) {
		outlinedLeft(g, font, s, cx - font.width(s) * sc / 2f, y, sc, col, edge);
	}

	static void outlinedLeft(GuiGraphicsExtractor g, Font font, String s, float x, float y, float sc, int col, int edge) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(sc, sc);
		float o = Math.max(0.5f, 1.2f / sc * 2);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				if (dx == 0 && dy == 0) continue;
				pose.pushMatrix();
				pose.translate(dx * o, dy * o);
				g.text(font, s, 0, 0, edge, false);
				pose.popMatrix();
			}
		}
		g.text(font, s, 0, 0, col, false);
		pose.popMatrix();
	}

	static void centeredBand(GuiGraphicsExtractor g, Font font, int w, int y, String s, int col, float sc) {
		int bh = (int) (font.lineHeight * sc) + 8;
		g.fill(0, y - 4, w, y - 4 + bh, 0x88000000);
		Draw.centered(g, font, s, w / 2f, y, col, sc);
	}
}
