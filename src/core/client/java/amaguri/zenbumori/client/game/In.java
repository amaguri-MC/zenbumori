package amaguri.zenbumori.client.game;

/**
 * 入力のビット（1 tick 1 バイト）。キーの対応：
 * UP=W/↑, DOWN=S/↓, LEFT=A/←, RIGHT=D/→, OK=Z/Space/Enter, BACK=X/Backspace, SUB=C/Shift, SPECIAL=V/F。
 * 画面の操作説明はこの名前で書く（例「Z: 決定 / X: もどる」）。
 */
public final class In {
	public static final int UP = 1;
	public static final int DOWN = 2;
	public static final int LEFT = 4;
	public static final int RIGHT = 8;
	public static final int OK = 16;
	public static final int BACK = 32;
	public static final int SUB = 64;
	public static final int SPECIAL = 128;

	private In() {}

	/** 今回押された（前回は押されていない）ボタン。 */
	public static int pressed(int now, int prev) {
		return now & ~prev;
	}

	public static boolean has(int input, int bit) {
		return (input & bit) != 0;
	}
}
