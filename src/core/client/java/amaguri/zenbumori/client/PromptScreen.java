package amaguri.zenbumori.client;

import amaguri.zenbumori.net.PromptPayload;
import amaguri.zenbumori.net.PromptResultPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 文字の入力欄（名前つけ等）。決定するまで閉じない。 */
public class PromptScreen extends Screen {
	private final PromptPayload p;
	private EditBox box;
	private boolean sent = false;

	public PromptScreen(PromptPayload p) {
		super(Component.literal(p.title()));
		this.p = p;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(PromptPayload.TYPE, (p, ctx) -> Minecraft.getInstance().gui.setScreen(new PromptScreen(p)));
	}

	@Override
	protected void init() {
		box = new EditBox(font, width / 2 - 100, height / 2 - 10, 200, 20, Component.literal(p.title()));
		box.setMaxLength(p.maxLen());
		addRenderableWidget(box);
		setFocused(box);
		addRenderableWidget(Button.builder(Component.literal("決定"), b -> submit()).bounds(width / 2 - 40, height / 2 + 20, 80, 20).build());
	}

	private void submit() {
		String t = box.getValue().strip();
		if (t.isEmpty() || sent) return;
		sent = true;
		ClientPlayNetworking.send(new PromptResultPayload(p.id(), t));
		Minecraft.getInstance().gui.setScreen(null);
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent e) {
		if (e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN) {
			submit();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
		g.fill(0, 0, width, height, 0xCC000000);
		Draw.centered(g, font, p.title(), width / 2f, height / 2f - 50, 0xFFFFE08A, 2f);
		if (!p.hint().isEmpty()) g.centeredText(font, p.hint(), width / 2, height / 2 + 48, 0xFFCCCCCC);
		super.extractRenderState(g, mx, my, partial);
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
