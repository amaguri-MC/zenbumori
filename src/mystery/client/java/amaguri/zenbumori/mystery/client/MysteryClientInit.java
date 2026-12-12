package amaguri.zenbumori.mystery.client;

import amaguri.zenbumori.client.ClientEffects;
import amaguri.zenbumori.client.game.GameRegistry;

/** 担当: mystery（クライアント）。入口（シグネチャは変えない）。 */
public final class MysteryClientInit {
	private MysteryClientInit() {}

	public static void init() {
		// 法廷バトル推理（画面ゲーム "court"）
		GameRegistry.register("court", CourtSim::new, sim -> new CourtView((CourtSim) sim));
		// 調査パートの HUD（右上の「証拠 3/5」と、証拠カードの演出）
		ClientEffects.register("mystery.hud", MysteryHud::onState);
		ClientEffects.register("mystery.evidence", MysteryHud::onEvidence);
		ClientEffects.register("mystery.reset", MysteryHud::onReset);
		MysteryHud.register();
	}
}
