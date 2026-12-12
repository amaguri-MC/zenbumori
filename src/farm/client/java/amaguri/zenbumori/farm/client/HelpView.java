package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.game.GameView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 「遊び方」カードだけの画面。 */
public final class HelpView implements GameView {
	private final HelpSim sim;

	public HelpView(HelpSim sim) {
		this.sim = sim;
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		g.fillGradient(0, 0, w, h, 0xFF2A3A24, 0xFF14200F);
		HelpCard.render(g, font, w, h, HelpPages.of(sim.page, sim.args), false, sim.gate.t);
	}
}
