package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.game.GameSim;
import java.util.HashMap;
import java.util.Map;

/** 画面ゲーム "helpcard"：「遊び方」だけを出すカード（牧場の開始時など）。決定キーで閉じる。MC に依存しない。 */
public final class HelpSim implements GameSim {
	public final HelpGate gate = new HelpGate();
	public final Map<String, String> args = new HashMap<>();
	public String page = "farm";

	@Override
	public void init(long seed, Map<String, String> a) {
		args.putAll(a);
		page = a.getOrDefault("page", "farm");
		Map<String, String> g = new HashMap<>();
		g.put("help", "1");
		gate.init(g);
	}

	@Override
	public void tick(int input) {
		if (gate.open) gate.tick(input);
	}

	@Override
	public boolean finished() {
		return !gate.open;
	}

	@Override
	public String result() {
		return "ok";
	}

	@Override
	public long stateHash() {
		return gate.hash();
	}
}
