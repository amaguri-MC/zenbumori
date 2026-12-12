package amaguri.zenbumori;

import amaguri.zenbumori.net.Net;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 入口。中核 → 各担当の順に初期化。 */
public class Zenbumori implements ModInitializer {
	public static final String MOD_ID = "zenbumori";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		Net.register();
		Actors.init();
		Stage.init();
		Director.init();
		ScreenGames.init();
		Prompts.init();
		ZenbuCommand.init();
		Intro.init();

		amaguri.zenbumori.farm.FarmInit.init();
		amaguri.zenbumori.ikusei.IkuseiInit.init();
		amaguri.zenbumori.story.StoryInit.init();
		amaguri.zenbumori.fps.FpsInit.init();
		amaguri.zenbumori.horror.HorrorInit.init();
		amaguri.zenbumori.chameleon.ChameleonInit.init();
		amaguri.zenbumori.card.CardInit.init();
		amaguri.zenbumori.mystery.MysteryInit.init();
		amaguri.zenbumori.race.RaceInit.init();
		amaguri.zenbumori.fight.FightInit.init();
		LOGGER.info("3c_Zenbumori loaded");
	}
}
