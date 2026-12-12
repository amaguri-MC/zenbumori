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
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		// 背景のぼかし・暗幕は使わない（extractRenderState で全面を塗る）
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
