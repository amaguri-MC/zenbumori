package amaguri.zenbumori.card.client;

import amaguri.zenbumori.client.game.GameRegistry;

/** 担当: card（クライアント）。入口（シグネチャは変えない）。 */
public final class CardClientInit {
	private CardClientInit() {}

	public static void init() {
		GameRegistry.register("card", CardSim::new, sim -> new CardView((CardSim) sim));
	}
}
