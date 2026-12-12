package amaguri.zenbumori.ikusei.client;

import amaguri.zenbumori.client.game.GameRegistry;

/** 担当: ikusei（クライアント）。入口（シグネチャは変えない）。 */
public final class IkuseiClientInit {
	private IkuseiClientInit() {}

	public static void init() {
		GameRegistry.register("egg", EggSim::new, sim -> new EggView(sim));
		GameRegistry.register("ikusei", IkuseiSim::new, sim -> new IkuseiView(sim));
	}
}
