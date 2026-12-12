package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.game.In;
import java.util.Map;

/**
 * 画面ゲームの開始時の「遊び方」画面の状態（MC に依存しない純粋な Java）。
 * sim が持ち、open の間は sim 本体を進めない。入力だけで閉じる（自動では閉じない）ので観戦側でも同じに動く。
 * args の help：無い/"0" = 出さない、"1" = 全文、"short" = 1 行版（リトライ用）。
 */
public final class HelpGate {
	/** 誤爆で閉じないよう、出してから最低これだけ（tick）待つ。 */
	public static final int MIN_TICKS = 10;

	public boolean open;
	public boolean shortMode;
	public int t;
	private int prev;
	private int held;

	public void init(Map<String, String> args) {
		String v = args == null ? null : args.get("help");
		open = v != null && !v.isEmpty() && !v.equals("0");
		shortMode = "short".equals(v);
		t = 0;
		prev = 0;
		held = 0;
	}

	/** open の間の tick（sim は本体を進めずこれだけ呼ぶ）。決定キーで閉じる。 */
	public void tick(int input) {
		t++;
		int pr = In.pressed(input, prev);
		prev = input;
		if (t > MIN_TICKS && In.has(pr, In.OK)) {
			open = false;
			held = input;
		}
	}

	/** 閉じた時に押しっぱなしだったキーは、離すまで sim に渡さない（決定キーで閉じた瞬間に技が出ない）。 */
	public int filter(int input) {
		if (held == 0) return input;
		held &= input;
		return input & ~held;
	}

	public long hash() {
		return open ? 1000L + t : 0L;
	}
}
