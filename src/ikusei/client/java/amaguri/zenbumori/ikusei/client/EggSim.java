package amaguri.zenbumori.ikusei.client;

import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.farm.client.HelpGate;
import amaguri.zenbumori.client.game.In;
import java.util.Map;
import java.util.SplittableRandom;

/** 画面ゲーム "egg"：卵を左右交互のボタン連打（か Z 連打）で温める → ひびが入る → 孵化。1 分以内。 */
public final class EggSim implements GameSim {
	public static final int HEAT_MAX = 1000;
	public static final int PHASE_WARM = 0, PHASE_FLASH = 1, PHASE_HATCHED = 2, PHASE_DONE = 3;
	/** 放っておいても、これだけ（tick）で孵る目安。 */
	public static final int AUTO_FROM = 400;

	SplittableRandom rng;
	public int t;
	public int heat;
	public int phase;
	public int phaseT;
	public int autoT;
	/** 直前に押した側（0 なし 1 左 2 右 3 Z）。 */
	public int lastSide;
	public int pressSeq;
	public int pressSide;
	public int crackStage;
	public int sfxSeq;
	public int sfxKind;
	public int lastInput;
	private int prev;
	private boolean done;
	/** 開始時の「遊び方」画面（開いている間は sim を進めない）。 */
	public final HelpGate gate = new HelpGate();
	private long acc;

	@Override
	public void init(long seed, Map<String, String> args) {
		gate.init(args);
		rng = new SplittableRandom(seed);
	}

	private void sfx(int k) {
		sfxSeq++;
		sfxKind = k;
	}

	@Override
	public void tick(int input) {
		if (done) return;
		if (gate.open) {
			gate.tick(input);
			return;
		}
		input = gate.filter(input);
		int pr = In.pressed(input, prev);
		prev = input;
		lastInput = input;
		t++;
		switch (phase) {
			case PHASE_WARM -> {
				autoT++;
				int gain = 0;
				if (In.has(pr, In.LEFT)) {
					gain += lastSide == 1 ? 8 : 34;
					lastSide = 1;
					pressSeq++;
					pressSide = 1;
				}
				if (In.has(pr, In.RIGHT)) {
					gain += lastSide == 2 ? 8 : 34;
					lastSide = 2;
					pressSeq++;
					pressSide = 2;
				}
				if (In.has(pr, In.OK)) {
					gain += 20;
					lastSide = 3;
					pressSeq++;
					pressSide = 3;
				}
				heat += gain;
				heat -= 1;
				if (autoT > AUTO_FROM) heat += 3;
				if (heat < 0) heat = 0;
				if (gain > 0) sfx(1);
				int cs = Math.min(3, heat / 250);
				if (cs > crackStage) {
					crackStage = cs;
					sfx(2);
				}
				acc = acc * 31 + heat;
				if (heat >= HEAT_MAX) {
					heat = HEAT_MAX;
					phase = PHASE_FLASH;
					phaseT = 0;
					sfx(3);
				}
			}
			case PHASE_FLASH -> {
				phaseT++;
				if (phaseT >= 44) {
					phase = PHASE_HATCHED;
					phaseT = 0;
					sfx(4);
				}
			}
			case PHASE_HATCHED -> {
				phaseT++;
				if (phaseT >= 56) {
					phase = PHASE_DONE;
					done = true;
				}
			}
			default -> {
			}
		}
	}

	@Override
	public boolean finished() {
		return done;
	}

	@Override
	public String result() {
		return "hatched";
	}

	@Override
	public long stateHash() {
		long h = t;
		h = h * 31 + gate.hash();
		h = h * 31 + heat;
		h = h * 31 + phase;
		h = h * 31 + phaseT;
		h = h * 31 + lastSide;
		h = h * 31 + acc;
		return h;
	}
}
