package amaguri.zenbumori.chameleon.client;

import amaguri.zenbumori.chameleon.Chameleon;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Hud;
import amaguri.zenbumori.client.Sfx;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 「遊び方」画面（準備の始まりに 1 回。キーかクリックで閉じる・自動では閉じない）。閉じるとお絵描き画面へ。
 * 図形と文字だけ。後ろのワールドは少し暗くして見せる。
 */
public class HowToScreen extends Screen {
	private static final int INK = 0xFF0E0A14, PINK = 0xFFFF4F9A, YELLOW = 0xFFFFD23F, MINT = 0xFF3FE0C5, CREAM = 0xFFFFF4E0, DIM = 0xFFCFC6E0;
	private final long openMs = System.currentTimeMillis();

	public HowToScreen() {
		super(Component.literal("あそびかた"));
	}

	@Override
	protected void init() {
		ChameleonClient.stopMoving();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
		int W = width, H = height;
		long age = System.currentTimeMillis() - openMs;
		g.fill(0, 0, W, H, 0x90100A18);
		int pw = Math.min(380, W - 20), ph = Math.min(226, H - 20);
		int x0 = W / 2 - pw / 2, y0 = H / 2 - ph / 2;
		float in = Pop.easeOutBack(age / 300f);
		int slide = (int) ((1 - in) * 30);
		y0 += slide;
		g.fill(x0 + 3, y0 + 3, x0 + pw + 3, y0 + ph + 3, 0x80000000);
		g.fill(x0, y0, x0 + pw, y0 + ph, 0xF0201830);
		g.fill(x0, y0, x0 + pw, y0 + 22, PINK);
		g.fill(x0, y0 + 22, x0 + pw, y0 + 24, INK);
		Pop.tilted(g, font, "あそびかた：擬態かくれんぼ", W / 2f, y0 + 11, 1.4f, -1.5f, CREAM, INK);
		int y = y0 + 30, lx = x0 + 10;
		y = section(g, "もくてき", YELLOW, new String[] {"体をまわりの色にぬって部屋にとけこみ、", "館の亡霊に 60 秒 見つからずにやりすごそう！"}, lx, y, pw);
		y = section(g, "そうさ", MINT, new String[] {
			"G：お絵かき　左クリック：体を直接ぬる　右クリック：壁や家具の色をひろう",
			"右ドラッグ・A/D：まわる　ホイール：ズーム　1/2/3：筆の太さ　F：ぬりつぶし　Z：もどす",
			"V：見ている所の色をひろう　C：ポーズをかえる（たつ・ねる・すわる・まえならえ）"}, lx, y, pw);
		y = section(g, "かち・まけ", PINK, new String[] {"見つかると「みーつけた！」。最後まで見つからなければ にげきり！",
			"亡霊の目に入ったのに気づかれないと「みおとされた回数」が増えてランキングに。"}, lx, y, pw);
		section(g, "コツ", YELLOW, new String[] {"背中にくる壁の色をスポイトでひろってぬり、その壁の前でじっとしよう。動くと目立つ！"}, lx, y, pw);
		if ((age / 500) % 2 == 0 || age < 600) Draw.centered(g, font, "キーを押して はじめる（みんなが閉じたら 60 秒スタート）", W / 2f, y0 + ph - 13, CREAM, 1f);
		Hud.drawTelop(g, font, W, H);
	}

	private int section(GuiGraphicsExtractor g, String head, int color, String[] lines, int x, int y, int pw) {
		int hw = font.width(head) + 8;
		g.fill(x, y, x + hw, y + 11, color);
		g.text(font, head, x + 4, y + 2, INK, false);
		y += 13;
		for (String l : lines) {
			float sc = font.width(l) > pw - 24 ? (pw - 24) / (float) font.width(l) : 1f;
			Draw.text(g, font, l, x + 6, y, DIM, Math.max(0.6f, sc));
			y += 10;
		}
		return y + 3;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
	}

	private boolean closed = false;

	private void close() {
		if (System.currentTimeMillis() - openMs < 400 || closed) return; // 押しっぱなしで一瞬で閉じないように
		closed = true;
		ChameleonClient.rulesRead();
		Sfx.play("minecraft:ui.button.click", 1.2f);
		minecraft.gui.setScreen(ChameleonClient.phase == Chameleon.PH_PREP ? new PaintScreen() : null);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		close();
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
		close();
		return true;
	}

	@Override
	public void tick() {
		ChameleonClient.holdStill();
		// 放置対策：2 分で自動で閉じる
		if (System.currentTimeMillis() - openMs > 120_000) close();
	}

	@Override
	public void removed() {
		// 別の画面に置き換えられた時も「読んだ」ことにする（準備が止まったままにならないように）
		if (!closed) {
			closed = true;
			ChameleonClient.rulesRead();
		}
		super.removed();
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
