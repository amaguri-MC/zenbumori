package amaguri.zenbumori.story.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.SkinPortrait;
import amaguri.zenbumori.client.game.GameView;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** ノベル画面（恋愛ノベル風）。sim を読むだけ。仮想 480×270 に描く。 */
public final class NovelView implements GameView {
	private static final int GOLD = 0xFFE8CF8A;
	private static final int GOLD_DARK = 0xFF8A6A2A;
	private static final int NAVY = 0xC8121A33;
	private static final int[] SLOT_X = {112, 240, 368};

	private final NovelSim sim;
	private int lastShown;
	private int lastCursor;
	private boolean lastAuto;
	private boolean lastLog;
	private boolean lastPicked;
	private String lastText = "";

	public NovelView(NovelSim sim) {
		this.sim = sim;
	}

	@Override
	public void afterTick() {
		for (Object[] s : sim.drainSfx()) V.sfx((String) s[0], (Float) s[1]);
		if (sim.text() != lastText) {
			lastText = sim.text();
			lastShown = 0;
		}
		if (sim.typing() && sim.shown() != lastShown) {
			if (sim.shown() % 2 == 0 && !sim.skipping()) V.sfx("minecraft:block.note_block.hat", 1.7f, 0.25f);
			lastShown = sim.shown();
		}
		if (sim.choosing() && !sim.picked() && sim.cursor() != lastCursor) V.sfx("minecraft:block.note_block.pling", 1.4f, 0.6f);
		lastCursor = sim.cursor();
		if (sim.picked() && !lastPicked) V.sfx("minecraft:entity.experience_orb.pickup", 1.2f, 0.7f);
		lastPicked = sim.picked();
		if (sim.auto() != lastAuto || sim.logOpen() != lastLog) V.sfx("minecraft:ui.button.click", 1.2f, 0.7f);
		lastAuto = sim.auto();
		lastLog = sim.logOpen();
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		V.begin(g, w, h);
		float t = sim.tickCount() + partial;
		// 揺れ
		float dx = 0, dy = 0;
		if (sim.shake() > 0) {
			float k = sim.shake() / (float) NovelSim.SHAKE_TICKS;
			dx = (float) Math.sin(t * 2.7f) * 7f * k;
			dy = (float) Math.cos(t * 3.3f) * 5f * k;
		}
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(dx, dy);
		drawBg(g, font);
		for (int s = 0; s < NovelSim.SLOTS; s++) drawSprite(g, font, s);
		drawWindow(g, font, t);
		if (sim.howto().isEmpty() && sim.tickCount() > 20) V.goalLine(g, font, sim.name() + " の きもちに こたえよう", V.W - 8, 4);
		if (sim.choosing()) drawChoices(g, font, t);
		pose.popMatrix();
		if (sim.flash() > 0) g.fill(0, 0, V.W, V.H, V.argb(sim.flash(), 0xFFFFFF));
		if (!sim.howto().isEmpty()) {
			V.howto(g, font, "恋愛ノベル", new String[] {
				"Z / Space   文を すすめる（表示中は 全文を だす）",
				"W / S        選択肢を えらぶ     Z  けってい",
				"C  オート    V  おしている間 スキップ    X  ログ"},
				sim.name() + " の こくはくに こたえよう",
				"選んだ 選択肢で " + sim.name() + " の へんじが かわるよ", sim.howtoTicks());
		}
		if (sim.logOpen()) drawLog(g, font);
		if (sim.ending()) g.fill(0, 0, V.W, V.H, V.argb(sim.endFade(), 0x000000));
		V.end(g);
	}

	private void drawBg(GuiGraphicsExtractor g, Font font) {
		g.fill(-20, -20, V.W + 20, V.H + 20, 0xFF000000);
		float f = sim.bgFade();
		if (f < 1f) drawBgOne(g, font, sim.prevBg(), 1f);
		drawBgOne(g, font, sim.bg(), f);
	}

	private void drawBgOne(GuiGraphicsExtractor g, Font font, String name, float a) {
		if (name == null || name.equals("none")) {
			if (a < 1f) g.fill(0, 0, V.W, V.H, V.argb(a, 0x000000));
			return;
		}
		Art.Tex t = Art.get("novel/" + name);
		if (t != null) {
			// 揺れで端が見えないよう少し大きく
			V.cover(g, t, -8, -6, V.W + 16, V.H + 12, V.argb(a, 0xFFFFFF));
		} else {
			// 画像が無い間：場面ごとの色の上下グラデーションだけ
			int[] c = bgColors(name);
			g.fillGradient(0, 0, V.W, V.H, V.argb(a, c[0]), V.argb(a, c[1]));
		}
	}

	private static int[] bgColors(String name) {
		String n = name.startsWith("bg_") ? name.substring(3) : name;
		return switch (n) {
			case "farm" -> new int[] {0x6EC0F0, 0x4C9A3C};
			case "sunset" -> new int[] {0x5A3A8A, 0xF09A4A};
			case "mansion" -> new int[] {0x141C3C, 0x050508};
			case "final_room" -> new int[] {0x2A1030, 0x080410};
			case "court" -> new int[] {0x6A4A2A, 0x2A1A0E};
			case "ending" -> new int[] {0xF0C8A0, 0x8AB0E0};
			default -> new int[] {0x3A2A5A, 0x1A1A2A};
		};
	}

	private void drawSprite(GuiGraphicsExtractor g, Font font, int s) {
		String old = sim.oldSlotName(s);
		if (old != null) drawSpriteOne(g, font, s, old, sim.oldSlotAlpha(s), false);
		String cur = sim.slotName(s);
		if (cur != null) drawSpriteOne(g, font, s, cur, sim.slotAlpha(s), sim.dim(s));
	}

	private void drawSpriteOne(GuiGraphicsExtractor g, Font font, int s, String name, float a, boolean dim) {
		float ease = 1f - (1f - a) * (1f - a);
		// 画像の実寸に関係なく、高さは画面の約 80% に固定（縦横比は画像に合わせる。仮は 64×96）
		int sh = Math.round(V.H * 0.8f);
		Art.Tex t = Art.get("novel/" + name);
		// 表情差分が無ければ同じ人物の _normal で代用（1 枚だけ入れても全場面に出る）
		if (t == null && name.contains("_")) t = Art.get("novel/" + name.substring(0, name.indexOf('_')) + "_normal");
		int sw = t != null && t.h() > 0 ? Math.round(sh * t.w() / (float) t.h()) : Math.round(sh * 2f / 3f);
		int x = SLOT_X[s] - sw / 2;
		int y = V.H - sh + Math.round((1f - ease) * 12f);
		int rgb = dim ? 0x8C8C9C : 0xFFFFFF;
		if (t != null) {
			V.img(g, t, x, y, sw, sh, V.argb(ease, rgb));
		} else {
			// 画像が無い間：スキンを貼った全身
			SkinPortrait.standing(g, name, SLOT_X[s], y + sh, sh);
		}
	}

	private void drawWindow(GuiGraphicsExtractor g, Font font, float t) {
		int wx = 14, wy = 186, ww = 452, wh = 76;
		boolean hasText = !sim.text().isEmpty();
		// 本文窓
		V.frame(g, wx, wy, ww, wh, NAVY, GOLD, GOLD_DARK);
		g.fillGradient(wx + 3, wy + 3, wx + ww - 3, wy + 22, 0x30FFFFFF, 0x00FFFFFF);
		// 名前欄
		String sp = sim.speaker();
		if (hasText && !sp.isEmpty()) {
			int nw = Math.max(72, font.width(sp) + 28);
			V.frame(g, wx + 12, wy - 15, nw, 22, 0xE01A2444, GOLD, GOLD_DARK);
			g.fill(wx + 18, wy - 8, wx + 21, wy - 5, GOLD);
			g.fill(wx + 12 + nw - 9, wy - 8, wx + 12 + nw - 6, wy - 5, GOLD);
			V.textC(g, font, sp, wx + 12 + nw / 2, wy - 8, 0xFFFFFFFF);
		}
		// 本文
		if (hasText && !sim.choosing()) {
			List<String> lines = wrapText(font, sim.text(), 410);
			int left = sim.shown();
			int ty = wy + 12;
			for (String ln : lines) {
				int n = ln.codePointCount(0, ln.length());
				int take = Math.min(n, left);
				if (take > 0) {
					String part = ln.substring(0, ln.offsetByCodePoints(0, take));
					V.text(g, font, part, wx + 20, ty, 0xFFFFFFFF);
				}
				left -= n;
				ty += 15;
				if (left <= 0) break;
			}
		}
		// ▼
		if (sim.pageEnd() && !sim.choosing()) {
			if (((int) (t / 9)) % 2 == 0) {
				int bob = (int) Math.round(Math.sin(t * 0.3) * 1.5);
				V.arrowDown(g, wx + ww - 26, wy + wh - 20 + bob, 5, GOLD);
			}
		}
		// 操作説明
		V.text(g, font, "Z:すすむ  C:オート  V:おしてスキップ  X:ログ", wx + 20, wy + wh - 13, 0x88FFFFFF);
		// ボタン
		String[] names = {"AUTO", "SKIP", "LOG"};
		boolean[] on = {sim.auto(), sim.skipping(), sim.logOpen()};
		for (int i = 0; i < 3; i++) {
			int bx = wx + ww - 3 * 44 - 2 * 4 + i * 48 - 8;
			int by = wy - 16;
			if (on[i]) {
				g.fill(bx - 1, by - 1, bx + 45, by + 15, GOLD);
				g.fill(bx, by, bx + 44, by + 14, 0xFFE8B84A);
				V.textC(g, font, names[i], bx + 22, by + 3, 0xFF2A1A08);
			} else {
				g.fill(bx - 1, by - 1, bx + 45, by + 15, GOLD_DARK);
				g.fill(bx, by, bx + 44, by + 14, 0xB0141C38);
				V.textC(g, font, names[i], bx + 22, by + 3, 0xFFD8D0B8);
			}
		}
	}

	private void drawChoices(GuiGraphicsExtractor g, Font font, float t) {
		g.fill(0, 0, V.W, V.H - 84, 0x66000000);
		List<String> opts = sim.options();
		int n = opts.size();
		int bw = 330, bh = 28, gap = 9;
		int total = n * bh + (n - 1) * gap;
		int top = (V.H - 84 - total) / 2;
		int x = (V.W - bw) / 2;
		for (int i = 0; i < n; i++) {
			int y = top + i * (bh + gap);
			boolean sel = i == sim.cursor();
			boolean picked = sim.picked();
			if (picked && !sel) {
				continue;
			}
			if (sel) {
				boolean blink = picked && (sim.cursorAnim() / 2) % 2 == 0;
				int c1 = blink ? 0xFFFFFFFF : 0xF0FFE9A8;
				int c2 = blink ? 0xFFFFF0C8 : 0xF0E0A848;
				g.fill(x - 2, y - 2, x + bw + 2, y + bh + 2, GOLD_DARK);
				g.fillGradient(x, y, x + bw, y + bh, c1, c2);
				V.textC(g, font, opts.get(i), x + bw / 2, y + 10, 0xFF2A1A08);
				int bob = picked ? 0 : (int) Math.round(Math.sin(t * 0.35) * 3);
				V.arrowRight(g, x + 10 + bob, y + 8, 6, 0xFF8A3A1A);
			} else {
				g.fill(x - 1, y - 1, x + bw + 1, y + bh + 1, 0xFF7C84A8);
				g.fillGradient(x, y, x + bw, y + bh, 0xD0222C52, 0xD0141A38);
				V.textC(g, font, opts.get(i), x + bw / 2, y + 10, 0xFFE8E8F0);
			}
		}
		if (!sim.picked()) V.textC(g, font, "W/S:えらぶ   Z:けってい", V.W / 2, top + total + 10, 0xAAFFFFFF);
	}

	private void drawLog(GuiGraphicsExtractor g, Font font) {
		g.fill(0, 0, V.W, V.H, 0xE0080A18);
		V.frame(g, 20, 14, V.W - 40, V.H - 40, 0x00000000, GOLD, GOLD_DARK);
		V.text(g, font, "ログ", 34, 22, GOLD);
		g.fill(34, 34, V.W - 34, 35, GOLD_DARK);
		List<NovelSim.LogEntry> log = sim.log();
		int bottom = V.H - 36;
		int y = bottom;
		int idx = log.size() - 1 - sim.logScroll();
		while (idx >= 0 && y > 40) {
			NovelSim.LogEntry e = log.get(idx);
			List<String> lines = wrapText(font, e.text(), 370);
			int hh = lines.size() * 12 + 4;
			y -= hh;
			if (y < 38) break;
			if (!e.name().isEmpty()) V.text(g, font, e.name(), 34, y, GOLD);
			int ly = y;
			for (String ln : lines) {
				V.text(g, font, ln, 96, ly, 0xFFFFFFFF);
				ly += 12;
			}
			idx--;
		}
		V.textC(g, font, "W/S:スクロール   X/Z:とじる", V.W / 2, V.H - 18, 0xAAFFFFFF);
	}

	/** 1 文字ずつの折り返し（\n 対応）。 */
	static List<String> wrapText(Font font, String s, int maxW) {
		List<String> out = new ArrayList<>();
		for (String para : s.split("\n", -1)) {
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < para.length(); ) {
				int cp = para.codePointAt(i);
				String ch = new String(Character.toChars(cp));
				if (b.length() > 0 && font.width(b + ch) > maxW) {
					out.add(b.toString());
					b.setLength(0);
				}
				b.append(ch);
				i += Character.charCount(cp);
			}
			out.add(b.toString());
		}
		return out;
	}
}
