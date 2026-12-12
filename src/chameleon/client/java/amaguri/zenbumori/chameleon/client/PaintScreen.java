package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.Zenbumori;
import amaguri.zenbumori.chameleon.BodyNet;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Hud;
import amaguri.zenbumori.client.Sfx;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * お絵描き画面（体の展開図に色を塗る）。配置は agent/tasks/chameleon/mock/paint_mock.py と同じ式。
 * 左：道具（筆 3 段・塗りつぶし・もどす）、中：部位ごとの展開図、右：回る立体プレビュー・パレット（スポイト 8 + きほん 8）。
 * HUD が上に透けないよう ChameleonHudMixin で止める（中核の HudMixin と同じやり方）。
 */
public class PaintScreen extends Screen {
	static final int BG = 0xFF1A1226, STRIPE = 0xFF211833, INK = 0xFF0E0A14, PANEL = 0xFF2B2040, PANEL_HI = 0xFF3A2C55;
	static final int PINK = 0xFFFF4F9A, YELLOW = 0xFFFFD23F, MINT = 0xFF3FE0C5, CREAM = 0xFFFFF4E0, GRID = 0x30000000;
	private static final Identifier PREVIEW_ID = Zenbumori.id("dynamic/chameleon_preview");
	private static final int PREVIEW_N = 128;
	/** 体の展開図の並び（左から：部位番号）。行 1 頭、行 2 右腕・胴・左腕、行 3 右脚・左脚。 */
	private static final String[] TOOL_LABELS = {"ほそ", "ふつう", "ふと", "ぬりつぶし", "もどす"};

	// 配置
	private int top, bot, railX = 6, railW = 38, rp = 136, rx, nx0, nx1, ny0, ny1, s = 3;
	private final int[] netX = new int[6], netY = new int[6];
	private int pvX, pvY, pvW, pvH, palY1, palY2, sw, curY;
	private static final int LH = 10, G = 6, G2 = 3;

	// プレビュー
	private final BodyRaster raster = new BodyRaster(PREVIEW_N);
	private DynamicTexture previewTex;
	private float yawOffset = 0;
	private boolean dragPreview = false;
	private final long openMs = System.currentTimeMillis();

	// 筆
	private boolean painting = false;
	private double lastMx, lastMy;

	public PaintScreen() {
		super(Component.literal("からだを ぬろう"));
	}

	@Override
	protected void init() {
		layout();
		if (previewTex == null) {
			NativeImage img = new NativeImage(PREVIEW_N, PREVIEW_N, true);
			try {
				previewTex = new DynamicTexture(() -> "zenbumori chameleon preview", img);
				minecraft.getTextureManager().register(PREVIEW_ID, previewTex);
			} catch (RuntimeException e) {
				img.close();
				previewTex = null;
			}
		}
	}

	private void layout() {
		int W = width, H = height;
		top = 26;
		bot = H - 14;
		rx = W - rp - 6;
		nx0 = railX + railW + 8;
		nx1 = rx - 8;
		ny0 = top + 4;
		ny1 = bot - 4;
		s = Math.max(1, Math.min((nx1 - nx0 - 2 * G - 8) / 56, (ny1 - ny0 - 3 * LH - 2 * G2 - 6) / 48));
		int cx = (nx0 + nx1) / 2;
		int totalH = 3 * LH + 48 * s + 2 * G2;
		int y1 = ny0 + (ny1 - ny0 - totalH) / 2 + LH;
		int y2 = y1 + 16 * s + G2 + LH;
		int y3 = y2 + 16 * s + G2 + LH;
		netX[0] = cx - 16 * s;
		netY[0] = y1;
		netX[2] = cx - 12 * s - G - 16 * s;
		netY[2] = y2;
		netX[1] = cx - 12 * s;
		netY[1] = y2;
		netX[3] = cx + 12 * s + G;
		netY[3] = y2;
		netX[4] = cx - 16 * s - G / 2;
		netY[4] = y3;
		netX[5] = cx + G / 2;
		netY[5] = y3;
		pvX = rx;
		pvY = top + 4;
		pvW = rp;
		pvH = Math.max(40, Math.min(rp, bot - top - 96));
		sw = (rp - 7 * 2) / 8;
		palY1 = pvY + pvH + 4 + 9;
		palY2 = palY1 + sw + 4 + 9;
		curY = palY2 + sw + 4;
	}

	// ================= 描画 =================

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
		long now = System.currentTimeMillis();
		int W = width, H = height;
		// 背景：斜めのしま
		g.fill(0, 0, W, H, BG);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(W / 2f, H / 2f);
		pose.rotate((float) Math.toRadians(-35));
		float shift = (now % 4000) / 4000f * 14f;
		int diag = W + H;
		for (int i = -diag / 14 - 1; i <= diag / 14 + 1; i++) {
			int x = (int) (i * 14 + shift);
			g.fill(x, -diag, x + 6, diag, STRIPE);
		}
		pose.popMatrix();

		drawTopBar(g, now);
		drawRail(g, mx, my);
		drawNets(g, mx, my);
		drawPreview(g, now);
		drawPalette(g, mx, my);

		// 下の帯：操作説明
		g.fill(0, bot, W, H, INK);
		Draw.text(g, font, "左：ぬる　右：この体の色をひろう　1/2/3：太さ　F：ぬりつぶし　Z：もどす　ESC/G：とじる（とじて V でまわりの色をひろう）", 6, bot + 3, 0xFFCFC6E0, 0.75f);
		// 残り 10 秒：赤く点滅
		if (ChameleonClient.left <= 200 && (now / 250) % 2 == 0) {
			g.fill(0, 0, W, 2, 0xC0FF3355);
			g.fill(0, H - 2, W, H, 0xC0FF3355);
			g.fill(0, 0, 2, H, 0xC0FF3355);
			g.fill(W - 2, 0, W, H, 0xC0FF3355);
		}
		Hud.drawTelop(g, font, W, H);
	}

	private void drawTopBar(GuiGraphicsExtractor g, long now) {
		int W = width;
		g.fill(0, 0, W, top, INK);
		g.fill(0, top - 2, W, top, PINK);
		// 題のステッカー（少し傾ける）
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(8 + 50, 4 + 9);
		pose.rotate((float) Math.toRadians(-3 + Math.sin(now / 600.0) * 0.8));
		g.fill(-50 + 2, -9 + 2, 50 + 2, 9 + 2, 0xFF7A2A55);
		g.fill(-50, -9, 50, 9, YELLOW);
		g.text(font, "からだを ぬろう！", -font.width("からだを ぬろう！") / 2, -4, INK, false);
		pose.popMatrix();
		// タイマー
		int secs = (int) Math.ceil(ChameleonClient.left / 20.0);
		int cx = W / 2;
		boolean hurry = secs <= 10;
		g.fill(cx - 24, 0, cx + 24, 32, INK);
		g.fill(cx - 22, 2, cx + 22, 30, hurry ? 0xFFE0203C : PINK);
		float frac = (ChameleonClient.left % 20) / 20f;
		float pop = Pop.pulse(1f - frac);
		Pop.number(g, font, Integer.toString(Math.max(0, secs)), cx, 5, 2.4f * (1f + 0.25f * pop), CREAM, INK);
		Draw.text(g, font, "のこり", cx - 52, 9, 0xFFCFC6E0, 0.8f);
		// 右：スポイトの案内
		String hint = "V：まわりの色をひろう";
		Draw.text(g, font, hint, W - font.width(hint) - 10, 9, MINT, 1f);
	}

	private void drawRail(GuiGraphicsExtractor g, int mx, int my) {
		int by = top + 6;
		for (int i = 0; i < 5; i++) {
			boolean sel = (i < 3 && !PaintState.fillTool && PaintState.brush == i) || (i == 3 && PaintState.fillTool);
			boolean hover = mx >= railX && mx < railX + railW && my >= by && my < by + 30;
			boolean disabled = i == 4 && !PaintState.canUndo();
			int bg = sel ? PINK : hover ? PANEL_HI : PANEL;
			g.fill(railX, by, railX + railW, by + 30, bg);
			g.fill(railX, by + 28, railX + railW, by + 30, INK);
			int ic = disabled ? 0xFF6A6080 : CREAM;
			int icx = railX + railW / 2;
			if (i < 3) {
				int r = i + 1;
				g.fill(icx - r, by + 10 - r, icx + r, by + 10 + r, ic);
			} else if (i == 3) {
				g.fill(icx - 6, by + 5, icx + 6, by + 15, ic);
				g.fill(icx - 4, by + 7, icx + 4, by + 13, MINT);
			} else {
				Draw.centered(g, font, "↶", icx, by + 5, ic, 1.2f);
			}
			Draw.centered(g, font, TOOL_LABELS[i], icx, by + 19, ic, 0.6f);
			by += 34;
		}
	}

	private void drawNets(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(nx0, ny0, nx1, ny1, PANEL);
		g.fill(nx0, ny1 - 2, nx1, ny1, INK);
		int[] px = PaintState.mine;
		int hover = texelAt(mx, my);
		for (int p = 0; p < 6; p++) {
			int[] nr = BodyNet.netRect(p);
			int ox = netX[p], oy = netY[p];
			Draw.text(g, font, BodyNet.PART_NAMES[p], ox, oy - LH + 1, CREAM, 0.8f);
			// 影
			g.fill(ox + 2, oy + 2 + 0, ox + nr[2] * s + 2, oy + nr[3] * s + 2, 0x60000000);
			for (int f = 0; f < 6; f++) {
				int[] r = BodyNet.rect(p, f);
				int fx = ox + (r[0] - nr[0]) * s, fy = oy + (r[1] - nr[1]) * s;
				for (int j = 0; j < r[3]; j++) {
					for (int i = 0; i < r[2]; i++) {
						int c = px[(r[1] + j) * 64 + r[0] + i];
						g.fill(fx + i * s, fy + j * s, fx + (i + 1) * s, fy + (j + 1) * s, 0xFF000000 | c);
					}
				}
				// 面の境目
				g.fill(fx, fy, fx + r[2] * s, fy + 1, 0x70241A33);
				g.fill(fx, fy, fx + 1, fy + r[3] * s, 0x70241A33);
				if (f == 3) g.fill(fx, fy + r[3] * s - 2, fx + r[2] * s, fy + r[3] * s, PINK);
			}
		}
		// 筆の当たる所
		if (hover >= 0) {
			int hx = hover % 64, hy = hover / 64;
			int face = BodyNet.faceAt(hx, hy);
			int part = face / BodyNet.FACES;
			if (PaintState.fillTool) {
				int[] r = BodyNet.rect(part, face % BodyNet.FACES);
				int[] nr = BodyNet.netRect(part);
				int fx = netX[part] + (r[0] - nr[0]) * s, fy = netY[part] + (r[1] - nr[1]) * s;
				g.outline(fx - 1, fy - 1, r[2] * s + 2, r[3] * s + 2, YELLOW);
			} else {
				int rad = PaintState.brush;
				int[] nr = BodyNet.netRect(part);
				for (int dy = -rad; dy <= rad; dy++) {
					for (int dx = -rad; dx <= rad; dx++) {
						if (dx * dx + dy * dy > rad * rad + rad) continue;
						int f2 = BodyNet.faceAt(hx + dx, hy + dy);
						if (f2 < 0 || f2 / BodyNet.FACES != part) continue;
						int sx = netX[part] + (hx + dx - nr[0]) * s, sy = netY[part] + (hy + dy - nr[1]) * s;
						g.fill(sx, sy, sx + s, sy + s, (PaintState.color & 0xFFFFFF) | 0xA0000000);
					}
				}
			}
			String label = BodyNet.PART_NAMES[part] + "・" + BodyNet.FACE_NAMES[face % BodyNet.FACES];
			int lw = (int) (font.width(label) * 0.8f) + 8;
			g.fill(nx0 + 4, ny1 - 14, nx0 + 4 + lw, ny1 - 3, INK);
			Draw.text(g, font, label, nx0 + 8, ny1 - 12, YELLOW, 0.8f);
		}
	}

	private void drawPreview(GuiGraphicsExtractor g, long now) {
		g.fill(pvX, pvY, pvX + pvW, pvY + pvH, PANEL_HI);
		g.fill(pvX, pvY + pvH - 2, pvX + pvW, pvY + pvH, INK);
		// 床の丸い影
		int cx = pvX + pvW / 2, fy = pvY + pvH - 12;
		for (int k = 0; k < 4; k++) g.fill(cx - 26 + k * 4, fy - 2 + k, cx + 26 - k * 4, fy + 3 - k, 0x30000000);
		if (previewTex != null) {
			float yaw = dragPreview ? yawOffset : yawOffset + (now - openMs) / 1000f * 40f;
			raster.render(PaintState.mine, yaw, 14f, ChameleonClient.pose == 3);
			NativeImage img = previewTex.getPixels();
			if (img != null) {
				for (int y = 0; y < PREVIEW_N; y++) for (int x = 0; x < PREVIEW_N; x++) img.setPixel(x, y, raster.out[y * PREVIEW_N + x]);
				previewTex.upload();
				int size = Math.min(pvW, pvH) - 8;
				g.blit(RenderPipelines.GUI_TEXTURED, PREVIEW_ID, cx - size / 2, pvY + (pvH - size) / 2, 0F, 0F, size, size, PREVIEW_N, PREVIEW_N, PREVIEW_N, PREVIEW_N);
			}
		}
		Draw.text(g, font, "ドラッグでまわす", pvX + 4, pvY + 3, CREAM, 0.6f);
		Draw.text(g, font, "ポーズ：" + ChameleonClient.POSE_NAMES[Math.max(0, Math.min(3, ChameleonClient.pose))] + "（C）", pvX + 4, pvY + pvH - 11, 0xFFCFC6E0, 0.6f);
	}

	private void drawPalette(GuiGraphicsExtractor g, int mx, int my) {
		Draw.text(g, font, "スポイトの色", rx, palY1 - 9, MINT, 0.7f);
		for (int i = 0; i < 8; i++) {
			int x0 = rx + i * (sw + 2);
			g.fill(x0, palY1, x0 + sw, palY1 + sw, INK);
			if (i < PaintState.SPOIT.size()) {
				int c = PaintState.SPOIT.get(i);
				g.fill(x0 + 1, palY1 + 1, x0 + sw - 1, palY1 + sw - 1, 0xFF000000 | c);
				if ((PaintState.color & 0xFFFFFF) == c) g.outline(x0 - 1, palY1 - 1, sw + 2, sw + 2, YELLOW);
			} else {
				g.fill(x0 + 1, palY1 + 1, x0 + sw - 1, palY1 + sw - 1, PANEL);
				Draw.centered(g, font, "?", x0 + sw / 2f, palY1 + sw / 2f - 3, 0xFF5A4C70, 0.75f);
			}
		}
		Draw.text(g, font, "きほんの色", rx, palY2 - 9, YELLOW, 0.7f);
		for (int i = 0; i < 8; i++) {
			int x0 = rx + i * (sw + 2);
			g.fill(x0, palY2, x0 + sw, palY2 + sw, INK);
			g.fill(x0 + 1, palY2 + 1, x0 + sw - 1, palY2 + sw - 1, 0xFF000000 | PaintState.BASIC[i]);
			if ((PaintState.color & 0xFFFFFF) == PaintState.BASIC[i]) g.outline(x0 - 1, palY2 - 1, sw + 2, sw + 2, YELLOW);
		}
		g.fill(rx, curY, rx + 24, curY + 14, INK);
		g.fill(rx + 1, curY + 1, rx + 23, curY + 13, 0xFF000000 | PaintState.color);
		Draw.text(g, font, "いまの色", rx + 28, curY + 3, CREAM, 0.8f);
		if (PaintState.SPOIT.isEmpty()) Draw.text(g, font, "とじて V で壁や床の色を", rx, curY + 18, 0xFF9F94B8, 0.6f);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		// 背景のぼかしは使わない（extractRenderState で全面を塗る）
	}

	// ================= 入力 =================

	/** 画面の位置 → スキンの画素番号（塗れない所は -1）。 */
	private int texelAt(double mx, double my) {
		for (int p = 0; p < 6; p++) {
			int[] nr = BodyNet.netRect(p);
			if (mx < netX[p] || my < netY[p] || mx >= netX[p] + nr[2] * s || my >= netY[p] + nr[3] * s) continue;
			int tx = nr[0] + (int) ((mx - netX[p]) / s);
			int ty = nr[1] + (int) ((my - netY[p]) / s);
			return BodyNet.faceAt(tx, ty) >= 0 ? ty * 64 + tx : -1;
		}
		return -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		double mx = e.x(), my = e.y();
		int b = e.button();
		// 道具
		int by = top + 6;
		for (int i = 0; i < 5; i++) {
			if (mx >= railX && mx < railX + railW && my >= by && my < by + 30) {
				tool(i);
				return true;
			}
			by += 34;
		}
		// パレット
		for (int i = 0; i < 8; i++) {
			int x0 = rx + i * (sw + 2);
			if (mx >= x0 && mx < x0 + sw) {
				if (my >= palY1 && my < palY1 + sw && i < PaintState.SPOIT.size()) {
					PaintState.color = 0xFF000000 | PaintState.SPOIT.get(i);
					Sfx.play("minecraft:block.note_block.hat", 1.6f);
					return true;
				}
				if (my >= palY2 && my < palY2 + sw) {
					PaintState.color = 0xFF000000 | PaintState.BASIC[i];
					Sfx.play("minecraft:block.note_block.hat", 1.6f);
					return true;
				}
			}
		}
		// プレビュー
		if (mx >= pvX && mx < pvX + pvW && my >= pvY && my < pvY + pvH) {
			yawOffset += (System.currentTimeMillis() - openMs) / 1000f * 40f;
			yawOffset %= 360f;
			dragPreview = true;
			return true;
		}
		// 展開図
		int t = texelAt(mx, my);
		if (t >= 0) {
			if (b == 1) {
				PaintState.color = 0xFF000000 | PaintState.mine[t];
				Sfx.play("minecraft:entity.item.pickup", 1.8f);
				return true;
			}
			PaintState.pushUndo();
			painting = true;
			lastMx = mx;
			lastMy = my;
			if (PaintState.paintAt(t % 64, t / 64)) {
				Sfx.play(PaintState.fillTool ? "minecraft:item.bucket.empty" : "minecraft:entity.slime.squish_small", PaintState.fillTool ? 1.4f : 1.8f);
			}
			return true;
		}
		return super.mouseClicked(e, dbl);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (dragPreview) {
			yawOffset += (float) dx * 2.5f;
			return true;
		}
		if (painting && !PaintState.fillTool) {
			double mx = e.x(), my = e.y();
			double dist = Math.hypot(mx - lastMx, my - lastMy);
			int steps = Math.max(1, (int) Math.ceil(dist / Math.max(1, s * 0.5)));
			for (int k = 1; k <= steps; k++) {
				double x = lastMx + (mx - lastMx) * k / steps, y = lastMy + (my - lastMy) * k / steps;
				int t = texelAt(x, y);
				if (t >= 0) PaintState.paintAt(t % 64, t / 64);
			}
			lastMx = mx;
			lastMy = my;
			return true;
		}
		return super.mouseDragged(e, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (painting) {
			painting = false;
			PaintState.flush();
			return true;
		}
		if (dragPreview) {
			dragPreview = false;
			return true;
		}
		return super.mouseReleased(e);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		int k = e.key();
		if (k == InputConstants.KEY_ESCAPE || k == InputConstants.KEY_G) {
			minecraft.gui.setScreen(null);
			return true;
		}
		if (k == InputConstants.KEY_1) tool(0);
		else if (k == InputConstants.KEY_2) tool(1);
		else if (k == InputConstants.KEY_3) tool(2);
		else if (k == InputConstants.KEY_F) tool(3);
		else if (k == InputConstants.KEY_Z) tool(4);
		else return super.keyPressed(e);
		return true;
	}

	private void tool(int i) {
		if (i < 3) {
			PaintState.brush = i;
			PaintState.fillTool = false;
		} else if (i == 3) {
			PaintState.fillTool = !PaintState.fillTool;
		} else {
			if (PaintState.undo()) PaintState.flush();
		}
		Sfx.play("minecraft:ui.button.click", i == 4 ? 0.8f : 1.3f);
	}

	@Override
	public void removed() {
		PaintState.flush();
		if (previewTex != null) {
			try {
				minecraft.getTextureManager().release(PREVIEW_ID);
			} catch (RuntimeException ignored) {
			}
			previewTex = null;
		}
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
