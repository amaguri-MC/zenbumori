package amaguri.zenbumori;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** 章ごとの処理。担当が Director.register(Chapter, logic) で登録する。全部サーバースレッドで呼ばれる。 */
public interface ChapterLogic {
	/** 章に入った時（/zenbu goto でも呼ばれる。前の章の後片付けは前の章の exit が済ませている）。 */
	default void enter(MinecraftServer server) {}

	/** 章の間、毎 tick。 */
	default void tick(MinecraftServer server) {}

	/** 章を出る時（次へ進む・goto・reset）。出した実体・アイテム・画面・効果を必ず片付ける。 */
	default void exit(MinecraftServer server) {}

	/** 章の途中でプレイヤーが入ってきた時（遅れて参加・再接続）。今の場所へ移す等。 */
	default void join(ServerPlayer player) {}
}
