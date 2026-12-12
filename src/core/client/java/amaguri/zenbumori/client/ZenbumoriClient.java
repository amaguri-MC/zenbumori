package amaguri.zenbumori.client;

import net.fabricmc.api.ClientModInitializer;

public class ZenbumoriClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientState.init();
		ClientEffects.init();
		GameClient.init();
		Hud.init();
		PromptScreen.register();

		amaguri.zenbumori.actor.client.ActorClientInit.init();
		amaguri.zenbumori.farm.client.FarmClientInit.init();
		amaguri.zenbumori.ikusei.client.IkuseiClientInit.init();
		amaguri.zenbumori.story.client.StoryClientInit.init();
		amaguri.zenbumori.fps.client.FpsClientInit.init();
		amaguri.zenbumori.horror.client.HorrorClientInit.init();
		amaguri.zenbumori.chameleon.client.ChameleonClientInit.init();
		amaguri.zenbumori.card.client.CardClientInit.init();
		amaguri.zenbumori.mystery.client.MysteryClientInit.init();
		amaguri.zenbumori.race.client.RaceClientInit.init();
		amaguri.zenbumori.fight.client.FightClientInit.init();
	}
}
