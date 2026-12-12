package amaguri.zenbumori.mystery.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.game.GameView;
import amaguri.zenbumori.mystery.CourtScript;
import amaguri.zenbumori.mystery.Evidence;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/**
 * 法廷の見た目。仮想の 480x270 に描いて、画面に合わせて拡大する（配置は agent/tasks/mystery/mock/mock_court.py と同じ）。
 * 画像は novel/<立ち絵>・novel/bg_court・mystery/*（無ければ四角などで代用）。
 */
public final class CourtView implements GameView {
	private static final int W = 480;
	private static final int H = 270;

	private static final int GOLD = 0xFFFFC83C;
	private static final int NAVY = 0xE610102A;
	private static final int GREEN = 0xFF59F28E;
	private static final int WHITE = 0xFFFFFFFF;

	private final CourtSim sim;

	public CourtView(CourtSim sim) {
		this.sim = sim;
	}

	// ------------------------------------------------------------------ 効果音

	@Override
	public void afterTick() {
		int f = sim.sfx;
		if (f == 0) return;
		if ((f & CourtSim.SFX_BLIP) != 0) Sfx.play("minecraft:block.note_block.bit", 1.7f);
		if ((f & CourtSim.SFX_PAGE) != 0) Sfx.play("minecraft:ui.button.click", 1.5f);
		if ((f & CourtSim.SFX_BAND) != 0) {
			Sfx.play("minecraft:block.note_block.bell", 0.7f);
			Sfx.play("minecraft:item.book.page_turn", 0.9f);
		}
		if ((f & CourtSim.SFX_CUTIN) != 0) {
			Sfx.play("minecraft:entity.generic.explode", 1.6f);
			Sfx.play("minecraft:entity.player.attack.crit", 1.0f);
			Sfx.play("minecraft:block.anvil.land", 1.5f);
		}
		if ((f & CourtSim.SFX_MISS) != 0) {
			Sfx.play("minecraft:entity.villager.no", 0.9f);
			Sfx.play("minecraft:block.anvil.land", 0.6f);
		}
		if ((f & CourtSim.SFX_FILE) != 0) Sfx.play("minecraft:item.book.page_turn", 1.0f);
		if ((f & CourtSim.SFX_CLOSE) != 0) Sfx.play("minecraft:item.book.page_turn", 0.8f);
		if ((f & CourtSim.SFX_SELECT) != 0) Sfx.play("minecraft:block.note_block.hat", 1.6f);
		if ((f & CourtSim.SFX_PRESS) != 0) {
			Sfx.play("minecraft:entity.player.attack.crit", 0.7f);
			Sfx.play("minecraft:block.note_block.basedrum", 1.2f);
		}
		if ((f & CourtSim.SFX_OVER) != 0) {
			Sfx.play("minecraft:block.note_block.bass", 0.5f);
			Sfx.play("minecraft:entity.lightning_bolt.impact", 0.8f);
		}
		if ((f & CourtSim.SFX_CLEAR) != 0) {
			Sfx.play("minecraft:entity.player.levelup", 1.0f);
			Sfx.play("minecraft:entity.generic.explode", 0.9f);
		}
	}

	// ------------------------------------------------------------------ 描画

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		float s = Math.min(w / (float) W, h / (float) H);
		float ox = (w - W * s) / 2f;
		float oy = (h - H * s) / 2f;
		float tt = sim.t + partial;

		// 背景は画面いっぱい
		Art.Tex bg = Art.get("novel/bg_court");
		if (bg != null) Draw.image(g, bg, 0, 0, w, h);
		else fallbackBg(g, w, h);

		float amp = sim.shake > 0 ? Math.min(7f, sim.shake / 2.2f) : 0f;
		float dx = amp * (float) Math.sin(tt * 2.9f);
		float dy = amp * (float) Math.cos(tt * 3.7f) * 0.7f;

		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(ox + dx * s, oy + dy * s);
		pose.scale(s, s);

		int ph = sim.phase;
		if (ph == CourtSim.P_CUTIN) {
			drawCutin(g, font, tt);
		} else if (sim.pickScene()) {
			drawPick(g, font, tt);
		} else if (ph == CourtSim.P_ESCAPE) {
			drawEscape(g, font, tt);
		} else {
			drawScene(g, font, tt);
		}

		if (ph == CourtSim.P_BAND) drawBand(g, font, tt);
		if (ph == CourtSim.P_FILE) drawFile(g, font, tt);
		if (ph == CourtSim.P_PRESS_FX) drawPressFx(g, font, tt);
		if (ph == CourtSim.P_MISS) drawMiss(g, font, tt);
		pose.popMatrix();

		// 画面全体の演出（揺れの外）
		if (sim.flash > 0) g.fill(0, 0, w, h, ((int) (Math.min(1f, sim.flash / 8f) * 200) << 24) | 0xFFFFFF);
		if (ph == CourtSim.P_MISS && sim.timer < 20) g.fill(0, 0, w, h, ((int) ((1f - sim.timer / 20f) * 110) << 24) | 0xD02020);
		if (ph == CourtSim.P_OVER) drawOver(g, font, w, h, s, ox, oy);
		if (ph == CourtSim.P_ESCAPE && sim.timer > CourtSim.ESCAPE_TICKS - 24) {
			float k = (sim.timer - (CourtSim.ESCAPE_TICKS - 24)) / 24f;
			g.fill(0, 0, w, h, ((int) (Math.min(1f, k) * 255) << 24));
		}
	}

	// ---------- 背景・人物 ----------

	private void fallbackBg(GuiGraphicsExtractor g, int w, int h) {
		g.fillGradient(0, 0, w, h * 55 / 100, 0xFF5C463A, 0xFF7C5E4A);
		g.fill(0, h * 55 / 100, w, h, 0xFF78603F);
		for (int x = 0; x < w; x += Math.max(8, w / 10)) g.fill(x, 0, x + 2, h * 55 / 100, 0xFF3C2C26);
	}

	private void drawScene(GuiGraphicsExtractor g, Font font, float tt) {
		if (!sim.witKey.isEmpty()) portrait(g, font, sim.witKey, 240, 190, 196, 0xFF426CA8, WHITE);
		stand(g);
		portrait(g, font, sim.detKey, 62, 190, 104, 0xFFBE466E, WHITE);
		defense(g);
		drawLife(g, font);
		if (sim.phase != CourtSim.P_FILE) drawFileButton(g, font);
		drawRibbon(g, font);
		drawWindow(g, font, tt);
		drawHelp(g, font);
	}

	private void stand(GuiGraphicsExtractor g) {
		g.fill(120, 168, 360, 176, 0xFFA07040);
		g.fill(120, 168, 360, 170, 0xFFC8965C);
		g.fill(126, 176, 354, 200, 0xFF704A2A);
		g.fill(126, 176, 354, 178, 0xFF50341E);
		g.fill(126, 198, 354, 200, 0xFF3C2616);
	}

	private void defense(GuiGraphicsExtractor g) {
		g.fill(0, 184, 130, 192, 0xFF96683C);
		g.fill(0, 184, 130, 186, 0xFFC4925A);
		g.fill(0, 192, 124, 210, 0xFF684426);
	}

	/** 立ち絵（無ければ人型の仮の絵）。cx は中心、bottom は足元、h は高さ。 */
	private void portrait(GuiGraphicsExtractor g, Font font, String key, float cx, float bottom, float h, int fallback, int tint) {
		Art.Tex t = key == null || key.isEmpty() ? null : Art.get("novel/" + key);
		if (t != null) {
			float w = h * t.w() / (float) t.h();
			img(g, t, cx - w / 2f, bottom - h, w, h, tint);
			return;
		}
		float w = h * 256f / 384f;
		float x = cx - w / 2f;
		float y = bottom - h;
		int body = fallbackColor(key, fallback);
		g.fill(Math.round(x + w * 0.12f), Math.round(y + h * 0.34f), Math.round(x + w * 0.88f), Math.round(bottom), body);
		g.fill(Math.round(x + w * 0.12f), Math.round(y + h * 0.34f), Math.round(x + w * 0.88f), Math.round(y + h * 0.37f), lighten(body));
		g.fill(Math.round(cx - w * 0.22f), Math.round(y + h * 0.08f), Math.round(cx + w * 0.22f), Math.round(y + h * 0.32f), 0xFFFAE2C8);
		g.fill(Math.round(cx - w * 0.22f), Math.round(y + h * 0.08f), Math.round(cx + w * 0.22f), Math.round(y + h * 0.13f), darker(body));
		Draw.centered(g, font, nameOf(key), cx, y + h * 0.5f, WHITE, 1.0f);
	}

	static String nameOf(String key) {
		if (key == null) return "";
		if (key.startsWith("detective")) return "シャロン";
		if (key.startsWith("assistant")) return "ワトソン";
		if (key.startsWith("shipper")) return "ノーリ";
		if (key.startsWith("merchant")) return "ガラン";
		if (key.startsWith("chibi")) return "チビ";
		if (key.startsWith("heroine")) return "ヒロイン";
		return key.isEmpty() ? "あなた" : key;
	}

	private static int fallbackColor(String key, int def) {
		if (key == null) return def;
		if (key.startsWith("detective")) return 0xFFBE466E;
		if (key.startsWith("assistant")) return 0xFF46966E;
		if (key.startsWith("shipper")) return 0xFF426CA8;
		if (key.startsWith("merchant")) return 0xFFA87840;
		if (key.startsWith("chibi")) return 0xFFD2964A;
		return def;
	}

	private static int lighten(int c) {
		int r = Math.min(255, ((c >> 16) & 255) + 40), gg = Math.min(255, ((c >> 8) & 255) + 40), b = Math.min(255, (c & 255) + 40);
		return 0xFF000000 | (r << 16) | (gg << 8) | b;
	}

	private static int darker(int c) {
		int r = ((c >> 16) & 255) * 6 / 10, gg = ((c >> 8) & 255) * 6 / 10, b = (c & 255) * 6 / 10;
		return 0xFF000000 | (r << 16) | (gg << 8) | b;
	}

	private static void img(GuiGraphicsExtractor g, Art.Tex t, float x, float y, float w, float h, int tint) {
		if (t == null) return;
		g.blit(RenderPipelines.GUI_TEXTURED, t.id(), Math.round(x), Math.round(y), 0f, 0f, Math.round(w), Math.round(h), t.w(), t.h(), t.w(), t.h(), tint);
	}

	// ---------- HUD ----------

	private void drawLife(GuiGraphicsExtractor g, Font font) {
		g.fill(6, 5, 128, 22, 0xE6100E24);
		g.fill(6, 5, 128, 6, GOLD);
		Draw.text(g, font, "LIFE", 10, 8, 0xFFFFDC78, 0.9f);
		int n = sim.life;
		int[] cols = {0xFFE63C34, 0xFFF08228, 0xFFECC83C, 0xFF96DC46, 0xFF46DC6E};
		boolean blink = sim.phase == CourtSim.P_MISS && sim.timer < 36 && (sim.timer / 3) % 2 == 0;
		for (int i = 0; i < CourtSim.LIFE_MAX; i++) {
			int x = 36 + i * 18;
			boolean on = i < n;
			int col = on ? cols[Math.max(0, n - 1)] : 0xFF322E46;
			if (!on && blink && i == sim.lostLife) col = 0xFFFF5A4A;
			g.fill(x, 9, x + 15, 19, 0xFF0A0818);
			g.fill(x + 1, 10, x + 14, 18, col);
			if (on) g.fill(x + 1, 10, x + 14, 12, 0x5AFFFFFF);
		}
	}

	private void drawFileButton(GuiGraphicsExtractor g, Font font) {
		g.fill(364, 5, 474, 22, 0xE6100E24);
		g.fill(364, 5, 474, 6, GOLD);
		g.fill(369, 9, 383, 19, 0xFFD6A846);
		g.fill(369, 7, 376, 10, 0xFFD6A846);
		g.fill(369, 9, 383, 10, 0xFFF0D080);
		Draw.text(g, font, "証拠ファイル", 388, 8, WHITE, 0.9f);
		Draw.text(g, font, "C", 460, 8, 0xFFFFDC78, 0.9f);
	}

	private void drawRibbon(GuiGraphicsExtractor g, Font font) {
		String t;
		CourtScript.Case c = sim.currentCase();
		if (c != null) t = "証言 " + sim.caseNo + "/" + sim.script().caseCount() + "　" + c.witness;
		else t = "犯人の指名";
		int w = font.width(t) + 24;
		int x = 240 - w / 2;
		g.fill(x, 4, x + w, 19, 0xE6100E24);
		g.fill(x, 18, x + w, 19, GOLD);
		Draw.centered(g, font, t, 240, 7, WHITE, 1.0f);
	}

	private void drawHelp(GuiGraphicsExtractor g, Font font) {
		String t = switch (sim.phase) {
			case CourtSim.P_TESTIMONY -> "◀ ▶ : 証言をめくる    X : ゆさぶる    C / Z長押し : つきつける";
			case CourtSim.P_PICK -> "◀ ▶ : 犯人をえらぶ    Z : 指名する";
			case CourtSim.P_DIALOGUE -> "Z : すすむ";
			default -> "";
		};
		g.fill(0, 261, W, H, 0xFF060612);
		if (!t.isEmpty()) Draw.centered(g, font, t, 240, 262, 0xFFD2D6F0, 0.85f);
	}

	// ---------- テキスト窓 ----------

	private void drawWindow(GuiGraphicsExtractor g, Font font, float tt) {
		g.fill(14, 200, 466, 260, 0xFFFFFFFF);
		g.fill(16, 202, 464, 258, 0xFF1E2C64);
		g.fill(18, 204, 462, 256, 0xF50E1438);
		g.fill(18, 204, 462, 206, 0xFF3C5096);

		String name = "";
		String full = "";
		int color = WHITE;
		boolean testimony = sim.phase == CourtSim.P_TESTIMONY || sim.phase == CourtSim.P_FILE || sim.phase == CourtSim.P_PRESS_FX
			|| sim.phase == CourtSim.P_BAND;
		CourtScript.Line ln = sim.line();
		if (ln != null) {
			name = ln.speaker().equals("-") ? "" : ln.speaker();
			full = ln.text();
		} else if (testimony) {
			CourtScript.Case c = sim.currentCase();
			name = c == null ? "" : c.witness;
			full = sim.statement();
			color = GREEN;
		} else if (sim.phase == CourtSim.P_PICK) {
			name = "シャロン";
			full = "犯人は……「" + sim.script().candidateNames.get(sim.sel) + "」です！";
		} else if (sim.phase == CourtSim.P_MISS) {
			name = "";
			full = "";
		}
		if (!name.isEmpty()) {
			int nw = font.width(name) + 20;
			g.fill(22, 190, 22 + nw, 204, 0xFFFFFFFF);
			g.fill(23, 191, 21 + nw, 204, 0xFF3C2878);
			Draw.text(g, font, name, 32, 193, WHITE, 1.0f);
		}
		boolean show = sim.phase != CourtSim.P_BAND;
		if (!full.isEmpty() && show) {
			boolean full2 = sim.phase == CourtSim.P_PICK;
			List<String> lines = Draw.wrap(font, full, 350);
			int rem = full2 ? full.length() : sim.chars;
			for (int i = 0; i < lines.size() && i < 4; i++) {
				String l = lines.get(i);
				int n = Math.min(l.length(), Math.max(0, rem));
				rem -= l.length();
				if (n > 0) Draw.text(g, font, l.substring(0, n), 30, 211 + i * 13.5f, color, 1.2f);
				if (rem <= 0) break;
			}
		}
		boolean done = sim.phase == CourtSim.P_DIALOGUE ? ln != null && sim.chars >= ln.text().length() : sim.typingDone(full);
		if (testimony && sim.phase != CourtSim.P_BAND) {
			Draw.text(g, font, "◀", 404, 245, WHITE, 1.0f);
			Draw.text(g, font, (sim.stmt + 1) + "/" + sim.statementCount(), 420, 245, 0xFFC8D2FF, 1.0f);
			Draw.text(g, font, "▶", 448, 245, WHITE, 1.0f);
			int hold = sim.okHoldTicks();
			if (hold > 3) {
				int gw = 88;
				g.fill(30, 247, 30 + gw + 2, 255, 0xFFFFFFFF);
				g.fill(31, 248, 30 + gw + 1, 254, 0xFF14183C);
				g.fill(31, 248, 31 + Math.min(gw, hold * gw / CourtSim.HOLD_TICKS), 254, GOLD);
				Draw.text(g, font, "つきつける", 124, 246, 0xFFFFDC78, 0.9f);
			}
		} else if (done && ln != null && ((int) (tt / 8)) % 2 == 0) {
			Draw.text(g, font, "▼", 446, 246, WHITE, 1.0f);
		}
	}

	// ---------- 帯・ファイル・吹き出し ----------

	private static float easeOutBack(float x) {
		float c1 = 1.70158f, c3 = c1 + 1f;
		float k = x - 1f;
		return 1f + c3 * k * k * k + c1 * k * k;
	}

	private void drawBand(GuiGraphicsExtractor g, Font font, float tt) {
		int tm = sim.timer;
		float slide;
		if (tm < 10) slide = (1f - tm / 10f) * (1f - tm / 10f) * 480f;
		else if (tm > CourtSim.BAND_TICKS - 10) {
			float k = (tm - (CourtSim.BAND_TICKS - 10)) / 10f;
			slide = -k * k * 480f;
		} else slide = 0f;
		g.fill(0, 0, W, H, 0x78000000);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(slide, 0);
		g.fill(0, 100, W, 150, 0xEB0A081E);
		g.fill(0, 98, W, 101, GOLD);
		g.fill(0, 149, W, 152, GOLD);
		g.fill(0, 101, W, 103, 0xFF8A6A1E);
		float pop = 0.92f + 0.08f * (float) Math.sin(tt * 0.5f);
		Draw.centered(g, font, "〜 証言開始 〜", 240, 108, WHITE, 2.8f * pop);
		pose.popMatrix();
		CourtScript.Case c = sim.currentCase();
		if (c != null && slide == 0f) Draw.centered(g, font, c.title, 240, 158, 0xFFFFE6A0, 1.1f);
	}

	private void drawFile(GuiGraphicsExtractor g, Font font, float tt) {
		g.fill(0, 0, W, H, 0xA0000000);
		g.fill(50, 24, 430, 196, 0xFA161A42);
		g.fill(50, 24, 430, 28, GOLD);
		g.fill(50, 192, 430, 196, 0xFF0C0E2A);
		Draw.text(g, font, "証拠ファイル", 60, 31, 0xFFFFDC78, 1.1f);
		Draw.text(g, font, "つきつける証拠をえらぼう", 262, 33, 0xFFC8D2FF, 0.85f);
		List<Integer> ev = sim.evidence();
		int n = ev.size();
		int totalW = n * 72 - 8;
		int x0 = 240 - totalW / 2;
		for (int i = 0; i < n; i++) {
			int num = ev.get(i);
			boolean sel = i == sim.fileIdx;
			int x = x0 + i * 72;
			int yy = 50 - (sel ? (int) (Math.sin(tt * 0.3f) * 2 + 3) : 0);
			g.fill(x, yy, x + 64, yy + 64, sel ? GOLD : 0xFF46508C);
			g.fill(x + 2, yy + 2, x + 62, yy + 62, sel ? 0xFF2C3470 : 0xFF283068);
			Art.Tex t = Art.get("mystery/ev_" + num);
			if (t != null) img(g, t, x + 16, yy + 8, 32, 32, WHITE);
			else {
				g.fill(x + 16, yy + 8, x + 48, yy + 40, 0xFF6C78B8);
				Draw.centered(g, font, String.valueOf(num), x + 32, yy + 18, WHITE, 1.6f);
			}
			Draw.centered(g, font, Evidence.shortName(num), x + 32, yy + 46, WHITE, 0.85f);
		}
		int cur = ev.get(Math.min(sim.fileIdx, n - 1));
		g.fill(60, 124, 420, 188, 0xFF0E1230);
		g.fill(60, 124, 420, 125, 0xFF46508C);
		Draw.text(g, font, Evidence.name(cur, sim.dish), 68, 128, 0xFFFFDC78, 1.1f);
		List<String> lines = Draw.wrap(font, Evidence.text(cur, sim.dish, sim.clones, sim.seen, sim.gateLog), 330);
		for (int i = 0; i < lines.size() && i < 3; i++) Draw.text(g, font, lines.get(i), 68, 141 + i * 11, WHITE, 0.95f);
		Draw.text(g, font, "◀ ▶ : えらぶ    Z : つきつける    X / C : もどる", 68, 177, 0xFFB4BEF0, 0.85f);
	}

	private void drawPressFx(GuiGraphicsExtractor g, Font font, float tt) {
		float p = easeOutBack(Math.min(1f, sim.timer / 7f));
		float fade = sim.timer > CourtSim.PRESS_TICKS - 6 ? (CourtSim.PRESS_TICKS - sim.timer) / 6f : 1f;
		int a = (int) (Math.max(0f, fade) * 255) << 24;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(240, 84);
		pose.scale(p, p);
		Art.Tex b = Art.get("mystery/burst");
		if (b != null) img(g, b, -110, -52, 220, 104, a | 0xFFFFFF);
		else g.fill(-100, -26, 100, 26, a | 0xFFFFFF);
		Draw.centered(g, font, "ゆさぶる！", 0, -12, a | 0x2B5FD9, 2.6f);
		pose.popMatrix();
	}

	private void drawMiss(GuiGraphicsExtractor g, Font font, float tt) {
		int tm = sim.timer;
		float p = easeOutBack(Math.min(1f, tm / 6f));
		float fade = tm > CourtSim.MISS_TICKS - 8 ? (CourtSim.MISS_TICKS - tm) / 8f : 1f;
		int a = (int) (Math.max(0f, fade) * 255) << 24;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(240, 98);
		pose.scale(p, p);
		g.fill(-120, -20, 120, 20, ((int) (Math.max(0f, fade) * 220) << 24) | 0x1A0A14);
		g.fill(-120, -22, 120, -19, a | 0xE23A3A);
		g.fill(-120, 19, 120, 22, a | 0xE23A3A);
		Draw.centered(g, font, "ミス！", 0, -13, a | 0xFF6A5A, 2.6f);
		pose.popMatrix();
	}

	private void outlined(GuiGraphicsExtractor g, Font font, String s, float cx, float y, int main, int edge, float scale) {
		float o = Math.max(1f, scale * 0.45f);
		for (int[] d : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, 1}, {-1, 1}, {1, -1}}) {
			Draw.text(g, font, s, cx - font.width(s) * scale / 2f + d[0] * o, y + d[1] * o, edge, scale);
		}
		Draw.centered(g, font, s, cx, y, main, scale);
	}

	private void drawCutin(GuiGraphicsExtractor g, Font font, float tt) {
		int tm = sim.timer;
		String key = sim.cutKind == 1 ? "chibi_normal" : sim.witKey;
		portrait(g, font, key, 300, 270, 250, 0xFF426CA8, WHITE);
		g.fill(0, 0, W, H, 0xAAFFF6D6);
		Art.Tex f = Art.get("mystery/focus_" + ((tm / 2) % 2 == 0 ? "a" : "b"));
		if (f != null) img(g, f, 0, 0, W, H, WHITE);
		else for (int i = 0; i < 16; i++) g.fill(i * 30, 0, i * 30 + 4, H, 0x3C2258);
		portrait(g, font, sim.cutKind == 1 ? "detective_point" : "detective_point", 56, 270, 190, 0xFFBE466E, WHITE);
		float p = easeOutBack(Math.min(1f, tm / 8f));
		float cx = 262f, cy = 112f;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx, cy);
		float wob = tm < 8 ? 0f : (float) Math.sin(tt * 0.9f) * 0.012f;
		pose.scale(p * (1f + wob), p * (1f - wob));
		Art.Tex b = Art.get("mystery/burst");
		if (b != null) img(g, b, -190, -95, 380, 190, WHITE);
		else g.fill(-170, -60, 170, 60, WHITE);
		String txt = sim.cutKind == 1 ? "犯人は、キミだ！" : "ちょっと待った！";
		float sc = Math.min(3.6f, 280f / Math.max(1, font.width(txt)));
		outlined(g, font, txt, 0, -sc * 4.5f, 0xFFD42834, 0xFF2A1E4A, sc);
		pose.popMatrix();
		drawLife(g, font);
	}

	private void drawPick(GuiGraphicsExtractor g, Font font, float tt) {
		CourtScript sc = sim.script();
		int n = sc.candidateNames.size();
		int[] cols = {0xFF787AA0, 0xFF426CA8, 0xFFA8783C, 0xFF46966E, 0xFFD2964A};
		boolean active = sim.phase == CourtSim.P_PICK || sim.phase == CourtSim.P_MISS;
		for (int i = 0; i < n; i++) {
			float cx = 56 + i * 92;
			boolean sel = active && i == sim.sel;
			float bottom = sel ? 164 : 170;
			int tint = sel || !active ? WHITE : 0xFF9090A0;
			portrait(g, font, sc.candidatePortraits.get(i), cx, bottom, 120, cols[i % cols.length], tint);
			if (sel) {
				g.fill((int) cx - 40, 38, (int) cx + 40, 41, GOLD);
				g.fill((int) cx - 40, 168, (int) cx + 40, 171, GOLD);
			}
			Draw.centered(g, font, sc.candidateNames.get(i), cx, 176, sel ? 0xFFFFDC78 : 0xFFC8CCE0, 0.9f);
		}
		drawLife(g, font);
		drawRibbon(g, font);
		drawWindow(g, font, tt);
		drawHelp(g, font);
	}

	private void drawEscape(GuiGraphicsExtractor g, Font font, float tt) {
		int tm = sim.timer;
		float sx = 240f + tm * tm * 0.09f;
		stand(g);
		portrait(g, font, "chibi_cry", sx, 190, 196, 0xFFD2964A, WHITE);
		portrait(g, font, sim.detKey, 62, 190, 104, 0xFFBE466E, WHITE);
		defense(g);
		drawLife(g, font);
		if (tm > 8) {
			float p = easeOutBack(Math.min(1f, (tm - 8) / 8f));
			Art.Tex f = Art.get("mystery/focus_" + ((tm / 2) % 2 == 0 ? "a" : "b"));
			if (f != null) img(g, f, 0, 0, W, H, 0xA0FFFFFF);
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(240, 102);
			pose.scale(p, p);
			g.fill(-W / 2, -26, W / 2, 30, 0xD00A081E);
			g.fill(-W / 2, -28, W / 2, -25, 0xFFE23A3A);
			g.fill(-W / 2, 29, W / 2, 32, 0xFFE23A3A);
			outlined(g, font, sim.script().escapeText, 0, -20, 0xFFFFE05A, 0xFF2A1E4A, 4.2f);
			pose.popMatrix();
		}
	}

	private void drawOver(GuiGraphicsExtractor g, Font font, int w, int h, float s, float ox, float oy) {
		int tm = sim.timer;
		float k = Math.min(1f, tm / 30f);
		g.fill(0, 0, w, h, ((int) (k * 235) << 24) | 0x05030C);
		if (tm < 14) return;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(ox, oy);
		pose.scale(s, s);
		float p = easeOutBack(Math.min(1f, (tm - 14) / 14f));
		pose.translate(240, 104);
		pose.scale(p, p);
		Draw.centered(g, font, "GAME OVER", 0, -20, 0xFFE23A3A, 5.0f);
		pose.popMatrix();
		if (tm > 50) {
			pose.pushMatrix();
			pose.translate(ox, oy);
			pose.scale(s, s);
			Draw.centered(g, font, "ライフがなくなった…もう一度、この証言から！", 240, 168, 0xFFC8CCE0, 1.1f);
			pose.popMatrix();
		}
	}
}
