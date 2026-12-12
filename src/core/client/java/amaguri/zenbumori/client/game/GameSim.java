package amaguri.zenbumori.client.game;

import java.util.Map;

/**
 * 画面ゲームの中身（MC に依存しない純粋な Java。javac 単体で動かせること）。
 * 全員の PC で同じ seed・同じ入力列で動かすので、<b>決定的</b>に書く：
 * 乱数は init の seed から作った java.util.SplittableRandom だけ、時計（System.*）・Math.random・HashMap の順序に頼らない。
 * 1 tick = 1/20 秒。tick(input) の input は In のビットの OR（押している間ずっと立つ。押した瞬間は前回との差で自分で判定）。
 */
public interface GameSim {
	void init(long seed, Map<String, String> args);

	void tick(int input);

	/** 終わったら true（代表者のクライアントが result() をサーバーへ送る）。 */
	boolean finished();

	/** 結果（例 "win" / "lose" / "choice=2"）。書式は CONTRACT.md の各ゲームの節。 */
	String result();

	/** 状態のハッシュ（観戦のずれ検出用。主な数値を混ぜた値）。 */
	long stateHash();
}
