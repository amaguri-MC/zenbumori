package amaguri.zenbumori.fight.client;

import amaguri.zenbumori.client.game.GameArgs;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.In;
import amaguri.zenbumori.farm.client.HelpGate;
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
	public static final int BOSS_START = 3000, BOSS_LIMIT = 3780, END_WAIT = 200;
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

	/** 文字のまわりに出る別の敵。kind 0=呪いのかけら（小）、1=目玉（中）。 */
	public static final class Enemy {
		public double x, y, vx, vy, baseX;
		public int kind, hp, maxHp, fireT, age, flash;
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
	public final List<Enemy> enemies = new ArrayList<>();
	/** 流れるスタッフロール（見出しか名前）。rollOff は先頭からの縦位置、rollY は流れた量。 */
	public final List<String> rollText = new ArrayList<>();
	public final List<Boolean> rollHead = new ArrayList<>();
	public final List<Integer> rollOff = new ArrayList<>();
	public double rollY;
	public int rollLen;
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
	public int hitsTaken;
	public String spellName = "";
	public int spellT, lastSpell = -1;
	public static final String[] SPELLS = {"環符「ぐるぐる文字」", "狙符「三筋の終幕」", "雨符「エンドロール大雨」"};

	public int lives() {
		return Math.max(0, 3 - hitsTaken);
	}

	// イベント（このtickの分）
	public final int[] evCode = new int[48];
	public final double[] evX = new double[48], evY = new double[48];
	public final String[] evStr = new String[48];
	public final int[] evCol = new int[48], evVal = new int[48];
	public int evN;

	private SplittableRandom rng = new SplittableRandom(1);
	private boolean finished;
	/** 開始時の「遊び方」画面（開いている間は sim を進めない）。 */
	public final HelpGate gate = new HelpGate();
	private int spawnIdx;
	private int prevInput;
	private int shotT;
	private List<String> script = new ArrayList<>();
	private long mix;

	public static final int[] PALETTE = {0xFFFFA0C0, 0xFFA0E0FF, 0xFFFFE080, 0xFFA0FFB0, 0xFFD0B0FF, 0xFFFFC090};

	@Override
	public void init(long seed, Map<String, String> args) {
		gate.init(args);
		rng = new SplittableRandom(seed);
		heroine = GameArgs.s(args, "name", "たまご");
		player = GameArgs.s(args, "player", "あなた");
		script = buildScript(heroine, player);
		int off = 0;
		for (String line : script) {
			boolean head = line.startsWith("#");
			if (head && off > 0) off += 14;
			rollText.add(head ? line.substring(1) : line);
			rollHead.add(head);
			rollOff.add(off);
			off += head ? 20 : 17;
		}
		rollLen = off;
	}

	/** スタッフロールの内容。先頭が "#" なら見出し。Claude の名前は入れない（人ではなくツール）。 */
	public static List<String> buildScript(String name, String player) {
		List<String> l = new ArrayList<>();
		l.add("#企画・制作");
		l.add("amaguri");
		l.add("#背景素材");
		l.add("七三ゆきのアトリエ");
		l.add("背景素材屋さんみにくる");
		l.add("みんちりえ");
		l.add("#立ち絵素材");
		l.add("おもち屋");
		l.add("#ヒロイン");
		l.add(clip(name, 10));
		l.add("#主人公");
		l.add(clip(player, 12));
		l.add("#出演");
		l.add("ノーリ");
		l.add("ガラン");
		l.add("探偵");
		l.add("ワトソン");
		l.add("チビ");
		l.add("#あそんでくれて");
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
		h = h * 31 + gate.hash();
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

	private void spawnEnemy(int kind, double x, double y) {
		Enemy e = new Enemy();
		e.kind = kind;
		e.x = x;
		e.baseX = x;
		e.y = y;
		e.vy = kind == 0 ? 0.9 : 0.5;
		e.hp = e.maxHp = kind == 0 ? 2 : 9;
		e.fireT = 30 + rng.nextInt(40);
		enemies.add(e);
	}

	private void spawnWaves() {
		// 呪いのかけら：数体ずつ左右から降りてくる
		if (t >= 100 && t < BOSS_START - 200 && t % 90 == 0) {
			int n = 3 + (t / 90) % 3;
			double x0 = 24 + rng.nextInt(FW - 48 - n * 18);
			for (int i = 0; i < n; i++) spawnEnemy(0, x0 + i * 18, -10 - i * 10);
		}
		// 目玉：ときどき
		if (t >= 400 && t < BOSS_START - 300 && t % 380 == 0) spawnEnemy(1, 40 + rng.nextInt(FW - 80), -14);
	}

	@Override
	public void tick(int input) {
		evN = 0;
		if (gate.open) {
			gate.tick(input);
			return;
		}
		input = gate.filter(input);
		int pressed = In.pressed(input, prevInput);
		prevInput = input;
		if (finished) return;
		t++;
		if (bannerT > 0) bannerT--;
		if (spellT > 0) spellT--;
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
			for (Enemy en : enemies) if (en.hp > 0) hurtEnemy(en, 4, false);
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
		if (t == 10) {
			banner = "STAFF ROLL";
			bannerT = 60;
		}
		if (t > 30 && bossState < 3) rollY += 0.27;
		if (bossState < 1) spawnWaves();
		stepEnemies();
		if (t == BOSS_START) {
			bossState = 1;
			spawnBoss();
			banner = "WARNING!";
			bannerT = 80;
			ev(EV_BOSS, FW / 2.0, 40, null, 0, 0);
		}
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
		enemies.removeIf(en -> en.hp <= 0 || en.y > FH + 24);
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
		int sp = (t / 100) % 3;
		if (sp != lastSpell) {
			lastSpell = sp;
			spellName = SPELLS[sp];
			spellT = 110;
		}
		switch (sp) {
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
			for (Enemy en : enemies) {
				if (en.hp <= 0 || en.y < -4) continue;
				double hw = en.kind == 0 ? 8 : 12, hh = en.kind == 0 ? 8 : 12;
				if (Math.abs(s.x - en.x) < hw && Math.abs(s.y - en.y) < hh) {
					hurtEnemy(en, 1, true);
					used = true;
					break;
				}
			}
			if (used) {
				shots.remove(s);
				continue;
			}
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

	private void stepEnemies() {
		for (Enemy en : enemies) {
			if (en.hp <= 0) continue;
			en.age++;
			if (en.flash > 0) en.flash--;
			en.y += en.vy;
			en.x = en.baseX + tri(en.age + (int) en.baseX, en.kind == 0 ? 90 : 160) * (en.kind == 0 ? 22 : 34);
			if (en.y > 8 && en.y < FH - 90 && --en.fireT <= 0) {
				if (en.kind == 0) {
					aimed(en.x, en.y + 6, 1.35, 5, 0, 0);
					en.fireT = 90 + rng.nextInt(40);
				} else {
					int off = rng.nextInt(2);
					for (int k = off; k < 24; k += 3) bullet(en.x, en.y + 6, DIR[k][0] * 0.95, DIR[k][1] * 0.95, 4, 0);
					aimed(en.x, en.y + 6, 1.5, 0, 2, 0);
					en.fireT = 110 + rng.nextInt(30);
				}
			}
		}
	}

	private void hurtEnemy(Enemy en, int amount, boolean byShot) {
		en.hp -= amount;
		en.flash = 3;
		hits++;
		if (en.hp > 0) {
			if (byShot) {
				score += 5;
				if ((hits & 3) == 0) ev(EV_HIT, en.x, en.y, null, 0, 0);
			}
			return;
		}
		kills++;
		combo = comboT > 0 ? combo + 1 : 1;
		comboT = 24;
		int mult = Math.min(5, 1 + combo / 4);
		int pts = (en.kind == 0 ? 100 : 500) * mult;
		score += pts;
		ev(EV_BREAK, en.x, en.y, en.kind == 0 ? "呪" : "眼", en.kind == 0 ? 0xFFB070FF : 0xFFFF7090, pts);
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
		hitsTaken++;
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
