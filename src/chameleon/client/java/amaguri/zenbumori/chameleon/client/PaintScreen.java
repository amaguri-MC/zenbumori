package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.chameleon.BodyGeom;
import amaguri.zenbumori.chameleon.BodyNet;
import amaguri.zenbumori.chameleon.ChameleonNet;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Hud;
import amaguri.zenbumori.client.Sfx;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * お絵描き画面（透過）。ワールドがそのまま見え、カメラは自分のマネキンのまわりを回る（OrbitCam）。
 * マネキンを直接クリックして塗る（Picker → BodyGeom.pick で当たった面のテクセル）。壁・床・家具を右クリックでその色をひろう。
 * 道具は左の細い縦帯、パレットと塗り残しは下の細い帯だけ。配置は agent/tasks/chameleon/mock/paint_mock2.py と同じ。
 * HUD は ChameleonHudMixin で止める。
 */
public class PaintScreen extends Screen {
	static final int INK = 0xFF0E0A14, PANEL = 0xFF2B2040, PANEL_HI = 0xFF3A2C55, BAND = 0xB0140E1E;
	static final int PINK = 0xFFFF4F9A, YELLOW = 0xFFFFD23F, MINT = 0xFF3FE0C5, CREAM = 0xFFFFF4E0;
	private static final String[] TOOL_LABELS = {"ほそ", "ふつう", "ふと", "ぬりつぶし", "もどす"};
	static final int TOPH = 16, BOTH = 26, RAILW = 34, RAIL_Y = 30, BTN = 27;

	private boolean painting = false;
	private double lastMx, lastMy;
	private boolean rightDown = false, rightDragged = false;
	private double rightX, rightY;

	public PaintScreen() {
		super(Component.literal("からだを ぬろう"));
	}

	@Override
	protected void init() {
		ChameleonClient.stopMoving();
		Hints.show("paint", "マネキンを直接クリックしてぬろう。壁や家具を右クリックでその色をひろえる");
		if (!OrbitCam.isActive()) {
			OrbitCam.begin();
			if (ClientPlayNetworking.canSend(ChameleonNet.Action.TYPE)) ClientPlayNetworking.send(new ChameleonNet.Action(20));
		}
	}

	// ================= 描画（ワールドの上に端だけ） =================

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
		long now = System.currentTimeMillis();
		int W = width, H = height;
		drawTop(g, now);
		drawRail(g, mx, my);
		drawBottom(g);
		drawCursor(g, mx, my);
		if (ChameleonClient.left <= 200 && (now / 250) % 2 == 0) {
			g.fill(0, 0, W, 2, 0xC0FF3355);
			g.fill(0, H - 2, W, H, 0xC0FF3355);
			g.fill(0, 0, 2, H, 0xC0FF3355);
			g.fill(W - 2, 0, W, H, 0xC0FF3355);
		}
		// 今の目的（HUD は止めているのでここに 1 行）
		String goal = ChameleonClient.waitingRules() ? "目的：体をまわりの色にぬって隠れよう（みんなが遊び方を閉じたら 60 秒スタート）" : "目的：体をまわりの色にぬって隠れよう（あと " + (int) Math.ceil(ChameleonClient.left / 20.0) + " 秒で亡霊がくる）";
		Draw.text(g, font, goal, RAILW + 6, TOPH + 4, 0xFFFFF4E0, 0.8f);
		Hints.draw(g, font, W, 40);
		Hud.drawTelop(g, font, W, H);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		// 暗幕・ぼかしは使わない（まわりの色と見比べるため）
	}

	private void drawTop(GuiGraphicsExtractor g, long now) {
		int W = width, cx = W / 2;
		g.fill(0, 0, W, TOPH, BAND);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(4 + 46, 2 + 8);
		pose.rotate((float) Math.toRadians(-2 + Math.sin(now / 600.0) * 0.8));
		g.fill(-46 + 2, -8 + 2, 46 + 2, 8 + 2, 0xFF7A2A55);
		g.fill(-46, -8, 46, 8, YELLOW);
		g.text(font, "からだを ぬろう！", -font.width("からだを ぬろう！") / 2, -4, INK, false);
		pose.popMatrix();
		int secs = (int) Math.ceil(ChameleonClient.left / 20.0);
		boolean hurry = secs <= 10;
		g.fill(cx - 20, 0, cx + 20, 26, INK);
		g.fill(cx - 18, 0, cx + 18, 24, hurry ? 0xFFE0203C : PINK);
		float pop = Pop.pulse(1f - (ChameleonClient.left % 20) / 20f);
		Pop.number(g, font, Integer.toString(Math.max(0, secs)), cx, 4, 2.0f * (1f + 0.25f * pop), CREAM, INK);
		String help = "右ドラッグ/A・D：まわる　ホイール：ズーム　ESC：とじる";
		Draw.text(g, font, help, W - font.width(help) * 0.7f - 4, 4, 0xFFCFC6E0, 0.7f);
	}

	private void drawRail(GuiGraphicsExtractor g, int mx, int my) {
		g.fill(0, RAIL_Y - 2, RAILW, RAIL_Y + 5 * BTN + 2, BAND);
		for (int i = 0; i < 5; i++) {
			int y = RAIL_Y + i * BTN;
			boolean sel = (i < 3 && !PaintState.fillTool && PaintState.brush == i) || (i == 3 && PaintState.fillTool);
			boolean hover = mx >= 3 && mx < 31 && my >= y && my < y + 24;
			boolean disabled = i == 4 && !PaintState.canUndo();
			g.fill(3, y, 31, y + 24, sel ? PINK : hover ? PANEL_HI : PANEL);
			g.fill(3, y + 22, 31, y + 24, INK);
			int ic = disabled ? 0xFF6A6080 : CREAM;
			if (i < 3) {
				int r = i + 1;
				g.fill(17 - r, y + 8 - r, 17 + r, y + 8 + r, ic);
			} else if (i == 3) {
				g.fill(12, y + 4, 22, y + 12, ic);
				g.fill(14, y + 6, 20, y + 10, MINT);
			} else {
				Draw.centered(g, font, "↶", 17, y + 3, ic, 1.1f);
			}
			Draw.centered(g, font, TOOL_LABELS[i], 17, y + 15, ic, 0.55f);
		}
	}

	private int swatchX(int row, int i) {
		return row == 0 ? 30 + i * 16 : 30 + 8 * 16 + 8 + i * 16;
	}

	private void drawBottom(GuiGraphicsExtractor g) {
		int W = width, by = height - BOTH;
		g.fill(0, by, W, height, BAND);
		g.fill(4, by + 3, 24, by + 23, INK);
		g.fill(5, by + 4, 23, by + 22, 0xFF000000 | PaintState.color);
		Draw.text(g, font, "スポイト", swatchX(0, 0), by + 1, MINT, 0.55f);
		Draw.text(g, font, "きほん", swatchX(1, 0), by + 1, YELLOW, 0.55f);
		for (int row = 0; row < 2; row++) {
			for (int i = 0; i < 8; i++) {
				int x = swatchX(row, i);
				g.fill(x, by + 9, x + 14, by + 23, INK);
				int c;
				if (row == 0) {
					if (i >= PaintState.SPOIT.size()) {
						g.fill(x + 1, by + 10, x + 13, by + 22, PANEL);
						continue;
					}
					c = PaintState.SPOIT.get(i);
				} else {
					c = PaintState.BASIC[i];
				}
				g.fill(x + 1, by + 10, x + 13, by + 22, 0xFF000000 | c);
				if ((PaintState.color & 0xFFFFFF) == c) g.outline(x - 1, by + 8, 16, 16, YELLOW);
			}
		}
		// ぬりのこし（まだ白いテクセルの割合）
		double white = BodyGeom.whiteRatio(PaintState.mine);
		int wx = W - 92;
		String t = "ぬりのこし " + Math.round(white * 100) + "%";
		Draw.text(g, font, t, wx, by + 3, white < 0.05 ? MINT : CREAM, 0.75f);
		g.fill(wx, by + 15, wx + 86, by + 21, INK);
		g.fill(wx + 1, by + 16, wx + 1 + (int) Math.round(84 * white), by + 20, 0xFFFFFFFF);
		if (PaintState.SPOIT.isEmpty()) Draw.text(g, font, "壁や家具を右クリックで色をひろう", swatchX(0, 0) + 2, by + 12, 0xFF9F94B8, 0.6f);
	}

	private boolean overUi(double mx, double my) {
		if (my < TOPH || my >= height - BOTH) return true;
		return mx < RAILW && my >= RAIL_Y - 2 && my < RAIL_Y + 5 * BTN + 2;
	}

	private void drawCursor(GuiGraphicsExtractor g, int mx, int my) {
		if (overUi(mx, my) || rightDragged) return;
		Picker.Hit h = Picker.at(mx, my, width, height);
		String label;
		int color;
		if (h.texel() >= 0) {
			int face = BodyNet.faceAt(h.texel() % 64, h.texel() / 64);
			label = BodyNet.PART_NAMES[face / BodyNet.FACES] + "・" + BodyNet.FACE_NAMES[face % BodyNet.FACES] + (PaintState.fillTool ? "（ぬりつぶし）" : "");
			color = YELLOW;
			int r = PaintState.fillTool ? 5 : 2 + PaintState.brush * 2;
			g.outline(mx - r, my - r, r * 2, r * 2, YELLOW);
		} else if (h.block() != null && minecraft.level != null) {
			label = "右クリック：" + minecraft.level.getBlockState(h.block().getBlockPos()).getBlock().getName().getString();
			color = MINT;
		} else {
			return;
		}
		int w = (int) (font.width(label) * 0.75f) + 6;
		int x = Math.min(mx + 8, width - w - 2), y = my + 6;
		g.fill(x, y, x + w, y + 11, 0xC0140E1E);
		Draw.text(g, font, label, x + 3, y + 2, color, 0.75f);
	}

	// ================= 入力 =================

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		double mx = e.x(), my = e.y();
		int b = e.button();
		for (int i = 0; i < 5; i++) {
			int y = RAIL_Y + i * BTN;
			if (mx >= 3 && mx < 31 && my >= y && my < y + 24) {
				tool(i);
				return true;
			}
		}
		int by = height - BOTH;
		if (my >= by + 9 && my < by + 23) {
			for (int row = 0; row < 2; row++) {
				for (int i = 0; i < 8; i++) {
					int x = swatchX(row, i);
					if (mx < x || mx >= x + 14) continue;
					if (row == 0 && i >= PaintState.SPOIT.size()) return true;
					PaintState.color = 0xFF000000 | (row == 0 ? PaintState.SPOIT.get(i) : PaintState.BASIC[i]);
					Sfx.play("minecraft:block.note_block.hat", 1.6f);
					return true;
				}
			}
		}
		if (overUi(mx, my)) return true;
		if (b == 1) {
			rightDown = true;
			rightDragged = false;
			rightX = mx;
			rightY = my;
			return true;
		}
		if (b == 0) {
			Picker.Hit h = Picker.at(mx, my, width, height);
			if (h.texel() < 0) return true;
			PaintState.pushUndo();
			painting = true;
			lastMx = mx;
			lastMy = my;
			if (PaintState.paintAt(h.texel() % 64, h.texel() / 64)) {
				Sfx.play(PaintState.fillTool ? "minecraft:item.bucket.empty" : "minecraft:entity.slime.squish_small", PaintState.fillTool ? 1.4f : 1.8f);
			}
			return true;
		}
		return super.mouseClicked(e, dbl);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (rightDown) {
			if (Math.abs(e.x() - rightX) + Math.abs(e.y() - rightY) > 3) rightDragged = true;
			if (rightDragged) OrbitCam.rotate((float) dx * 0.8f, (float) dy * 0.6f);
			return true;
		}
		if (painting && !PaintState.fillTool) {
			double mx = e.x(), my = e.y();
			int steps = Math.max(1, (int) Math.ceil(Math.hypot(mx - lastMx, my - lastMy) / 1.5));
			for (int k = 1; k <= steps; k++) {
				Picker.Hit h = Picker.at(lastMx + (mx - lastMx) * k / steps, lastMy + (my - lastMy) * k / steps, width, height);
				if (h.texel() >= 0) PaintState.paintAt(h.texel() % 64, h.texel() / 64);
			}
			lastMx = mx;
			lastMy = my;
			return true;
		}
		return super.mouseDragged(e, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (e.button() == 1 && rightDown) {
			rightDown = false;
			if (!rightDragged) eyedrop(e.x(), e.y());
			rightDragged = false;
			return true;
		}
		if (painting) {
			painting = false;
			PaintState.flush();
			return true;
		}
		return super.mouseReleased(e);
	}

	/** 右クリック：マネキンならその色、壁・床・家具ならそのブロックの色をひろう。 */
	private void eyedrop(double mx, double my) {
		if (overUi(mx, my)) return;
		Picker.Hit h = Picker.at(mx, my, width, height);
		if (h.texel() >= 0) {
			PaintState.color = 0xFF000000 | PaintState.mine[h.texel()];
			Sfx.play("minecraft:entity.item.pickup", 1.8f);
		} else if (h.block() != null) {
			ChameleonClient.spoitBlock(minecraft, h.block());
		}
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		OrbitCam.zoom(sy);
		return true;
	}

	@Override
	public void tick() {
		// 塗っている間は体を動かさない（W/A/S/D はカメラを回すのに使う）
		ChameleonClient.holdStill();
		OrbitCam.tick();
		var w = minecraft.getWindow();
		float dyaw = 0, dpitch = 0;
		if (InputConstants.isKeyDown(w, InputConstants.KEY_A) || InputConstants.isKeyDown(w, InputConstants.KEY_LEFT)) dyaw -= 6;
		if (InputConstants.isKeyDown(w, InputConstants.KEY_D) || InputConstants.isKeyDown(w, InputConstants.KEY_RIGHT)) dyaw += 6;
		if (InputConstants.isKeyDown(w, InputConstants.KEY_W) || InputConstants.isKeyDown(w, InputConstants.KEY_UP)) dpitch += 4;
		if (InputConstants.isKeyDown(w, InputConstants.KEY_S) || InputConstants.isKeyDown(w, InputConstants.KEY_DOWN)) dpitch -= 4;
		if (dyaw != 0 || dpitch != 0) OrbitCam.rotate(dyaw, dpitch);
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
		else if (k == InputConstants.KEY_A || k == InputConstants.KEY_D || k == InputConstants.KEY_W || k == InputConstants.KEY_S) return true;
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
		ChameleonClient.stopMoving();
		PaintState.flush();
		OrbitCam.end();
		if (ClientPlayNetworking.canSend(ChameleonNet.Action.TYPE)) ClientPlayNetworking.send(new ChameleonNet.Action(21));
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
