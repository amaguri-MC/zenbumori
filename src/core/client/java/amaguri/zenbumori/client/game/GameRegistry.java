package amaguri.zenbumori.client.game;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/** 画面ゲームの登録（id → sim と見た目）。各担当の ClientInit で register する。 */
public final class GameRegistry {
	public record Entry(Supplier<GameSim> sim, Function<GameSim, GameView> view) {}

	private static final Map<String, Entry> ENTRIES = new HashMap<>();

	private GameRegistry() {}

	public static void register(String id, Supplier<GameSim> sim, Function<GameSim, GameView> view) {
		ENTRIES.put(id, new Entry(sim, view));
	}

	public static Entry get(String id) {
		return ENTRIES.get(id);
	}
}
