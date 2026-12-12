package amaguri.zenbumori.fps;

import amaguri.zenbumori.ChapterLogic;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** FPS 章。中身は FpsGame。 */
public class FpsLogic implements ChapterLogic {
	@Override
	public void enter(MinecraftServer server) {
		FpsGame.enter(server);
	}

	@Override
	public void tick(MinecraftServer server) {
		FpsGame.tick(server);
	}

	@Override
	public void exit(MinecraftServer server) {
		FpsGame.exit(server);
	}

	@Override
	public void join(ServerPlayer player) {
		FpsGame.join(player);
	}
}
