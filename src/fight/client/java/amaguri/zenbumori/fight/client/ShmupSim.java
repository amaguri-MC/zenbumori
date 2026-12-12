package amaguri.zenbumori.fight.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * エンドロール：縦スクロール弾幕シューティングの中身（MC 非依存・決定的）。
 * スタッフロールの文字が降りてきて弾を撃つ。撃つと崩れて点数。被弾しても止まらない（スコアが減る）。
 * 最後に「THE END」の大ボス文字。何もしなくても BOSS_LIMIT で必ず終わる（約 3 分 15 秒）。
 */
public final class ShmupSim implements GameSim {
	public static final int FW = 224, FH = 288;
	public static final int BOSS_START = 3000, BOSS_LIMIT = 3780, END_WAIT = 160;
	// イベント
	public static final int EV_BREAK = 1, EV_HIT = 2, EV_HURT = 3, EV_BOMB = 4, EV_BOSS = 5, EV_POWER = 6, EV_LINE_CLEAR = 7, EV_END = 8,
		EV_BOSS_BREAK = 9, EV_SHOT = 10, EV_BOSS_DOWN = 11;

	private static final double[][] DIR = {{0.0000, 1.0000}, {0.2588, 0.9659}, {0.5000, 0.8660}, {0.7071, 0.7071}, {0.8660, 0.5000},
		{0.9659, 0.2588}, {1.0000, 0.0000}, {0.9659, -0.2588}, {0.8660, -0.5000}, {0.7071, -0.7071}, {0.5000, -0.8660}, {0.2588, -0.9659},
		{0.0000, -1.0000}, {-0.2588, -0.9659}, {-0.5000, -0.8660}, {-0.7071, -0.7071}, {-0.8660, -0.5000}, {-0.9659, -0.2588},
		{-1.0000, -0.0000}, {-0.9659, 0.2588}, {-0.8660, 0.5000}, {-0.7071, 0.7071}, {-0.5000, 0.8660}, {-0.2588, 0.9659}};

	public static final class Ch {
		public double x, y; // 画面上の中心
		public double ox; // 行の中心からのずれ
		public String s;
		public int hp, maxHp, line, flash, color;
		public boolean boss, alive = true;
		public double size = 1.0;
		public int cell;
	}

	public static final class Line {
		public double x, y, vx, vy;
		public int pattern, fireT, startT;
		public final List<Ch> chars = new ArrayList<>();
		public boolean cleared, boss;
		public int total;
	}

	public static final class Bullet {
		public double x, y, vx, vy;
		public int kind, shape; // shape 0=丸 1=米粒 2=大玉
		public double r;
	}

	public static final class Shot {
		public double x, y, vx, vy;
		public int kind;
	}

	public final List<Line> lines = new ArrayList<>();
	public final List<Bullet> bullets = new ArrayList<>();
	public final List<Shot> shots = new ArrayList<>();
	public double px = FW / 2.0, py = FH - 40;
	public double prevPx = px;
	public int t, score, bombs = 3, inv, hurtFlash, combo, comboT, power = 1, kills, hits;
	public int bossState; // 0=まだ 1=登場 2=戦闘 3=撃破/時間切れ 4=おしまい
	public int endT;
	public boolean slow;
	public String heroine = "たまご", player = "あなた";
	public String banner = "";
	public int bannerT;
	public int bombT;

	// イベント（このtickの分）
	public final int[] evCode = new int[48];
	public final double[] evX = new double[48], evY = new double[48];
	public final String[] evStr = new String[48];
	public final int[] evCol = new int[48], evVal = new int[48];
	public int evN;

	private SplittableRandom rng = new SplittableRandom(1);
	private boolean finished;
	private int spawnIdx;
	private int prevInput;
	private int shotT;
	private List<String> script = new ArrayList<>();
	private long mix;

	public static final int[] PALETTE = {0xFFFFA0C0, 0xFFA0E0FF, 0xFFFFE080, 0xFFA0FFB0, 0xFFD0B0FF, 0xFFFFC090};

	@Override
	public void init(long seed, Map<String, String> args) {
		rng = new SplittableRandom(seed);
		heroine = GameArgs.s(args, "name", "たまご");
		player = GameArgs.s(args, "player", "あなた");
		script = buildScript(heroine, player);
	}

	/** 流れる文字。{NAME}・{PLAYER} は引数から。 */
	public static List<String> buildScript(String name, String player) {
		List<String> l = new ArrayList<>();
		l.add("STAFF ROLL");
		l.add("企画　amaguri");
		l.add("司令塔　Claude");
		l.add("牧場　Claude");
		l.add("育成と料理　Claude");
		l.add("告白とバトル　Claude");
		l.add("ジゲンシンカ　Claude");
		l.add("呪いの館　Claude");
		l.add("擬態かくれんぼ　Claude");
		l.add("推理と法廷　Claude");
		l.add("逃走レース　Claude");
		l.add("格闘と弾幕　Claude");
		l.add("マップ　Claude");
		l.add("立ち絵とスキン　Claude");
		l.add("登場人物の描画　Claude");
		l.add("ヒロイン　" + clip(name, 6));
		l.add("主人公　" + clip(player, 8));
		l.add("出荷係　ノーリ");
		l.add("行商人　ガラン");
		l.add("探偵　シャロン");
		l.add("助手　ワトソン");
		l.add("友情出演　チビ");
		l.add("背景素材");
		l.add("七三ゆきのアトリエ");
		l.add("背景素材屋さんみにくる");
		l.add("みんちりえ");
		l.add("あそんでくれて");
		l.add("ありがとう！");
		return l;
	}

	private static String clip(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max);
	}

	private void ev(int code, double x, double y, String s, int col, int val) {
		if (evN >= evCode.length) return;
		evCode[evN] = code;
		evX[evN] = x;
		evY[evN] = y;
		evStr[evN] = s;
		evCol[evN] = col;
		evVal[evN] = val;
		evN++;
	}

	/** 経過秒（画面の時計用）。 */
	public int seconds() {
		return t / 20;
	}

	@Override
	public boolean finished() {
		return finished;
	}

	@Override
	public String result() {
		return "end;score=" + score;
	}

	@Override
	public long stateHash() {
		long h = 7;
		h = h * 31 + t;
		h = h * 31 + score;
		h = h * 31 + Math.round(px * 16) + Math.round(py * 16) * 3;
		h = h * 31 + bullets.size() * 13L + shots.size() * 7L + lines.size();
		h = h * 31 + bossState * 100 + inv;
		return h ^ mix;
	}

	private static int cellW(String ch) {
		return ch.charAt(0) < 128 ? 9 : 14;
	}

	private void spawnLine(String text) {
		Line ln = new Line();
		int idx = lines.size();
		ln.pattern = idx % 5;
		ln.y = -14;
		ln.vy = 0.46;
		ln.startT = t;
		ln.fireT = 90 + rng.nextInt(30);
		int total = 0;
		for (int i = 0; i < text.length(); i++) total += cellW(text.substring(i, i + 1));
		double ox = -total / 2.0;
		int col = PALETTE[idx % PALETTE.length];
		for (int i = 0; i < text.length(); i++) {
			String c = text.substring(i, i + 1);
			int cw = cellW(c);
			Ch ch = new Ch();
			ch.s = c;
			ch.cell = cw;
			ch.ox = ox + cw / 2.0;
			ox += cw;
			ch.hp = ch.maxHp = c.equals("　") || c.equals(" ") ? 0 : 2;
			ch.alive = ch.hp > 0;
			ch.line = idx;
			ch.color = col;
			ln.chars.add(ch);
			if (ch.alive) ln.total++;
		}
		double half = total / 2.0 + 6;
		ln.x = half + rng.nextInt((int) Math.max(1, FW - 2 * half));
		ln.vx = (idx % 2 == 0 ? 0.22 : -0.22);
		lines.add(ln);
	}

	@Override
	public void tick(int input) {
		evN = 0;
		int pressed = In.pressed(input, prevInput);
		prevInput = input;
		if (finished) return;
		t++;
		if (bannerT > 0) bannerT--;
		if (inv > 0) inv--;
		if (hurtFlash > 0) hurtFlash--;
		if (comboT > 0 && --comboT == 0) combo = 0;
		if (bombT > 0) bombT--;

		// 自機
		slow = (input & In.SUB) != 0;
		double sp = slow ? 1.0 : 2.5;
		double dx = 0, dy = 0;
		if ((input & In.LEFT) != 0) dx -= 1;
		if ((input & In.RIGHT) != 0) dx += 1;
		if ((input & In.UP) != 0) dy -= 1;
		if ((input & In.DOWN) != 0) dy += 1;
		if (dx != 0 && dy != 0) {
			dx *= 0.7071;
			dy *= 0.7071;
		}
		prevPx = px;
		if (bossState != 4) {
			px = Math.max(8, Math.min(FW - 8, px + dx * sp));
			py = Math.max(24, Math.min(FH - 12, py + dy * sp));
		}
		// ボム
		if ((pressed & (In.OK | In.SPECIAL)) != 0 && bombs > 0 && bossState != 4 && bombT == 0) {
			bombs--;
			bombT = 40;
			inv = Math.max(inv, 70);
			bullets.clear();
			for (Line ln : lines) for (Ch c : ln.chars) if (c.alive && c.y > -10 && !c.boss) damage(ln, c, 2, false);
			for (Line ln : lines) for (Ch c : ln.chars) if (c.alive && c.boss) damage(ln, c, 6, false);
			ev(EV_BOMB, px, py, null, 0, 0);
		}
		// パワーアップ
		int want = t >= 2700 ? 4 : t >= 1800 ? 3 : t >= 800 ? 2 : 1;
		if (want > power) {
			power = want;
			banner = "POWER UP!";
			bannerT = 50;
			ev(EV_POWER, px, py, null, 0, power);
		}
		// ショット（自動連射）
		if (bossState != 4 && ++shotT >= 4) {
			shotT = 0;
			fireShots();
		}
		// 出現
		while (spawnIdx < script.size() && t >= 80 + spawnIdx * 115) {
			spawnLine(script.get(spawnIdx));
			spawnIdx++;
			if (spawnIdx == 1) {
				banner = "STAFF ROLL";
				bannerT = 60;
			}
		}
		if (t == BOSS_START) {
			bossState = 1;
			spawnBoss();
			banner = "WARNING!";
			bannerT = 80;
			ev(EV_BOSS, FW / 2.0, 40, null, 0, 0);
		}
		// 敵（行）
		for (Line ln : lines) stepLine(ln);
		stepShots();
		stepBullets();
		// ボスの状態
		if (bossState >= 1 && bossState <= 2) {
			Line b = lines.get(lines.size() - 1);
			boolean allDead = true;
			for (Ch c : b.chars) if (c.alive) allDead = false;
			if (bossState == 1 && b.y >= 78) bossState = 2;
			if (allDead) endBoss(true);
			else if (t >= BOSS_LIMIT) endBoss(false);
		}
		if (bossState == 3) {
			endT++;
			if (endT == 40) {
				bossState = 4;
				endT = 0;
				ev(EV_END, FW / 2.0, FH / 2.0, null, 0, 0);
			}
		} else if (bossState == 4) {
			endT++;
			if (endT >= END_WAIT) finished = true;
		}
		// 死んだ行を片付ける
		lines.removeIf(l -> !l.boss && l.y > FH + 30);
		mix = mix * 3 + score;
	}

	private void endBoss(boolean killed) {
		bossState = 3;
		endT = 0;
		bullets.clear();
		Line b = lines.get(lines.size() - 1);
		for (Ch c : b.chars) {
			if (c.alive) {
				c.alive = false;
				ev(EV_BOSS_BREAK, c.x, c.y, c.s, c.color, 0);
			}
		}
		if (killed) {
			score += 20000;
			banner = "PERFECT BREAK!  +20000";
		} else {
			banner = "THANK YOU!";
		}
		bannerT = 90;
		ev(EV_BOSS_DOWN, FW / 2.0, 80, null, 0, killed ? 1 : 0);
	}

	private void spawnBoss() {
		Line ln = new Line();
		ln.boss = true;
		ln.pattern = 9;
		ln.y = -40;
		ln.vy = 0.65;
		ln.x = FW / 2.0;
		ln.vx = 0.5;
		ln.fireT = 100;
		ln.startT = t;
		String[] letters = {"T", "H", "E", "E", "N", "D"};
		double cw = 32;
		double ox = -cw * 3 + cw / 2;
		for (int i = 0; i < 6; i++) {
			Ch ch = new Ch();
			ch.s = letters[i];
			ch.boss = true;
			ch.size = 3.6;
			ch.cell = (int) cw;
			ch.ox = ox + i * cw + (i >= 3 ? 12 : 0) - 6;
			ch.hp = ch.maxHp = 46;
			ch.color = i % 2 == 0 ? 0xFFFFE070 : 0xFFFF90B0;
			ch.line = lines.size();
			ln.chars.add(ch);
			ln.total++;
		}
		lines.add(ln);
	}

	private void fireShots() {
		int k = power;
		addShot(px - 4, py - 8, 0, -6.2, 0);
		addShot(px + 4, py - 8, 0, -6.2, 0);
		if (k >= 2) {
			addShot(px - 9, py - 4, -0.6, -5.8, 1);
			addShot(px + 9, py - 4, 0.6, -5.8, 1);
		}
		if (k >= 3) {
			addShot(px - 12, py, -1.5, -5.4, 1);
			addShot(px + 12, py, 1.5, -5.4, 1);
		}
		if (k >= 4) {
			addShot(px, py - 10, 0, -6.6, 1);
		}
		ev(EV_SHOT, px, py, null, 0, 0);
	}

	private void addShot(double x, double y, double vx, double vy, int kind) {
		Shot s = new Shot();
		s.x = x;
		s.y = y;
		s.vx = vx;
		s.vy = vy;
		s.kind = kind;
		shots.add(s);
	}

	private void stepLine(Line ln) {
		if (ln.boss) {
			if (bossState >= 3) return;
			if (ln.y < 78) ln.y += ln.vy;
			ln.x += ln.vx;
			if (ln.x > FW / 2.0 + 14) ln.vx = -Math.abs(ln.vx);
			if (ln.x < FW / 2.0 - 14) ln.vx = Math.abs(ln.vx);
		} else {
			ln.y += ln.vy;
			ln.x += ln.vx;
			double half = 0;
			for (Ch c : ln.chars) half = Math.max(half, Math.abs(c.ox) + 8);
			if (ln.x < half) ln.vx = Math.abs(ln.vx);
			if (ln.x > FW - half) ln.vx = -Math.abs(ln.vx);
		}
		int alive = 0;
		for (int i = 0; i < ln.chars.size(); i++) {
			Ch c = ln.chars.get(i);
			c.x = ln.x + c.ox;
			double bob = ln.boss ? tri(t + i * 9, 60) * 3 : tri(t + i * 7, 40) * 2.2;
			c.y = ln.y + bob;
			if (c.flash > 0) c.flash--;
			if (c.alive) alive++;
		}
		// 撃ってくる（画面に出ている間・ボスは戦闘中）
		if (alive == 0) return;
		boolean canFire = ln.boss ? bossState == 2 : (ln.y > 6 && ln.y < 180);
		if (!canFire) return;
		if (--ln.fireT > 0) return;
		fire(ln, alive);
	}

	private static double tri(int t, int period) {
		int m = Math.floorMod(t, period);
		double x = m / (double) period * 4;
		return x < 1 ? x : x < 3 ? 2 - x : x - 4;
	}

	private Ch pickAlive(Line ln) {
		int n = 0;
		for (Ch c : ln.chars) if (c.alive) n++;
		if (n == 0) return null;
		int k = rng.nextInt(n);
		for (Ch c : ln.chars) if (c.alive && k-- == 0) return c;
		return null;
	}

	private void bullet(double x, double y, double vx, double vy, int kind, int shape) {
		if (bullets.size() > 420) return;
		Bullet b = new Bullet();
		b.x = x;
		b.y = y;
		b.vx = vx;
		b.vy = vy;
		b.kind = kind;
		b.shape = shape;
		b.r = shape == 2 ? 6 : shape == 1 ? 2.6 : 3.2;
		bullets.add(b);
	}

	private void aimed(double x, double y, double speed, int kind, int shape, int spreadIdx) {
		double ax = px - x, ay = py - y;
		double len = Math.sqrt(ax * ax + ay * ay);
		if (len < 1) len = 1;
		double vx = ax / len * speed, vy = ay / len * speed;
		if (spreadIdx != 0) {
			// 少し回す（約 ±12°）
			double c = 0.978, s = 0.208 * spreadIdx;
			double nx = vx * c - vy * s, ny = vx * s + vy * c;
			vx = nx;
			vy = ny;
		}
		bullet(x, y, vx, vy, kind, shape);
	}

	private void fire(Line ln, int alive) {
		if (ln.boss) {
			fireBoss(ln, alive);
			return;
		}
		Ch c = pickAlive(ln);
		if (c == null) return;
		int kind = ln.chars.get(0).color == PALETTE[0] ? 0 : (ln.pattern + 2) % 8;
		switch (ln.pattern) {
			case 0 -> { // 狙い撃ち
				aimed(c.x, c.y + 6, 1.35, 0, 0, 0);
				ln.fireT = 70 + rng.nextInt(20);
			}
			case 1 -> { // 3 way
				for (int i = -1; i <= 1; i++) aimed(c.x, c.y + 6, 1.2, 4, 1, i);
				ln.fireT = 90 + rng.nextInt(20);
			}
			case 2 -> { // 輪っか
				int off = rng.nextInt(2);
				for (int k = off; k < 24; k += 3) bullet(c.x, c.y + 4, DIR[k][0] * 0.95, DIR[k][1] * 0.95, 5, 0);
				ln.fireT = 120 + rng.nextInt(20);
			}
			case 3 -> { // 雨
				for (int i = 0; i < 4; i++) {
					Ch d = pickAlive(ln);
					if (d != null) bullet(d.x, d.y + 6, 0, 1.0 + rng.nextInt(3) * 0.15, 2, 1);
				}
				ln.fireT = 60 + rng.nextInt(15);
			}
			default -> { // 渦巻き（数発に分けて）
				int idx = (int) ((t / 4) % 24);
				bullet(c.x, c.y + 4, DIR[idx][0] * 1.05, Math.abs(DIR[idx][1]) * 1.05 + 0.2, 3, 0);
				bullet(c.x, c.y + 4, DIR[(idx + 12) % 24][0] * 1.05, Math.abs(DIR[(idx + 12) % 24][1]) * 1.05 + 0.2, 3, 0);
				ln.fireT = 9;
				ln.pattern = 4;
				if (rng.nextInt(12) == 0) ln.fireT = 100;
			}
		}
	}

	private void fireBoss(Line ln, int alive) {
		int phase = alive > 4 ? 0 : alive > 2 ? 1 : 2;
		int n = (t / 8) % 24;
		Ch c = pickAlive(ln);
		if (c == null) return;
		switch ((t / 100) % 3) {
			case 0 -> {
				for (int k = 0; k < 24; k += 2) bullet(c.x, c.y + 10, DIR[(k + n) % 24][0] * 1.0, DIR[(k + n) % 24][1] * 1.0, 0, 0);
				ln.fireT = 34 - phase * 6;
			}
			case 1 -> {
				for (int i = -2; i <= 2; i++) aimed(c.x, c.y + 12, 1.35, 4, 1, i);
				ln.fireT = 28 - phase * 5;
			}
			default -> {
				for (int i = 0; i < 6 + phase * 2; i++) bullet(8 + rng.nextInt(FW - 16), -4, 0, 0.95 + rng.nextInt(4) * 0.12, 2, 2);
				ln.fireT = 40 - phase * 8;
			}
		}
	}

	private void stepShots() {
		for (Shot s : shots) {
			s.x += s.vx;
			s.y += s.vy;
		}
		shots.removeIf(s -> s.y < -12 || s.x < -10 || s.x > FW + 10);
		// 命中
		for (Shot s : new ArrayList<>(shots)) {
			boolean used = false;
			for (Line ln : lines) {
				for (Ch c : ln.chars) {
					if (!c.alive) continue;
					double hw = c.boss ? 15 : c.cell / 2.0 + 1, hh = c.boss ? 18 : 8;
					if (Math.abs(s.x - c.x) < hw && Math.abs(s.y - c.y) < hh && c.y > -4) {
						damage(ln, c, 1, true);
						used = true;
						break;
					}
				}
				if (used) break;
			}
			if (used) shots.remove(s);
		}
	}

	private void damage(Line ln, Ch c, int amount, boolean byShot) {
		if (!c.alive) return;
		if (c.boss && bossState < 2) return;
		c.hp -= amount;
		c.flash = 3;
		hits++;
		if (c.hp > 0) {
			if (byShot) {
				score += c.boss ? 10 : 5;
				if ((hits & 3) == 0) ev(EV_HIT, c.x, c.y, null, 0, 0);
			}
			return;
		}
		c.alive = false;
		kills++;
		combo = comboT > 0 ? combo + 1 : 1;
		comboT = 24;
		int mult = Math.min(5, 1 + combo / 4);
		int pts = c.boss ? 2000 * 1 : 100 * mult;
		score += pts;
		ev(c.boss ? EV_BOSS_BREAK : EV_BREAK, c.x, c.y, c.s, c.color, pts);
		// 行を全部崩したらボーナス
		boolean left = false;
		for (Ch d : ln.chars) if (d.alive) left = true;
		if (!left && !ln.boss && !ln.cleared) {
			ln.cleared = true;
			score += 1000;
			ev(EV_LINE_CLEAR, ln.x, c.y, null, 0, 1000);
		}
	}

	private void stepBullets() {
		for (Bullet b : bullets) {
			b.x += b.vx;
			b.y += b.vy;
		}
		bullets.removeIf(b -> b.x < -16 || b.x > FW + 16 || b.y < -16 || b.y > FH + 16);
		if (inv > 0 || bossState >= 3) return;
		for (Bullet b : bullets) {
			double dx = b.x - px, dy = b.y - py;
			double rr = b.r + 2.2;
			if (dx * dx + dy * dy < rr * rr) {
				hit();
				break;
			}
		}
	}

	private void hit() {
		inv = 90;
		hurtFlash = 20;
		int loss = Math.min(score, 400);
		score -= loss;
		combo = 0;
		ev(EV_HURT, px, py, null, 0, loss);
		// 近くの弾を消す
		bullets.removeIf(b -> (b.x - px) * (b.x - px) + (b.y - py) * (b.y - py) < 45 * 45);
	}
}
