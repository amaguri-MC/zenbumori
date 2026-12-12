package amaguri.zenbumori.farm;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.ChapterLogic;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.ScreenGames;
import amaguri.zenbumori.Stage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** INTRO：全員を farm.spawn へ、アドベンチャーにして、ノベル farm_intro（ノーリの導入）→ 終わったら FARM へ。 */
public final class IntroLogic implements ChapterLogic {
	@Override
	public void enter(MinecraftServer s) {
		Stage.tpAll(s, "farm.spawn");
		Director.setGameModeAll(s, GameType.ADVENTURE);
		Director.objective(s, "");
		ScreenGames.novel(s, "farm_intro", null, result -> {
			// /zenbu skip（"skip"）でも進む。途中で章が変わっていたら何もしない
			if (Director.chapter(s) == Chapter.INTRO) Director.goTo(s, Chapter.FARM);
		});
	}

	@Override
	public void join(ServerPlayer p) {
		Stage.tp(p, "farm.spawn");
		p.setGameMode(GameType.ADVENTURE);
	}
}
