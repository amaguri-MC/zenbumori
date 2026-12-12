package amaguri.zenbumori.ikusei.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.GameView;
import amaguri.zenbumori.client.game.In;
import amaguri.zenbumori.ikusei.IkuseiRules;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** "ikusei" の見た目：卵型の携帯ゲーム機の液晶 ＋ 料理の音ゲー（画面いっぱい）。sim は読むだけ。 */
public final class IkuseiView implements GameView {
	private static final String[] LABELS = {"ごはん", "あそぶ", "おふろ", "ねる", "ようす", "なでる", "おしらせ", "ヒント"};
	private static final int[] PET_BASE = {5, 7, 9, 11, 13};
	private static final int[] LANE_COL = {0xFFE8505B, 0xFF4FA3F0, 0xFF58C878, 0xFFF5C04A};
	private static final int[] LANE_DARK = {0xFF8A2A34, 0xFF24578C, 0xFF2C7044, 0xFF9A7418};

	private final IkuseiSim sim;
	private int seenSfx;
	private int lastRt = Integer.MIN_VALUE;
	private boolean cookPrev;
	private int leaveT;

	public IkuseiView(GameSim sim) {
		this.sim = (IkuseiSim) sim;
		this.seenSfx = this.sim.sfxSeq;
	}

	private boolean cooking() {
		return sim.mode == IkuseiSim.M_RHYTHM || sim.mode == IkuseiSim.M_RESULT;
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		renderGame(g, font, w, h, partial);
		if (sim.gate.open) {
			amaguri.zenbumori.farm.client.HelpCard.render(g, font, w, h, amaguri.zenbumori.farm.client.HelpPages.of("ikusei", null), sim.gate.shortMode, sim.gate.t);
		} else {
			amaguri.zenbumori.farm.client.HelpCard.objective(g, font, w, 2, objective());
		}
	}

	private String objective() {
		return switch (sim.mode) {
			case IkuseiSim.M_RHYTHM, IkuseiSim.M_RESULT -> "もくてき：← ↓ ↑ → を、おんぷが ラインに かさなる ときに おそう";
			case IkuseiSim.M_MEAL -> "もくてき：← → で りょうりを えらんで Z で つくろう";
			case IkuseiSim.M_PLAY -> "もくてき：ペットが ちらっと みた ほうを ← → で えらぼう";
			case IkuseiSim.M_BATH -> "もくてき：← → を こうごに おして ごしごし あらおう";
			case IkuseiSim.M_SLEEP -> "もくてき：ねむって げんきを とりもどそう（X で おきる）";
			case IkuseiSim.M_REVEAL, IkuseiSim.M_TALK, IkuseiSim.M_FINAL -> "もくてき：" + sim.name + " の さいごの すがたを みとどけよう";
			default -> "もくてき：" + sim.name + " を そだてて きずなを ふかめよう（ごはん で しんか）";
		};
	}

	private void renderGame(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		if (cooking()) {
			if (sim.mode == IkuseiSim.M_RHYTHM && sim.modeT < 7) {
				renderLcd(g, font, w, h);
				g.fill(0, 0, w, h, ((int) (255 * sim.modeT / 7f) << 24));
			} else {
				renderCook(g, font, w, h, partial);
				if (sim.mode == IkuseiSim.M_RHYTHM && sim.modeT < 14) g.fill(0, 0, w, h, ((int) (255 * (14 - sim.modeT) / 7f) << 24));
			}
			return;
		}
		renderLcd(g, font, w, h);
		if (leaveT > 0) g.fill(0, 0, w, h, ((int) (255 * leaveT / 8f) << 24));
	}

	// ===================== 液晶 =====================

	private int petIndex(int visStage) {
		return PET_BASE[Math.max(0, Math.min(4, visStage))] + (sim.t / 10) % 2;
	}

	private void renderLcd(GuiGraphicsExtractor g, Font font, int w, int h) {
		int t = sim.t;
		Lcd.background(g, w, h, t);
		Lcd.help(g, font, w, h, "そうさ", new String[] {"A / ←  ひだり・えらぶ", "D / →  みぎ・えらぶ", "Z  けってい", "X  もどる", "", "なまえ  " + sim.name, "きずな  " + sim.bond()});
		Lcd l = Lcd.of(w, h);
		l.body(g);
		boolean sleeping = sim.mode == IkuseiSim.M_SLEEP;
		// アイコン帯
		for (int i = 0; i < IkuseiSim.MENU_ITEMS; i++) {
			int ix = 1 + (i % 4) * 10;
			int iy = i < 4 ? 0 : Lcd.TOP + Lcd.MAT_ROWS;
			boolean selected = sim.mode == IkuseiSim.M_MENU && sim.sel == i;
			if (selected) {
				l.rect(g, ix - 1, iy, 10, 8, Lcd.DARK);
				l.small(g, i, ix, iy, true);
			} else {
				l.small(g, i, ix, iy, false);
				if (i == 6 && sim.needs() && (t / 10) % 2 == 0) {
					l.rect(g, ix - 1, iy, 10, 1, Lcd.DARK);
					l.rect(g, ix - 1, iy + 7, 10, 1, Lcd.DARK);
				}
			}
		}
		int visStage = sim.stage;
		switch (sim.mode) {
			case IkuseiSim.M_START -> {
				float k = Math.min(1f, sim.modeT / 40f);
				l.spriteShadow(g, petIndex(0), 4, Lcd.TOP + 1 + Math.round((1 - k) * 8), false);
				if (sim.modeT > 20) l.textCentered(g, font, sim.name, Lcd.TOP + 30, Lcd.DARK, 0.9f);
			}
			case IkuseiSim.M_MENU -> {
				pet(l, g);
				l.textCentered(g, font, LABELS[sim.sel], Lcd.TOP + 31, Lcd.DARK, 0.85f);
			}
			case IkuseiSim.M_MSG -> {
				pet(l, g);
				message(l, g, font);
			}
			case IkuseiSim.M_MEAL -> meal(l, g, font);
			case IkuseiSim.M_PLAY -> play(l, g, font);
			case IkuseiSim.M_BATH -> bath(l, g, font);
			case IkuseiSim.M_SLEEP -> {
				l.spriteShadow(g, PET_BASE[visStage], 4, Lcd.TOP + 1, false);
				l.mat(g, 0, 0, Lcd.COLS, Lcd.MAT_ROWS, 0x70202818);
				l.small(g, 13, 27, Lcd.TOP + 3 + (t / 14) % 3, false);
				l.small(g, 13, 32, Lcd.TOP + 9 - (t / 14) % 3, false);
				l.textCentered(g, font, "ぐっすり…", Lcd.TOP + 31, Lcd.DARK, 0.85f);
			}
			case IkuseiSim.M_STATUS -> status(l, g, font);
			case IkuseiSim.M_REVEAL -> reveal(l, g, font);
			case IkuseiSim.M_TALK -> talk(l, g, font);
			case IkuseiSim.M_FINAL -> finalScene(l, g, font);
			default -> {
			}
		}
		// 進化のフラッシュ
		if (sim.evoFlash > 0 && sim.mode != IkuseiSim.M_FINAL) {
			int a = (sim.evoFlash / 3) % 2 == 0 ? 0xA0 : 0x30;
			l.mat(g, 0, 0, Lcd.COLS, Lcd.MAT_ROWS, (a << 24) | 0xFFFFFF);
		}
		l.glass(g);
		int in = sim.lastInput;
		l.buttons(g, new boolean[] {In.has(in, In.LEFT), In.has(in, In.OK), In.has(in, In.RIGHT)});
	}

	private void pet(Lcd l, GuiGraphicsExtractor g) {
		int dy = Lcd.TOP - 1 + (sim.petHop > 0 ? -2 : 0);
		int idx = petIndex(sim.stage);
		l.spriteShadow(g, idx, 4 + sim.petX, dy, sim.petDir < 0);
		// うんち
		int[][] pp = {{31, 24}, {1, 26}, {32, 17}, {2, 17}};
		for (int i = 0; i < sim.poops && i < 4; i++) l.small(g, 8 + (sim.t / 12 + i) % 2, pp[i][0], Lcd.TOP + pp[i][1], false);
		if (sim.petHop > 0 && sim.msgIcon == 1) {
			l.small(g, 10, 28, Lcd.TOP + 2 - sim.petHop / 4, false);
			l.small(g, 10, 4, Lcd.TOP + 4 - sim.petHop / 4, false);
		}
		if (sim.needs() && (sim.t / 10) % 2 == 0) l.small(g, 16, 31, Lcd.TOP, false);
	}

	private void message(Lcd l, GuiGraphicsExtractor g, Font font) {
		String[] lines = sim.msg.split("\n");
		int bh = 4 * lines.length + 4;
		int by = Lcd.TOP + Math.max(2, (Lcd.MAT_ROWS - bh) / 2 - 2);
		l.box(g, 1, by, 38, bh);
		for (int i = 0; i < lines.length; i++) l.text(g, font, lines[i], 3, by + 2 + i * 4, Lcd.DARK, 0.8f);
		if (sim.modeT > 14 && (sim.t / 8) % 2 == 0) l.small(g, 20 + 1, 31, by + bh - 4, false);
	}

	private void meal(Lcd l, GuiGraphicsExtractor g, Font font) {
		String title;
		int icon;
		if (sim.specialOnly()) {
			title = IkuseiRules.SPECIAL_DISH;
			icon = 4;
		} else {
			title = IkuseiRules.DISHES[sim.mealSel];
			icon = sim.mealSel;
		}
		int bob = (sim.t / 8) % 2;
		l.dishIcon(g, icon, 4, Lcd.TOP + 1 + bob, 2);
		if (sim.mealCount() > 1) {
			l.small(g, 20, 0, Lcd.TOP + 13, false);
			l.small(g, 21, 32, Lcd.TOP + 13, false);
		}
		l.textCentered(g, font, title, Lcd.TOP + 32, Lcd.DARK, 0.85f);
	}

	private void play(Lcd l, GuiGraphicsExtractor g, Font font) {
		int dxBase = 4;
		boolean reveal = sim.playPhase == 1;
		int shift = 0;
		boolean flip = false;
		if (reveal || sim.playGlance()) {
			shift = sim.playTruth == 0 ? -4 : 4;
			if (!reveal) shift = shift / 2;
			flip = sim.playTruth == 0;
		}
		l.spriteShadow(g, petIndex(sim.stage), dxBase + shift, Lcd.TOP + 2, flip);
		l.text(g, font, (sim.playRound + 1) + "/" + IkuseiSim.PLAY_ROUNDS, 1, Lcd.TOP, Lcd.DARK, 0.8f);
		l.small(g, 20, 1, Lcd.TOP + 26, false);
		l.small(g, 21, 31, Lcd.TOP + 26, false);
		if (!reveal) {
			l.textCentered(g, font, "どっちを むく？", Lcd.TOP + 31, Lcd.DARK, 0.85f);
		} else if (sim.playPick == sim.playTruth) {
			l.textCentered(g, font, "あたり！", Lcd.TOP + 31, Lcd.DARK, 0.85f);
			l.small(g, 12, 3, Lcd.TOP + 4, false);
			l.small(g, 12, 29, Lcd.TOP + 6, false);
		} else {
			l.textCentered(g, font, "はずれ…", Lcd.TOP + 31, Lcd.DARK, 0.85f);
			l.small(g, 15, 28, Lcd.TOP + 3, false);
		}
	}

	private void bath(Lcd l, GuiGraphicsExtractor g, Font font) {
		l.spriteShadow(g, petIndex(sim.stage), 4 + ((sim.bathCount % 2) == 0 ? 0 : 1), Lcd.TOP + 1, false);
		for (int i = 0; i < 5; i++) {
			int bx = 2 + ((i * 9 + sim.t / 4) % 34);
			int by = 4 + ((i * 7 + sim.t / 3) % 24);
			l.small(g, 19, bx, Lcd.TOP + by, false);
		}
		int[][] pp = {{31, 24}, {1, 26}, {32, 17}, {2, 17}};
		for (int i = 0; i < sim.poops && i < 4; i++) l.small(g, 8, pp[i][0], Lcd.TOP + pp[i][1], false);
		l.mat(g, 3, 32, 34, 3, Lcd.DARK);
		l.mat(g, 4, 33, 32, 1, Lcd.BG);
		l.mat(g, 4, 33, 32 * Math.min(sim.bathCount, sim.bathNeed) / Math.max(1, sim.bathNeed), 1, Lcd.DARK);
		l.text(g, font, "← → ごしごし", 6, Lcd.TOP + 28, Lcd.DARK, 0.8f);
	}

	private void status(Lcd l, GuiGraphicsExtractor g, Font font) {
		String stageName = sim.stage < 4 ? IkuseiRules.STAGE_NAME[sim.stage] : "";
		l.text(g, font, sim.name + " " + stageName, 1, Lcd.TOP + 0, Lcd.DARK, 0.8f);
		l.text(g, font, "ハラ", 1, Lcd.TOP + 5, Lcd.DARK, 0.8f);
		hearts(l, g, sim.hunger, 9, Lcd.TOP + 5);
		l.text(g, font, "ゴキゲン", 1, Lcd.TOP + 14, Lcd.DARK, 0.8f);
		hearts(l, g, sim.mood, 11, Lcd.TOP + 14);
		l.text(g, font, "きずな " + sim.bond(), 1, Lcd.TOP + 23, Lcd.DARK, 0.8f);
		l.mat(g, 1, 29, 38, 4, Lcd.DARK);
		l.mat(g, 2, 30, 36, 2, Lcd.BG);
		l.mat(g, 2, 30, 36 * sim.bond() / 100, 2, Lcd.DARK);
		l.text(g, font, "あと " + IkuseiRules.minutesLeft(sim.prog, sim.bondT) + "ふんくらい", 1, Lcd.TOP + 33, Lcd.GHOST, 0.7f);
	}

	private void hearts(Lcd l, GuiGraphicsExtractor g, int v, int dx, int dy) {
		int n = IkuseiRules.hearts(v);
		for (int i = 0; i < IkuseiRules.HEARTS; i++) l.small(g, i < n ? 10 : 11, dx + i * 7 + (i == 0 ? 0 : 0), dy, false);
	}

	/** 大人の姿（少し動く・まばたき）。 */
	private void adult(Lcd l, GuiGraphicsExtractor g, int dy0) {
		int bob = (sim.t / 24) % 2;
		int dy = Lcd.TOP - 1 + dy0 + bob;
		l.spriteShadow(g, PET_BASE[4] + (sim.t / 12) % 2, 4, dy, false);
		if (sim.t % 70 < 4) {
			// まばたき（目の所を肌色にして細い線を引く）
			l.rect(g, 4 + 11, dy + 9, 10, 4, Lcd.BG);
			l.rect(g, 4 + 12, dy + 11, 2, 1, Lcd.DARK);
			l.rect(g, 4 + 18, dy + 11, 2, 1, Lcd.DARK);
		}
	}

	/** 最終進化の光 → 大人の姿が現れる。 */
	private void reveal(Lcd l, GuiGraphicsExtractor g, Font font) {
		int m = sim.modeT;
		if (m < 26) {
			int idx = PET_BASE[3] + (sim.t / 3) % 2;
			l.sprite(g, idx, 4, Lcd.TOP + 1, false, false);
			int a = Math.min(255, m * 12);
			l.mat(g, 0, 0, Lcd.COLS, Lcd.MAT_ROWS, (a << 24) | 0xFFFFFF);
		} else {
			adult(l, g, 0);
			int a = Math.max(0, 255 - (m - 26) * 8);
			if (a > 0) l.mat(g, 0, 0, Lcd.COLS, Lcd.MAT_ROWS, (a << 24) | 0xFFFFFF);
			if (m > 40 && m % 8 < 4) {
				l.small(g, 12, 3, Lcd.TOP + 4, false);
				l.small(g, 12, 29, Lcd.TOP + 9, false);
			}
		}
	}

	/** 「なにか はなしたがって…」→ はなす？ ▶はい いいえ。 */
	private void talk(Lcd l, GuiGraphicsExtractor g, Font font) {
		adult(l, g, -2);
		int by = Lcd.TOP + 24;
		l.box(g, 0, by, 40, 12);
		if (sim.talkPhase == 0) {
			String full = "なにか はなしたがって\nいるみたいだ…";
			int n = Math.min(full.length(), sim.talkT / 2);
			String[] ln = full.substring(0, n).split("\n", -1);
			for (int i = 0; i < ln.length; i++) l.text(g, font, ln[i], 2, by + 2 + i * 4, Lcd.DARK, 0.8f);
		} else if (sim.talkPhase == 2) {
			l.text(g, font, "…じっと こちらを", 2, by + 2, Lcd.DARK, 0.8f);
			l.text(g, font, "みている", 2, by + 6, Lcd.DARK, 0.8f);
		} else {
			l.text(g, font, "はなす？", 2, by + 2, Lcd.DARK, 0.8f);
			int cx = sim.talkSel == 0 ? 3 : 20;
			l.rect(g, cx, by + 6, 1, 3, Lcd.DARK);
			l.rect(g, cx + 1, by + 7, 1, 1, Lcd.DARK);
			l.text(g, font, "はい", 6, by + 6, Lcd.DARK, 0.8f);
			l.text(g, font, "いいえ", 23, by + 6, Lcd.DARK, 0.8f);
		}
	}

	/** 液晶が光って、ひびが入って、割れる（2 秒）。 */
	private void finalScene(Lcd l, GuiGraphicsExtractor g, Font font) {
		int f = sim.finalT;
		int idx = PET_BASE[4] + (sim.t / 10) % 2;
		l.spriteShadow(g, idx, 4, Lcd.TOP - 1, false);
		// 光る（反転のちらつき）
		if (f < 20) {
			int a = f < 8 ? 0x50 : 0xA0;
			if ((f / 2) % 2 == 0) l.mat(g, 0, 0, Lcd.COLS, Lcd.MAT_ROWS, (a << 24) | 0xFFFFFF);
			else l.mat(g, 0, 0, Lcd.COLS, Lcd.MAT_ROWS, (0x50 << 24) | 0x2C3A24);
		}
		// ひび
		if (f >= 18) {
			int n = Math.min(60, (f - 18) * 3);
			int x = 20, y = 16;
			for (int i = 0; i < n; i++) {
				int dir = i % 4;
				int hsh = (i * 2654435761L % 7 > 3) ? 1 : 0;
				int len = 1 + (int) (i * 40503L % 3);
				for (int k = 0; k < len; k++) {
					l.mat(g, Math.max(0, Math.min(39, x)), Math.max(0, Math.min(35, y)), 1, 1, Lcd.DARK);
					x += (dir == 0 || dir == 3 ? 1 : -1) * (hsh == 1 ? 1 : 0);
					y += (dir < 2 ? -1 : 1) * (hsh == 1 ? 0 : 1) + (hsh == 1 ? 0 : 0);
				}
				if (i % 15 == 14) {
					x = 20;
					y = 16;
				}
			}
			for (int i = 0; i < Math.min(5, (f - 18)); i++) {
				int[] dxs = {-1, 1, 0, 0};
				int[] dys = {0, 0, -1, 1};
				int d = (i * 3) % 4;
				int cx = 20, cy = 16;
				for (int k = 0; k < 22; k++) {
					cx += dxs[(d + k / 6) % 4] + ((k + i) % 3 == 0 ? 1 : 0) * (i % 2 == 0 ? 1 : -1);
					cy += dys[(d + k / 6) % 4] + ((k + i) % 2);
					l.mat(g, Math.max(0, Math.min(39, cx)), Math.max(0, Math.min(35, cy)), 1, 1, Lcd.DARK);
				}
			}
		}
		// 割れる：窓がかけらになって落ちる
		if (f >= 34) {
			int p = f - 34;
			for (int by = 0; by < 6; by++) {
				for (int bx = 0; bx < 5; bx++) {
					int sd = (bx * 7 + by * 13) % 5 - 2;
					int ox = (bx - 2) * p + sd * p / 2;
					int oy = (by - 2) * p / 2 + p * p / 3;
					int x0 = Math.max(0, bx * 8 + ox), y0 = Math.max(0, by * 6 + oy);
					if (x0 >= 40 || y0 >= 36) continue;
					l.mat(g, x0, y0, Math.min(8, 40 - x0), Math.min(6, 36 - y0), Lcd.BG);
				}
			}
			int a = Math.min(255, p * 26);
			l.rect(g, 0, 0, Lcd.COLS, Lcd.ROWS, (a << 24) | 0xFFFFFF);
		}
	}

	// ===================== 料理の音ゲー（画面いっぱい） =====================

	private static void arrow(GuiGraphicsExtractor g, int cx, int cy, int r, int lane, int color) {
		// lane 0=← 1=↓ 2=↑ 3=→
		int len = r * 2;
		for (int a = 0; a <= len; a++) {
			int half = a < r ? a : Math.max(2, r / 2 - 1);
			if (a < r) half = Math.max(1, a * 85 / 100);
			switch (lane) {
				case 0 -> g.fill(cx - r + a, cy - half, cx - r + a + 1, cy + half + 1, color);
				case 3 -> g.fill(cx + r - a - 1, cy - half, cx + r - a, cy + half + 1, color);
				case 2 -> g.fill(cx - half, cy - r + a, cx + half + 1, cy - r + a + 1, color);
				default -> g.fill(cx - half, cy + r - a - 1, cx + half + 1, cy + r - a, color);
			}
		}
	}

	private static void fancyArrow(GuiGraphicsExtractor g, int cx, int cy, int r, int lane, int fill, int edge) {
		arrow(g, cx, cy, r + 2, lane, edge);
		arrow(g, cx, cy, r, lane, fill);
		int hl = 0x66FFFFFF;
		arrow(g, cx - (lane == 0 ? 0 : 1), cy - 1, Math.max(2, r - 5), lane, 0x00000000 | hl);
	}

	private static void star(GuiGraphicsExtractor g, int cx, int cy, int u, int fill, int edge) {
		String[] p = {"...#...", "..###..", "#######", ".#####.", "..###..", ".##.##.", ".#...#."};
		for (int y = 0; y < 7; y++) {
			for (int x = 0; x < 7; x++) {
				if (p[y].charAt(x) != '#') continue;
				int x0 = cx + (x - 3) * u, y0 = cy + (y - 3) * u;
				g.fill(x0 - 1, y0 - 1, x0 + u + 1, y0 + u + 1, edge);
			}
		}
		for (int y = 0; y < 7; y++) {
			for (int x = 0; x < 7; x++) {
				if (p[y].charAt(x) != '#') continue;
				int x0 = cx + (x - 3) * u, y0 = cy + (y - 3) * u;
				g.fill(x0, y0, x0 + u, y0 + u, fill);
			}
		}
	}

	private void renderCook(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		Charts.Chart ch = sim.chart;
		Charts.Notes nt = sim.notes;
		float rtf = sim.rt + (sim.mode == IkuseiSim.M_RHYTHM ? partial : 0f);
		int wallH = h * 55 / 100;
		g.fill(0, 0, w, wallH, 0xFFFFE9C4);
		for (int x = 0; x < w; x += 24) g.fill(x, 0, x + 1, wallH, 0x22B07A50);
		for (int y = 0; y < wallH; y += 24) g.fill(0, y, w, y + 1, 0x22B07A50);
		g.fill(0, wallH, w, h, 0xFFB9824E);
		for (int x = 0; x < w; x += 36) g.fill(x, wallH, x + 1, h, 0x44784828);
		g.fill(0, wallH, w, wallH + 4, 0xFF8A5A30);
		int beat = ch.tps() * 2;
		float ph = rtf < 0 ? 0.6f : (rtf % beat) / beat;
		int pulse = (int) ((1f - ph) * 0x30);
		g.fill(0, 0, w, h, (pulse << 24) | 0xFFFFFF);

		int laneW = Math.max(26, Math.min(h / 6, w / 11));
		int hw = laneW * 4, hx = (w - hw) / 2;
		int judgeY = (int) (h * 0.80f);
		float pxTick = judgeY / 50f;
		// ハイウェイ
		g.fill(hx - 5, 0, hx + hw + 5, h, 0xFFFFC857);
		g.fill(hx - 3, 0, hx + hw + 3, h, 0xEE241A30);
		for (int i = 0; i < 4; i++) {
			int x0 = hx + i * laneW;
			boolean on = sim.mode == IkuseiSim.M_RHYTHM && rtf - sim.laneHit[i] < 5 && rtf >= sim.laneHit[i];
			if (on) g.fill(x0, 0, x0 + laneW, h, (0x40 << 24) | (LANE_COL[i] & 0xFFFFFF));
			if (i > 0) g.fill(x0, 0, x0 + 1, h, 0x33FFFFFF);
		}
		int k0 = (int) Math.floor((rtf - 12) / beat);
		for (int k = Math.max(0, k0); k <= k0 + 60; k++) {
			int y = (int) (judgeY - (k * beat - rtf) * pxTick);
			if (y < 0) break;
			if (y < h) g.fill(hx, y, hx + hw, y + 1, 0x30FFFFFF);
		}
		// 判定線の受け皿
		int r = Math.max(8, laneW * 38 / 100);
		g.fill(hx, judgeY + r + 4, hx + hw, judgeY + r + 6, 0xFFFFC857);
		for (int i = 0; i < 4; i++) {
			int cx = hx + i * laneW + laneW / 2;
			boolean on = sim.mode == IkuseiSim.M_RHYTHM && rtf - sim.laneHit[i] < 4 && rtf >= sim.laneHit[i];
			arrow(g, cx, judgeY, r + 3, i, on ? 0xFFFFFFFF : 0xFF5A4C70);
			arrow(g, cx, judgeY, r, i, on ? LANE_COL[i] : 0xFF352C48);
		}
		// ノーツ
		if (nt != null && sim.mode == IkuseiSim.M_RHYTHM) {
			for (int i = nt.n - 1; i >= 0; i--) {
				if (sim.noteDone[i]) continue;
				float dt = nt.time[i] - rtf;
				if (dt > 52) continue;
				if (dt < -12) continue;
				int y = (int) (judgeY - dt * pxTick);
				int cx = hx + nt.lane[i] * laneW + laneW / 2;
				fancyArrow(g, cx, y, r, nt.lane[i], LANE_COL[nt.lane[i]], LANE_DARK[nt.lane[i]]);
			}
		}
		// 左：作っている料理
		int dsz = Math.min(96, hx - 12);
		int dishIdx = sim.dishIdx;
		if (dsz >= 48) {
			int sc = dsz >= 96 ? 2 : 1;
			int cx = hx / 2;
			float prog = sim.mode == IkuseiSim.M_RESULT || nt == null ? 1f : Math.max(0f, Math.min(1f, rtf / Math.max(1, nt.lastTime)));
			int vis = 8 + (int) (40 * prog);
			int dx = cx - 24 * sc, dy = wallH + 8 + (48 - vis) * sc;
			Draw.centered(g, font, "つくっているのは", cx, wallH - 38, 0xFF7A4A2A, 1f);
			Draw.centered(g, font, ch.title(), cx, wallH - 26, 0xFF5A3040, 1.2f);
			g.fill(cx - 24 * sc - 2, wallH + 6 + 48 * sc - 2, cx + 24 * sc + 2, wallH + 6 + 48 * sc, 0x33000000);
			Draw.region(g, Art.get("ikusei/dishes"), dx, dy, 48 * sc, vis * sc, dishIdx * 48, 48 - vis, 48, vis);
			if (sim.mode == IkuseiSim.M_RHYTHM && rtf > 0 && (sim.t / 6) % 2 == 0) {
				int sx = cx - 10 + (sim.t / 6) % 3 * 8;
				g.fill(sx, dy - 14, sx + 3, dy - 10, 0x66FFFFFF);
				g.fill(sx + 10, dy - 22, sx + 13, dy - 18, 0x44FFFFFF);
			}
		}
		// 右：てんすうメーター
		int mx = hx + hw + 18;
		int mh = (int) (h * 0.46f);
		int my = (int) (h * 0.18f);
		if (mx + 90 < w) {
			Draw.plain(g, font, "のできばえ", mx - 4, my - 14, 0xFF5A3040);
			Draw.box(g, mx, my, 16, mh, 0xFF2A2036, 0xFFFFC857);
			float ratio = nt == null || nt.n == 0 ? 0f : Math.min(1f, (sim.perfect + 0.6f * sim.good) / nt.n);
			int fh = (int) (mh * ratio);
			g.fill(mx, my + mh - fh, mx + 16, my + mh, 0xFFFF8FA8);
			int y50 = my + mh - mh * 50 / 100, y85 = my + mh - mh * 85 / 100;
			g.fill(mx - 3, y50, mx + 19, y50 + 1, 0xFFFFFFFF);
			g.fill(mx - 3, y85, mx + 19, y85 + 1, 0xFFFFFFFF);
			star(g, mx + 30, y50, 2, 0xFFFFD84A, 0xFF9A7418);
			star(g, mx + 30, y85, 2, 0xFFFFD84A, 0xFF9A7418);
			star(g, mx + 42, y85, 2, 0xFFFFD84A, 0xFF9A7418);
			Draw.text(g, font, "PERFECT " + sim.perfect, mx - 4, my + mh + 10, 0xFFE0A020, 1f);
			Draw.text(g, font, "GOOD " + sim.good, mx - 4, my + mh + 21, 0xFF58C878, 1f);
			Draw.text(g, font, "MISS " + sim.miss, mx - 4, my + mh + 32, 0xFFB0B0C0, 1f);
		}
		if (sim.mode == IkuseiSim.M_RHYTHM) {
			// カウントダウン・判定・コンボ
			if (rtf < 0) {
				int n = (int) Math.ceil(-rtf / 24f);
				Draw.centered(g, font, "" + Math.max(1, Math.min(3, n)), w / 2f, h * 0.30f, 0xFFFFFFFF, 6f);
			} else if (rtf < 16) {
				Draw.centered(g, font, "GO!", w / 2f, h * 0.30f, 0xFFFFD84A, 5f);
			}
			float age = rtf - sim.judgeAt;
			if (sim.judge != 0 && age >= 0 && age < 24) {
				String js = sim.judge == 1 ? "PERFECT!" : sim.judge == 2 ? "GOOD" : "MISS";
				int col = sim.judge == 1 ? 0xFFFFD84A : sim.judge == 2 ? 0xFF58E888 : 0xFFB8B8C8;
				int a = age < 16 ? 255 : (int) (255 * (24 - age) / 8f);
				Draw.centered(g, font, js, w / 2f, judgeY - r * 3 - age / 2f, (a << 24) | (col & 0xFFFFFF), sim.judge == 1 ? 2.4f : 2f);
			}
			if (sim.combo >= 3) {
				Draw.centered(g, font, "" + sim.combo, w / 2f, h * 0.30f, 0xFFFFFFFF, 3.5f);
				Draw.centered(g, font, "COMBO", w / 2f, h * 0.30f + 32, 0xFFFFC857, 1.2f);
			}
		}
		Draw.centered(g, font, "矢印キー か WASD で、ふちの かたちに あわせて おそう！", w / 2f, h - 11, 0xFFFFFFFF, 1f);
		if (sim.mode == IkuseiSim.M_RESULT) renderResult(g, font, w, h);
	}

	private void renderResult(GuiGraphicsExtractor g, Font font, int w, int h) {
		g.fill(0, 0, w, h, 0xB0000000);
		int cw = 230, chh = 176;
		int x = (w - cw) / 2, y = (h - chh) / 2;
		Draw.box(g, x, y, cw, chh, 0xFFFFF4E6, 0xFFFFC857);
		g.fill(x, y, x + cw, y + 18, 0xFFE0708E);
		Draw.centered(g, font, "できあがり！", w / 2f, y + 5, 0xFFFFFFFF, 1.2f);
		Art.Tex t = Art.get("ikusei/dishes");
		float pop = Math.min(1f, sim.resT / 12f);
		int sz = (int) (96 * (0.6f + 0.4f * pop));
		Draw.region(g, t, w / 2 - sz / 2, y + 24, sz, sz, sim.dishIdx * 48, 0, 48, 48);
		Draw.centered(g, font, sim.chart.title(), w / 2f, y + 24 + 98, 0xFF5A3040, 1.2f);
		for (int i = 0; i < 3; i++) {
			boolean on = i < sim.resStars && sim.resT >= 20 + i * 16;
			int sx = w / 2 + (i - 1) * 34;
			float bounce = on && sim.resT < 20 + i * 16 + 8 ? 1.5f : 1f;
			star(g, sx, y + chh - 36, (int) (3 * bounce), on ? 0xFFFFD84A : 0xFFD8D0C8, on ? 0xFF9A7418 : 0xFFA89E96);
		}
		Draw.centered(g, font, "PERFECT " + sim.perfect + "  GOOD " + sim.good + "  MISS " + sim.miss + "   MAX " + sim.maxCombo, w / 2f, y + chh - 20, 0xFF5A3040, 0.9f);
		if (sim.resT > 70 && (sim.t / 10) % 2 == 0) Draw.centered(g, font, "Z : つづける", w / 2f, y + chh + 6, 0xFFFFFFFF, 1f);
	}

	// ===================== 効果音 =====================

	private static float pitchOf(int k) {
		return (float) Math.pow(2.0, (k - 12) / 12.0);
	}

	private static void tone(String inst, int k) {
		Sfx.play("minecraft:block.note_block." + inst, pitchOf(Math.max(0, Math.min(24, k))));
	}

	@Override
	public void afterTick() {
		boolean ck = cooking();
		if (cookPrev && !ck) leaveT = 8;
		else if (leaveT > 0) leaveT--;
		cookPrev = ck;
		if (sim.mode == IkuseiSim.M_RHYTHM && sim.chart != null) rhythmAudio();
		else lastRt = Integer.MIN_VALUE;
		if (sim.sfxSeq == seenSfx) return;
		seenSfx = sim.sfxSeq;
		switch (sim.sfxKind) {
			case IkuseiSim.S_MOVE -> Sfx.play("minecraft:block.note_block.bit", 1.2f);
			case IkuseiSim.S_OK -> Sfx.play("minecraft:block.note_block.bit", 1.6f);
			case IkuseiSim.S_BACK -> Sfx.play("minecraft:block.note_block.bit", 0.8f);
			case IkuseiSim.S_NG -> Sfx.play("minecraft:block.note_block.bit", 0.5f);
			case IkuseiSim.S_EVOLVE -> Sfx.play("minecraft:entity.player.levelup", 1.0f);
			case IkuseiSim.S_POOP -> Sfx.play("minecraft:block.note_block.bit", 0.6f);
			case IkuseiSim.S_HIT_PERFECT -> tone("pling", 21);
			case IkuseiSim.S_HIT_GOOD -> tone("pling", 16);
			case IkuseiSim.S_MISS -> tone("bass", 3);
			case IkuseiSim.S_SCRUB -> tone("hat", 16 + sim.bathCount % 4);
			case IkuseiSim.S_CLEAN -> tone("chime", 20);
			case IkuseiSim.S_WIN -> tone("pling", 19);
			case IkuseiSim.S_LOSE -> tone("bass", 2);
			case IkuseiSim.S_HEART -> tone("chime", 18);
			case IkuseiSim.S_STAR -> tone("bell", 14 + sim.resT / 8);
			case IkuseiSim.S_BIRTH -> tone("chime", 19);
			case IkuseiSim.S_FINAL -> {
				Sfx.play("minecraft:entity.player.levelup", 0.6f);
				Sfx.play("minecraft:block.note_block.chime", 1.9f);
			}
			default -> {
			}
		}
		if (sim.mode == IkuseiSim.M_FINAL) return;
	}

	/** リズムの音：拍（バスドラ・スネア・ハット・ベース）と、譜面の音符の拍に鳴るメロディ。 */
	private void rhythmAudio() {
		int cur = sim.rt;
		if (lastRt == Integer.MIN_VALUE) lastRt = cur - 1;
		Charts.Chart ch = sim.chart;
		Charts.Notes nt = sim.notes;
		for (int u = Math.max(lastRt + 1, cur - 3); u <= cur; u++) {
			if (u < 0) {
				if (u % 24 == 0 || (u + Charts.LEAD) % 24 == 0) tone("hat", 14);
				continue;
			}
			int tps = ch.tps();
			if (u % tps == 0) {
				int slot = u / tps;
				int bar = slot / 8;
				int root = ch.roots()[bar % ch.roots().length];
				if (slot % 4 == 0) tone("basedrum", 5 + (slot % 8 == 0 ? 0 : 1));
				if (slot % 8 == 2 || slot % 8 == 6) tone("snare", 12);
				if (slot % 2 == 1) tone("hat", 18);
				if (slot % 4 == 0) tone("bass", root);
			}
			for (int i = 0; i < nt.n; i++) {
				if (nt.time[i] > u) break;
				if (nt.time[i] != u) continue;
				int root = ch.roots()[nt.bar[i] % ch.roots().length];
				int[] deg = {0, 4, 7, 12};
				tone("harp", 5 + root + deg[nt.lane[i]] + 7);
			}
		}
		lastRt = cur;
	}
}
