package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.ClientEffects;
import amaguri.zenbumori.client.game.GameRegistry;

/** 担当: farm（クライアント）。入口（シグネチャは変えない）。 */
public final class FarmClientInit {
	private FarmClientInit() {}

	public static void init() {
		GameRegistry.register("suika", SuikaSim::new, sim -> new SuikaView((SuikaSim) sim));
		GameRegistry.register("helpcard", HelpSim::new, sim -> new HelpView((HelpSim) sim));
		ClientEffects.register("farm.state", FarmHud::state);
		ClientEffects.register("farm.pop", FarmHud::pop);
		ClientEffects.register("farm.golden", a -> FarmHud.golden());
		FarmHud.init();
	}
}
