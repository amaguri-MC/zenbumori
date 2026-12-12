package amaguri.zenbumori.story.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.ClientState;
import amaguri.zenbumori.client.SkinPortrait;
import amaguri.zenbumori.client.game.GameView;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/** バトル画面（携帯モンスター RPG 風）。上に相手、下に自分、下段にメッセージ窓と 2×2 コマンド。仮想 480×270。 */
public final class BattleView implements GameView {
	// レイアウト（tools/make_art.py と同じ値）
	static final int ENEMY_X = 300, ENEMY_Y = 2, ENEMY_S = 2;
	static final int PLAYER_X = 44, PLAYER_Y = 50, PLAYER_S = 3;
	private static final int INK = 0xFF2C3446;
	private static final int INK_SUB = 0xFF6A7488;
	private static final int CREAM = 0xFFF8F4E4;
	private static final String[] MOVE_DESC = {
		"ふつうに ダメージ", "つよい！ でも あたりにくい", "あいての こうげきが さがる", "HPが かいふく。つぎは おやすみ"};

	private final BattleSim sim;
	private int lastShown;

	public BattleView(BattleSim sim) {
		this.sim = sim;
	}

	@Override
	public void afterTick() {
		for (String s : sim.drainSfx()) {
			int i = s.lastIndexOf('|');
			V.sfx(s.substring(0, i), Float.parseFloat(s.substring(i + 1)));
		}
		if (sim.phase() == BattleSim.PH_EVENTS && sim.shown() != lastShown) {
			if (sim.shown() % 2 == 0) V.sfx("minecraft:block.note_block.hat", 1.5f, 0.2f);
		}
		lastShown = sim.shown();
		if (sim.phase() == BattleSim.PH_INTRO && sim.phaseTicks() == 2) V.sfx("minecraft:entity.enderman.teleport", 1.6f, 0.5f);
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		V.begin(g, w, h);
		float t = sim.tickCount() + partial;
		int ph = sim.phase();
		if (ph == BattleSim.PH_JIGEN) {
			drawShatter(g, font, t, partial);
		} else {
			float sx = 0, sy = 0;
			if (sim.shake() > 0) {
				sx = (float) Math.sin(t * 3.1) * 3f;
				sy = (float) Math.cos(t * 2.3) * 2f;
			}
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(sx, sy);
			drawField(g, font, t, partial);
			pose.popMatrix();
			drawUi(g, font, t, partial);
		}
		if (ph == BattleSim.PH_HOWTO) {
			V.howto(g, font, "バトル", new String[] {
				"W A S D   カーソルを うごかす     Z  けってい     X  もどる",
				"「たたかう」で わざを えらぶ（PP が 0 の わざは つかえない）",
				"「もちもの」で かいふく。「にげる」は できないよ"},
				sim.enemyName() + " の HP バーを 赤（のこり 20%）まで へらそう",
				"「ことわる」は こうかばつぐん！ HP が へったら「ねむる」", sim.phaseTicks());
		} else if (ph == BattleSim.PH_MENU || ph == BattleSim.PH_MOVES) {
			V.goalLine(g, font, sim.enemyName() + " の HP を 赤まで へらせ！", V.W - 6, 1);
		}
		if (sim.flash() > 0 && ph != BattleSim.PH_JIGEN) g.fill(0, 0, V.W, V.H, V.argb(sim.flash() / 10f * 0.6f, 0xFFFFFF));
		// 登場の暗転フェード
		// エンカウントの演出：白黒の点滅 → 横じまの帯が左右へ開いていく
		if (ph == BattleSim.PH_INTRO && sim.phaseTicks() < 40) {
			int pt = sim.phaseTicks();
			if (pt < 12) {
				g.fill(0, 0, V.W, V.H, (pt / 3) % 2 == 0 ? 0xFFFFFFFF : 0xFF000000);
			} else {
				float p = (pt - 12 + partial) / 28f;
				int cover = Math.round(V.W * (1f - p * p));
				for (int i = 0; i < 15; i++) {
					if (i % 2 == 0) g.fill(0, i * 18, cover, i * 18 + 18, 0xFF000000);
					else g.fill(V.W - cover, i * 18, V.W, i * 18 + 18, 0xFF000000);
				}
			}
		}
		if (ph == BattleSim.PH_END && !sim.result().equals("jigen")) g.fill(0, 0, V.W, V.H, 0xFF000000);
		V.end(g);
	}

	// ---------- 場 ----------

	private void drawField(GuiGraphicsExtractor g, Font font, float t, float partial) {
		Art.Tex bg = Art.get("battle/bg_field");
		if (bg != null) V.cover(g, bg, 0, 0, V.W, 190, 0xFFFFFFFF);
		else {
			g.fillGradient(0, 0, V.W, 110, 0xFF78B4FF, 0xFFC4E4FF);
			g.fillGradient(0, 110, V.W, 190, 0xFF6EBE5A, 0xFF3C8A3C);
			ellipse(g, ENEMY_X + 64, ENEMY_Y + 128, 56, 9, 0x50000000);
			ellipse(g, PLAYER_X + 72, PLAYER_Y + 144, 66, 11, 0x50000000);
		}
		boolean intro = sim.phase() == BattleSim.PH_INTRO;
		float k = intro ? Math.min(1f, sim.phaseTicks() / 34f) : 1f;
		float ease = 1f - (1f - k) * (1f - k) * (1f - k);
		// 相手
		int ex = ENEMY_X + Math.round((1f - ease) * 260f);
		int ey = ENEMY_Y + Math.round((float) Math.sin(t * 0.09f) * 1.2f) * 2;
		boolean blink = sim.enemyHitTicks() > 0 && (sim.enemyHitTicks() / 2) % 2 == 0;
		if (sim.enemyHitTicks() > 0) ex += (sim.enemyHitTicks() % 2 == 0) ? 3 : -3;
		if (!blink) SkinPortrait.full(g, "heroine", ex + 32, ey, 4f, false);
		// 自分
		int px = PLAYER_X - Math.round((1f - ease) * 220f);
		int py = PLAYER_Y;
		float a = 1f;
		if (sim.playerFaint() > 0) {
			py += Math.min(40, sim.playerFaint()) * 2;
			a = 1f - Math.min(1f, sim.playerFaint() / 36f);
		}
		if (sim.playerHitTicks() > 0) px += (sim.playerHitTicks() % 2 == 0) ? 4 : -4;
		boolean pblink = sim.playerHitTicks() > 0 && (sim.playerHitTicks() / 3) % 2 == 1;
		if (a > 0 && !pblink) SkinPortrait.full(g, "player:" + ClientState.rep, px + 36, py, 4.5f, true);
		// 被弾の火花
		if (sim.enemyHitTicks() > 8) spark(g, ex + 64, ey + 56, sim.enemyHitTicks());
		if (sim.playerHitTicks() > 8) spark(g, px + 72, py + 80, sim.playerHitTicks());
		// 相手情報・自分情報
		if (!intro || sim.phaseTicks() > 30) {
			drawEnemyBox(g, font, partial);
			drawPlayerBox(g, font, partial);
		}
	}

	/** 足元の影：横長の楕円を細い帯の重ねで描く。 */
	private static void ellipse(GuiGraphicsExtractor g, int cx, int cy, int rx, int ry, int argb) {
		for (int dy = -ry; dy <= ry; dy++) {
			int hw = (int) Math.round(rx * Math.sqrt(1.0 - (dy * dy) / (double) (ry * ry)));
			g.fill(cx - hw, cy + dy, cx + hw, cy + dy + 1, argb);
		}
	}

	private void spark(GuiGraphicsExtractor g, int cx, int cy, int ticks) {
		int r = (18 - ticks) * 3 + 4;
		int c = 0xFFFFF0A0;
		g.fill(cx - 1, cy - r, cx + 1, cy - r / 2, c);
		g.fill(cx - 1, cy + r / 2, cx + 1, cy + r, c);
		g.fill(cx - r, cy - 1, cx - r / 2, cy + 1, c);
		g.fill(cx + r / 2, cy - 1, cx + r, cy + 1, c);
		g.fill(cx - r / 2, cy - r / 2, cx - r / 2 + 3, cy - r / 2 + 3, c);
		g.fill(cx + r / 2 - 3, cy - r / 2, cx + r / 2, cy - r / 2 + 3, c);
		g.fill(cx - r / 2, cy + r / 2 - 3, cx - r / 2 + 3, cy + r / 2, c);
		g.fill(cx + r / 2 - 3, cy + r / 2 - 3, cx + r / 2, cy + r / 2, c);
	}

	private void infoBox(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, 0xFF3A4258);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFE8D8A8);
		g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF3A4258);
		g.fill(x + 3, y + 3, x + w - 3, y + h - 3, CREAM);
		g.fill(x + 3, y + h - 6, x + w - 3, y + h - 3, 0xFFE8E0C4);
	}

	private void drawEnemyBox(GuiGraphicsExtractor g, Font font, float partial) {
		int x = 18, y = 8, w = 206, h = 42;
		infoBox(g, x, y, w, h);
		V.textS(g, font, sim.enemyName(), x + 12, y + 6, INK, 1.3f);
		V.textRS(g, font, "Lv" + BattleSim.ENEMY_LV, x + w - 12, y + 7, INK, 1.2f);
		float ratio = sim.dispEnemy(partial) / BattleSim.ENEMY_MAX;
		hpBar(g, font, x + 12, y + 26, w - 28, ratio, true);
	}

	private void drawPlayerBox(GuiGraphicsExtractor g, Font font, float partial) {
		int x = 262, y = 134, w = 206, h = 54;
		infoBox(g, x, y, w, h);
		V.textS(g, font, "あなた", x + 14, y + 7, INK, 1.3f);
		V.textRS(g, font, "Lv" + BattleSim.PLAYER_LV, x + w - 12, y + 8, INK, 1.2f);
		float hp = sim.dispPlayer(partial);
		hpBar(g, font, x + 14, y + 25, w - 30, hp / BattleSim.PLAYER_MAX, false);
		V.textRS(g, font, Math.round(hp) + " / " + BattleSim.PLAYER_MAX, x + w - 14, y + 33, INK, 1.0f);
		// けいけんちバー（飾り）
		g.fill(x + 14, y + 47, x + w - 14, y + 49, 0xFF8A94AA);
		g.fill(x + 14, y + 47, x + 14 + (w - 28) * 2 / 5, y + 49, 0xFF58A8F0);
	}

	private void hpBar(GuiGraphicsExtractor g, Font font, int x, int y, int w, float ratio, boolean mark) {
		ratio = Math.max(0f, Math.min(1f, ratio));
		V.textS(g, font, "HP", x, y - 1, 0xFFD06030, 0.9f);
		int bx = x + 18, bw = w - 18;
		g.fill(bx - 2, y, bx + bw + 2, y + 10, 0xFF3A4258);
		g.fill(bx - 1, y + 1, bx + bw + 1, y + 9, 0xFFF8F8F8);
		g.fill(bx, y + 2, bx + bw, y + 8, 0xFF586070);
		int fill = Math.round(bw * ratio);
		int c1, c2;
		if (ratio > 0.5f) {
			c1 = 0xFF78F078;
			c2 = 0xFF28B038;
		} else if (ratio > 0.2f) {
			c1 = 0xFFFFF070;
			c2 = 0xFFE0B010;
		} else {
			c1 = 0xFFFF7868;
			c2 = 0xFFD02820;
		}
		if (fill > 0) {
			g.fill(bx, y + 2, bx + fill, y + 5, c1);
			g.fill(bx, y + 5, bx + fill, y + 8, c2);
		}
		if (mark) g.fill(bx + bw / 5, y + 2, bx + bw / 5 + 1, y + 8, 0x66FFFFFF);
	}

	// ---------- 下段（メッセージ・コマンド） ----------

	private void win(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, 0xFF2A3048);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFB8C0D8);
		g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF2A3048);
		g.fill(x + 3, y + 3, x + w - 3, y + h - 3, 0xFFFFFFFF);
		g.fill(x + 3, y + h - 7, x + w - 3, y + h - 3, 0xFFEEF0F8);
	}

	private void drawUi(GuiGraphicsExtractor g, Font font, float t, float partial) {
		int ph = sim.phase();
		if (ph == BattleSim.PH_INTRO) {
			win(g, 4, 194, 472, 72);
			return;
		}
		if (ph == BattleSim.PH_EVENTS || ph == BattleSim.PH_END) {
			win(g, 4, 194, 472, 72);
			drawMessage(g, font, t, 22, 210, 436);
			return;
		}
		if (ph == BattleSim.PH_MENU) {
			win(g, 4, 194, 252, 72);
			V.textS(g, font, sim.retry() ? "どうする？\nコツ：ことわる が つよい！" : "あなたは\nどうする？", 24, 208, INK, 1.5f);
			win(g, 258, 194, 218, 72);
			String[] c = BattleSim.CMDS;
			for (int i = 0; i < 4; i++) {
				int cx = 296 + (i % 2) * 90;
				int cy = 208 + (i / 2) * 26;
				boolean sel = i == sim.cmdCursor();
				V.textS(g, font, c[i], cx, cy, INK, 1.4f);
				if (sel) V.arrowRight(g, cx - 14 + (int) Math.round(Math.sin(t * 0.4) * 1.5), cy + 1, 5, 0xFFD03030);
			}
			return;
		}
		if (ph == BattleSim.PH_MOVES) {
			win(g, 4, 194, 296, 72);
			for (int i = 0; i < 4; i++) {
				int cx = 34 + (i % 2) * 130;
				int cy = 208 + (i / 2) * 26;
				boolean sel = i == sim.moveCursor();
				int col = sim.pp(i) == 0 ? 0xFFA0A8B8 : INK;
				V.textS(g, font, BattleSim.MOVES[i], cx, cy, col, 1.25f);
				if (sel) V.arrowRight(g, cx - 14 + (int) Math.round(Math.sin(t * 0.4) * 1.5), cy + 1, 5, 0xFFD03030);
			}
			win(g, 304, 194, 172, 72);
			int m = sim.moveCursor();
			V.textS(g, font, "PP", 320, 207, INK_SUB, 1.0f);
			int pp = sim.pp(m);
			V.textRS(g, font, pp + " / " + BattleSim.PP_MAX[m], 460, 205, pp <= 2 ? 0xFFD03030 : INK, 1.4f);
			V.textS(g, font, "タイプ/" + BattleSim.MOVE_TYPE[m], 320, 226, INK, 1.1f);
			String s = sim.hint().isEmpty() ? MOVE_DESC[m] : sim.hint();
			V.textS(g, font, s, 320, 244, sim.hint().isEmpty() ? INK_SUB : 0xFFD03030, 0.9f);
			return;
		}
		if (ph == BattleSim.PH_ITEMS) {
			win(g, 4, 194, 252, 72);
			V.textS(g, font, "どうぐを えらんでね", 24, 214, INK, 1.4f);
			win(g, 258, 96, 218, 94);
			String[] items = {"おにぎり  ×" + sim.onigiri(), "ラブレター  ×" + sim.letter(), "もどる"};
			for (int i = 0; i < 3; i++) {
				int cy = 108 + i * 24;
				V.textS(g, font, items[i], 292, cy, INK, 1.4f);
				if (i == sim.itemCursor()) V.arrowRight(g, 276 + (int) Math.round(Math.sin(t * 0.4) * 1.5), cy + 1, 5, 0xFFD03030);
			}
			win(g, 258, 194, 218, 72);
			String d = switch (sim.itemCursor()) {
				case 0 -> "HPを 35 かいふくする";
				case 1 -> "わたすと きっと おこられる";
				default -> "メニューに もどる";
			};
			V.textS(g, font, sim.hint().isEmpty() ? d : sim.hint(), 276, 220, sim.hint().isEmpty() ? INK : 0xFFD03030, 1.2f);
		}
	}

	private void drawMessage(GuiGraphicsExtractor g, Font font, float t, int x, int y, int maxW) {
		String m = sim.message();
		float sc = 1.5f;
		List<String> lines = NovelView.wrapText(font, m, (int) (maxW / sc));
		int left = sim.shown();
		int ty = y;
		for (String ln : lines) {
			int n = ln.codePointCount(0, ln.length());
			int take = Math.min(n, left);
			if (take > 0) V.textS(g, font, ln.substring(0, ln.offsetByCodePoints(0, take)), x, ty, INK, sc);
			left -= n;
			ty += 22;
			if (left <= 0) break;
		}
		if (sim.messageFull() && ((int) (t / 8)) % 2 == 0 && sim.phase() == BattleSim.PH_EVENTS) V.arrowDown(g, 450, 246 + (int) Math.round(Math.sin(t * 0.3) * 1.5), 5, 0xFFD03030);
	}

	// ---------- ジゲンシンカ：四角いピクセルに崩れて手前に飛び散る ----------

	private void drawShatter(GuiGraphicsExtractor g, Font font, float t, float partial) {
		float lt = sim.phaseTicks() + partial - BattleSim.JIGEN_PAUSE;
		if (lt < 0f) {
			// 最後の台詞のあとの間：画面は止まったまま
			drawField(g, font, sim.tickCount() - sim.phaseTicks(), 0f);
			drawUiFrozen(g, font);
			return;
		}
		int cols = 20, rows = 12, ts = 24;
		// 奥の虚空（暗い紫）
		float v = Math.min(1f, lt / 80f);
		g.fillGradient(0, 0, V.W, V.H, V.argb(1f, mix(0x05030A, 0x1A0A38, v)), V.argb(1f, mix(0x05030A, 0x4A1052, v)));
		// 全体が手前に飛び散る段階：場そのものを拡大して回す
		float burst = Math.max(0f, (lt - 105f) / 35f);
		var pose = g.pose();
		pose.pushMatrix();
		if (burst > 0f) {
			float k = 1f + burst * burst * 5f;
			pose.translate(V.W / 2f, V.H * 0.42f);
			pose.rotate(burst * burst * 0.25f);
			pose.scale(k, k);
			pose.translate(-V.W / 2f, -V.H * 0.42f);
		}
		// 止まった画面（動かさない：時刻は演出の始まりで固定）
		float frozen = sim.tickCount() - sim.phaseTicks();
		drawField(g, font, frozen, 0f);
		drawUiFrozen(g, font);
		// 端からはがれた所は虚空が見える
		for (int ry = 0; ry < rows; ry++) {
			for (int cx = 0; cx < cols; cx++) {
				float tp = peelTime(cx, ry, cols, rows);
				if (lt < tp) continue;
				int h = Math.min(ts, V.H - ry * ts);
				g.fill(cx * ts, ry * ts, cx * ts + ts, ry * ts + h, 0xFF0C0618);
			}
		}
		pose.popMatrix();
		// はがれたピクセルのかけら
		Art.Tex bgTex = Art.get("battle/bg_field");
		for (int ry = 0; ry < rows; ry++) {
			for (int cx = 0; cx < cols; cx++) {
				float tp = peelTime(cx, ry, cols, rows);
				float u = (lt - tp) / 40f;
				if (u < 0f || u >= 1f) continue;
				float r2 = hash(cx, ry, 2), r3 = hash(cx, ry, 3);
				float tx = cx * ts + ts / 2f, ty = ry * ts + ts / 2f;
				float dx = tx - V.W / 2f, dy = ty - V.H / 2f;
				float len = (float) Math.sqrt(dx * dx + dy * dy) + 1f;
				float e = u * u;
				float ox = tx + dx / len * 90f * e + (r2 - 0.5f) * 30f * e;
				float oy = ty + dy / len * 60f * e + 140f * e * (0.4f + r3);
				float sc = 1f + e * 1.6f;
				float alpha = 1f - e;
				int base = ty < 190 ? mix(0x78B4FF, 0xC4E4FF, ty / 190f) : 0x3C8A3C;
				if (ty > 120 && ty < 190) base = mix(0xC4E4FF, 0x6EBE5A, (ty - 120) / 70f);
				if (ty >= 190) base = 0xF8F4E4;
				pose.pushMatrix();
				pose.translate(ox, oy);
				pose.rotate((r2 - 0.5f) * 3.4f * e);
				pose.scale(sc, sc);
				int y0 = ry * ts;
				if (bgTex != null && y0 < 190) {
					// 背景（cover 表示と同じ切り出し）の該当位置を貼る
					int hh = Math.min(ts, 190 - y0);
					float s = Math.max(480f / bgTex.w(), 190f / bgTex.h());
					int rw = Math.min(bgTex.w(), Math.round(480 / s)), rh = Math.min(bgTex.h(), Math.round(190 / s));
					float u0 = (bgTex.w() - rw) / 2f + cx * ts * rw / 480f, v0 = (bgTex.h() - rh) / 2f + y0 * rh / 190f;
					int tw = Math.max(1, Math.round(ts * rw / 480f)), th = Math.max(1, Math.round(hh * rh / 190f));
					g.blit(RenderPipelines.GUI_TEXTURED, bgTex.id(), -ts / 2, -ts / 2, u0, v0, ts, hh, tw, th, bgTex.w(), bgTex.h(), V.argb(alpha, 0xFFFFFF));
				} else {
					g.fill(-ts / 2, -ts / 2, ts / 2, ts / 2, V.argb(alpha, mix(base, 0x000000, 0.35f)));
					g.fill(-ts / 2 + 2, -ts / 2 + 2, ts / 2 - 2, ts / 2 - 2, V.argb(alpha, base));
				}
				pose.popMatrix();
			}
		}
		// 手前に飛び散る大きな四角（最後の段階）
		if (burst > 0f) {
			for (int i = 0; i < 90; i++) {
				float r1 = hash(i, 7, 11), r2 = hash(i, 9, 12), r3 = hash(i, 5, 13);
				float ang = r1 * 6.2832f;
				float sp = 40f + r2 * 340f;
				float e = burst * burst;
				float ox = V.W / 2f + (float) Math.cos(ang) * sp * e * 1.6f;
				float oy = V.H * 0.42f + (float) Math.sin(ang) * sp * e * 1.2f;
				float sc = 0.6f + e * (2f + r3 * 9f);
				float alpha = 1f - Math.max(0f, (burst - 0.55f) / 0.45f);
				if (alpha <= 0.01f) continue;
				int[] pal = {0x78B4FF, 0xF8A0C0, 0xB8E8D8, 0x8C5A38, 0xF8F4E4, 0xFF5090};
				int c = pal[(int) (r3 * 5.99f)];
				pose.pushMatrix();
				pose.translate(ox, oy);
				pose.rotate((r2 - 0.5f) * 5f * e);
				pose.scale(sc, sc);
				g.fill(-ts / 2, -ts / 2, ts / 2, ts / 2, V.argb(alpha, mix(c, 0x000000, 0.35f)));
				g.fill(-ts / 2 + 2, -ts / 2 + 2, ts / 2 - 2, ts / 2 - 2, V.argb(alpha, c));
				pose.popMatrix();
			}
		}
		// 「ジゲンシンカ」の大文字が奥から迫る
		if (lt >= 66f) {
			float p = Math.min(1f, (lt - 66f) / 56f);
			float sc = 0.5f + p * p * 9f;
			float a = Math.min(1f, (lt - 66f) / 14f) * (1f - Math.max(0f, (lt - 122f) / 18f));
			String s = "ジゲンシンカ";
			float wpx = font.width(s) * sc;
			float x = V.W / 2f - wpx / 2f;
			float y = V.H * 0.42f - 4f * sc;
			float sh = 1f + p * 5f;
			V.textS(g, font, s, x - sh, y + sh, V.argb(a, 0xFF3CA0), sc);
			V.textS(g, font, s, x + sh, y - sh, V.argb(a, 0x3CE0FF), sc);
			V.textS(g, font, s, x, y, V.argb(a, 0xFFFFFF), sc);
		}
		// 最初の稲妻と、最後のまっくら（FPS へ）
		if (lt < 8f) g.fill(0, 0, V.W, V.H, V.argb(1f - lt / 8f, 0xFFFFFF));
		if (lt > 130f) g.fill(0, 0, V.W, V.H, V.argb((lt - 130f) / 10f, 0x000000));
	}

	/** 端ほど早くはがれ始める（30〜85 tick）。 */
	private static float peelTime(int cx, int ry, int cols, int rows) {
		float ex = Math.min(cx, cols - 1 - cx) / ((cols - 1) / 2f);
		float ey = Math.min(ry, rows - 1 - ry) / ((rows - 1) / 2f);
		float ef = Math.min(ex, ey);
		return 30f + ef * 48f + hash(cx, ry, 1) * 7f;
	}

	/** 止まった画面のメッセージ窓（演出の間も残す）。 */
	private void drawUiFrozen(GuiGraphicsExtractor g, Font font) {
		win(g, 4, 194, 472, 72);
		drawMessage(g, font, 0f, 22, 210, 436);
	}

	private static int mix(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return (r << 16) | (g << 8) | bl;
	}

	private static float hash(int x, int y, int k) {
		int h = x * 374761393 + y * 668265263 + k * 2147483;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 65535f;
	}
}
