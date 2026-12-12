package amaguri.zenbumori.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 画面ゲームを描く画面（中身は GameClient.active の GameView）。ESC では閉じない。HUD は HudMixin で止める。 */
public class GameScreen extends Screen {
	public GameScreen() {
		super(Component.literal("ゲーム"));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		g.fill(0, 0, width, height, 0xFF000000);
		GameClient.Active a = GameClient.active;
		if (a == null) return;
		a.view.render(g, font, width, height, partial);
		if (!GameClient.isRep()) {
			String s = "観戦中（" + GameClient.repName() + " が操作）";
			int w = font.width(s);
			g.fill(width - w - 8, 2, width - 2, 14, 0xAA000000);
			g.text(font, s, width - w - 5, 4, 0xFFFFFFFF);
		}
		Hud.drawTelop(g, font, width, height);
		String hint = "ESC: メニュー　T: チャット";
		g.text(font, hint, 4, height - 10, 0x88FFFFFF, false);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		// 背景のぼかし・暗幕は使わない（extractRenderState で全面を塗る）
	}

	/**
	 * ESC：ポーズメニュー（ゲームは閉じない。メニューを閉じると戻ってくる。代表者の sim はポーズ中止まる）。
	 * T や / ：チャット（チャット中も観戦の進行は続く。代表者の入力は 0）。
	 */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent e) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
			mc.pauseGame(false);
			return true;
		}
		if (mc.options.keyChat.matches(e)) {
			mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
			return true;
		}
		if (e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_SLASH) {
			mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("/", false));
			return true;
		}
		GameClient.latch(e.key());
		return super.keyPressed(e);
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
