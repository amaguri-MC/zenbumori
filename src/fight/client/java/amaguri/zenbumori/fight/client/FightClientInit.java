package amaguri.zenbumori.fight.client;

import amaguri.zenbumori.client.game.GameRegistry;

/** 担当: fight（クライアント）。格闘 "fight" とエンドロール "shmup" を登録する。 */
public final class FightClientInit {
	private FightClientInit() {}

	public static void init() {
		GameRegistry.register("fight", FightSim::new, sim -> new FightView((FightSim) sim));
		GameRegistry.register("shmup", ShmupSim::new, sim -> new ShmupView((ShmupSim) sim));
	}
}
