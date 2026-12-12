package amaguri.zenbumori.farm.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * スイカゲーム風「コロコロ・ハーベスト」の中身（純粋な Java・決定的・ソロ）。
 * 縦長の箱に上から作物を落とし、同じ作物が触れると 1 段上に合体する（11 段：たね→…→カボチャ→黄金カブ）。
 * 黄金スイカができたら gold、あふれたら over。円の物理は 1 tick = 4 サブステップの固定刻み。
 * MC を import しない（javac 単体で動く）。座標は箱の内側の左上が (0,0)、y は下向きが正。
 */
public final class SuikaSim implements GameSim {
	public static final int LEVELS = 11;
	/** 箱の内側の大きさ。 */
	public static final double W = 220, H = 300;
	/** あふれの線（この線より上に玉が残り続けるとゲームオーバー）。 */
	public static final double LINE_Y = 66;
	/** 持っている玉の高さ。 */
	public static final double HOLD_Y = 30;
	public static final double[] R = {7, 9, 11.5, 14.5, 17.5, 21, 25, 29, 33.5, 38, 43.5};
	public static final String[] NAMES = {"たね", "エンドウ", "ラディッシュ", "タマネギ", "ジャガイモ", "ナス", "トマト", "キャベツ", "スイカ", "カボチャ", "黄金カブ"};
	/** 合体してそのレベルになった時の得点。 */
	public static final int[] SCORE = {0, 3, 6, 10, 15, 21, 28, 36, 45, 55, 100};

	static final int SUBSTEPS = 4;
	static final double DT = 1.0 / (20.0 * SUBSTEPS);
	static final double GRAVITY = 820;
	static final double VMAX = 520;
	static final int ITER = 6;
	static final int COOLDOWN = 16;
	static final int GRACE = 54;
	static final int OVER_LIMIT = 66;
	static final int QUIT_HOLD = 40;
	/** 落ちてくる玉の出やすさ（レベル 0〜5）。 */
	static final int[] DROP_WEIGHT = {10, 16, 22, 24, 18, 10};

	public static final class Ball {
		public double x, y, vx, vy, ang;
		public int level, age, id;
		boolean alive = true;
		/** 合体した直後の見た目の弾み（tick）。 */
		public int pop;
	}

	/** 合体の演出（view が読む）。 */
	public static final class Pop {
		public final double x, y;
		public final int level, tick;

		Pop(double x, double y, int level, int tick) {
			this.x = x;
			this.y = y;
			this.level = level;
			this.tick = tick;
		}
	}

	public final List<Ball> balls = new ArrayList<>();
	public final List<Pop> pops = new ArrayList<>();
	public double cursorX = W / 2;
	public int cur, next;
	public int score;
	public int tick;
	public int drops;
	/** 0 遊び中 / 1 あふれ（演出中）/ 2 黄金スイカ（演出中）。 */
	public int endState;
	public int endTimer;
	public int overTimer;
	public int cooldown;
	/** 一番大きく育てた段（図鑑の光らせ用）。 */
	public int best;
	public int merges;
	public int quitHold;
	/** 開始時の「遊び方」画面（開いている間は sim を進めない）。 */
	public final HelpGate gate = new HelpGate();
	public int lastMergeTick = -999;
	public int lastDropTick = -999;
	private int holdTicks;
	private int prevInput;
	private int nextId;
	private boolean finished;
	private SplittableRandom rng;

	@Override
	public void init(long seed, Map<String, String> args) {
		gate.init(args);
		rng = new SplittableRandom(seed);
		balls.clear();
		pops.clear();
		cursorX = W / 2;
		score = 0;
		tick = 0;
		drops = 0;
		endState = 0;
		endTimer = 0;
		overTimer = 0;
		cooldown = 0;
		best = 0;
		merges = 0;
		quitHold = 0;
		holdTicks = 0;
		prevInput = 0;
		nextId = 0;
		finished = false;
		cur = genLevel();
		next = genLevel();
		GameArgs.i(args == null ? Map.of() : args, "unused", 0);
	}

	private int genLevel() {
		int total = 0;
		for (int w : DROP_WEIGHT) total += w;
		int v = rng.nextInt(total);
		for (int i = 0; i < DROP_WEIGHT.length; i++) {
			if (v < DROP_WEIGHT[i]) return i;
			v -= DROP_WEIGHT[i];
		}
		return 0;
	}

	public double heldX() {
		double r = R[cur];
		return Math.max(r, Math.min(W - r, cursorX));
	}

	@Override
	public void tick(int input) {
		if (gate.open) {
			gate.tick(input);
			return;
		}
		input = gate.filter(input);
		tick++;
		if (finished) return;
		if (endState != 0) {
			endTimer++;
			if (endState == 2) stepPhysics();
			if (endTimer >= (endState == 2 ? 110 : 80)) finished = true;
			return;
		}
		int pressed = In.pressed(input, prevInput);
		prevInput = input;
		// 左右
		int dir = (In.has(input, In.RIGHT) ? 1 : 0) - (In.has(input, In.LEFT) ? 1 : 0);
		if (dir != 0) {
			holdTicks = Math.min(holdTicks + 1, 14);
			cursorX += dir * (2.2 + holdTicks * 0.28);
		} else {
			holdTicks = 0;
		}
		cursorX = Math.max(R[cur], Math.min(W - R[cur], cursorX));
		if (cooldown > 0) cooldown--;
		if (cooldown == 0 && In.has(pressed, In.OK) && cur >= 0) drop();
		// X 長押しでやめる
		if (In.has(input, In.BACK)) {
			if (++quitHold >= QUIT_HOLD) {
				endState = 1;
				endTimer = 0;
				return;
			}
		} else {
			quitHold = 0;
		}
		stepPhysics();
		mergeAll();
		checkOver();
		for (Ball b : balls) {
			b.age++;
			if (b.pop > 0) b.pop--;
		}
		pops.removeIf(p -> tick - p.tick > 30);
	}

	private void drop() {
		Ball b = new Ball();
		b.x = heldX();
		b.y = HOLD_Y;
		b.vy = 60;
		b.level = cur;
		b.id = nextId++;
		balls.add(b);
		cur = next;
		next = genLevel();
		drops++;
		cooldown = COOLDOWN;
		lastDropTick = tick;
	}

	private static double mass(Ball b) {
		return R[b.level] * R[b.level];
	}

	private void stepPhysics() {
		int n = balls.size();
		for (int s = 0; s < SUBSTEPS; s++) {
			for (int i = 0; i < n; i++) {
				Ball b = balls.get(i);
				if (!b.alive) continue;
				b.vy += GRAVITY * DT;
				double sp2 = b.vx * b.vx + b.vy * b.vy;
				if (sp2 > VMAX * VMAX) {
					double k = VMAX / Math.sqrt(sp2);
					b.vx *= k;
					b.vy *= k;
				}
				b.x += b.vx * DT;
				b.y += b.vy * DT;
			}
			for (int it = 0; it < ITER; it++) {
				for (int i = 0; i < n; i++) {
					Ball a = balls.get(i);
					if (!a.alive) continue;
					for (int j = i + 1; j < n; j++) {
						Ball c = balls.get(j);
						if (!c.alive) continue;
						collide(a, c);
					}
				}
				for (int i = 0; i < n; i++) {
					Ball b = balls.get(i);
					if (b.alive) walls(b);
				}
			}
			for (int i = 0; i < n; i++) {
				Ball b = balls.get(i);
				if (!b.alive) continue;
				// 空気抵抗と、ほぼ止まっている玉は止める（ぷるぷる防止）
				b.vx *= 0.9992;
				b.vy *= 0.9992;
				if (b.vx * b.vx + b.vy * b.vy < 36) {
					b.vx *= 0.8;
					b.vy *= 0.8;
				}
				b.ang += b.vx / R[b.level] * DT * 0.8;
			}
		}
	}

	private static void collide(Ball a, Ball c) {
		double dx = c.x - a.x, dy = c.y - a.y;
		double rs = R[a.level] + R[c.level];
		double d2 = dx * dx + dy * dy;
		if (d2 >= rs * rs) return;
		double d = Math.sqrt(d2);
		double nx, ny;
		if (d < 1e-6) {
			nx = 0;
			ny = 1;
			d = 0;
		} else {
			nx = dx / d;
			ny = dy / d;
		}
		double pen = rs - d;
		double wa = 1.0 / mass(a), wc = 1.0 / mass(c), ws = wa + wc;
		double corr = Math.max(pen - 0.02, 0) * 0.5 / ws;
		a.x -= nx * corr * wa;
		a.y -= ny * corr * wa;
		c.x += nx * corr * wc;
		c.y += ny * corr * wc;
		double rvx = c.vx - a.vx, rvy = c.vy - a.vy;
		double vn = rvx * nx + rvy * ny;
		if (vn < 0) {
			double e = vn < -90 ? 0.14 : 0.0;
			double j = -(1 + e) * vn / ws;
			a.vx -= j * wa * nx;
			a.vy -= j * wa * ny;
			c.vx += j * wc * nx;
			c.vy += j * wc * ny;
			rvx = c.vx - a.vx;
			rvy = c.vy - a.vy;
			double tx = -ny, ty = nx;
			double vt = rvx * tx + rvy * ty;
			double jt = -vt / ws;
			double max = 0.22 * j;
			if (jt > max) jt = max;
			if (jt < -max) jt = -max;
			a.vx -= jt * wa * tx;
			a.vy -= jt * wa * ty;
			c.vx += jt * wc * tx;
			c.vy += jt * wc * ty;
		}
	}

	private static void walls(Ball b) {
		double r = R[b.level];
		if (b.x < r) {
			b.x = r;
			if (b.vx < 0) b.vx = -b.vx * 0.1;
			b.vy *= 0.995;
		} else if (b.x > W - r) {
			b.x = W - r;
			if (b.vx > 0) b.vx = -b.vx * 0.1;
			b.vy *= 0.995;
		}
		if (b.y > H - r) {
			b.y = H - r;
			if (b.vy > 0) b.vy = b.vy > 120 ? -b.vy * 0.12 : 0;
			b.vx *= 0.985;
		}
	}

	private void mergeAll() {
		for (int pass = 0; pass < 8; pass++) {
			boolean any = false;
			int n = balls.size();
			for (int i = 0; i < n && !any; i++) {
				Ball a = balls.get(i);
				if (!a.alive || a.level >= LEVELS - 1) continue;
				for (int j = i + 1; j < n; j++) {
					Ball c = balls.get(j);
					if (!c.alive || c.level != a.level) continue;
					double dx = c.x - a.x, dy = c.y - a.y;
					double rs = R[a.level] + R[c.level] + 0.6;
					if (dx * dx + dy * dy <= rs * rs) {
						merge(a, c);
						any = true;
						break;
					}
				}
			}
			balls.removeIf(b -> !b.alive);
			if (!any) break;
		}
	}

	private void merge(Ball a, Ball c) {
		a.alive = false;
		c.alive = false;
		Ball m = new Ball();
		double ma = mass(a), mc = mass(c);
		m.x = (a.x * ma + c.x * mc) / (ma + mc);
		m.y = (a.y * ma + c.y * mc) / (ma + mc);
		m.vx = (a.vx * ma + c.vx * mc) / (ma + mc);
		m.vy = (a.vy * ma + c.vy * mc) / (ma + mc) - 25;
		m.level = a.level + 1;
		m.age = Math.max(a.age, c.age);
		m.id = nextId++;
		m.pop = 10;
		m.ang = a.ang;
		double r = R[m.level];
		m.x = Math.max(r, Math.min(W - r, m.x));
		m.y = Math.min(H - r, m.y);
		balls.add(m);
		score += SCORE[m.level];
		merges++;
		if (m.level > best) best = m.level;
		lastMergeTick = tick;
		pops.add(new Pop(m.x, m.y, m.level, tick));
		if (m.level == LEVELS - 1) {
			endState = 2;
			endTimer = 0;
		}
	}

	private void checkOver() {
		if (endState != 0) return;
		boolean over = false;
		for (Ball b : balls) {
			if (b.alive && b.age >= GRACE && b.y - R[b.level] < LINE_Y) {
				over = true;
				break;
			}
		}
		if (over) {
			if (++overTimer >= OVER_LIMIT) {
				endState = 1;
				endTimer = 0;
			}
		} else if (overTimer > 0) {
			overTimer = Math.max(0, overTimer - 2);
		}
	}

	@Override
	public boolean finished() {
		return finished;
	}

	@Override
	public String result() {
		return (endState == 2 ? "gold" : "over") + ";score=" + score;
	}

	@Override
	public long stateHash() {
		long h = 1125899906842597L;
		h = h * 31 + tick;
		h = h * 31 + gate.hash();
		h = h * 31 + score;
		h = h * 31 + cur * 16 + next;
		h = h * 31 + endState * 1000 + overTimer;
		h = h * 31 + Double.doubleToLongBits(cursorX);
		h = h * 31 + drops;
		for (Ball b : balls) {
			h = h * 31 + b.level;
			h = h * 31 + Double.doubleToLongBits(b.x);
			h = h * 31 + Double.doubleToLongBits(b.y);
			h = h * 31 + Double.doubleToLongBits(b.vx);
			h = h * 31 + Double.doubleToLongBits(b.vy);
		}
		return h;
	}

	/** あふれの警告の強さ（0〜1。view の線の点滅用）。 */
	public double danger() {
		return Math.min(1.0, overTimer / (double) OVER_LIMIT);
	}

	/** 次に落とせるまでの待ち（0 なら落とせる）。 */
	public boolean canDrop() {
		return endState == 0 && cooldown == 0;
	}
}
