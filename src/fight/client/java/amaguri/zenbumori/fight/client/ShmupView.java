package amaguri.zenbumori.fight.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.game.GameView;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/** エンドロール弾幕シューティングの描画。縦長の枠（224x288 の世界）の左右に飾りとスコア。 */
public final class ShmupView implements GameView {
	private final ShmupSim sim;
	private final Random vr = new Random(77);
	private final double[][] stars = new double[70][3];
	private final List<double[]> shards = new ArrayList<>(); // x,y,vx,vy,life,color,size
	private final List<Object[]> ghosts = new ArrayList<>(); // x,y,str,color,life,scale
	private final List<Object[]> floats = new ArrayList<>(); // x,y,str,life,color
	private int frame;
	private int shotSnd;
	private int bombFx;
	private int flashFx;

	public ShmupView(ShmupSim sim) {
		amaguri.zenbumori.farm.client.HintBar.reset();
		this.sim = sim;
		for (double[] s : stars) {
			s[0] = vr.nextDouble() * ShmupSim.FW;
			s[1] = vr.nextDouble() * ShmupSim.FH;
			s[2] = 0.3 + vr.nextDouble() * 1.2;
		}
	}

	// ---------------------------------------------------------------- 音・演出の種

	private static final int[][] CHORDS = {{0, 3, 7, 12}, {-4, 0, 4, 9}, {-2, 2, 5, 10}, {-5, -1, 2, 7}};
	private static final float[] PENTA = {0.5f, 0.56f, 0.63f, 0.75f, 0.84f, 1.0f, 1.12f, 1.26f, 1.5f, 1.68f, 2.0f};

	private static float pitch(int semi) {
		return (float) Math.max(0.5, Math.min(2.0, Math.pow(2.0, (semi - 6) / 12.0)));
	}

	@Override
	public void afterTick() {
		hints();
		for (int i = 0; i < sim.evN; i++) {
			double x = sim.evX[i], y = sim.evY[i];
			switch (sim.evCode[i]) {
				case ShmupSim.EV_SHOT -> {
					if (++shotSnd % 3 == 0) Sfx.play("minecraft:block.note_block.hat", 2.0f);
				}
				case ShmupSim.EV_HIT -> Sfx.play("minecraft:entity.experience_orb.pickup", 1.8f);
				case ShmupSim.EV_BREAK -> {
					Sfx.play("minecraft:block.note_block.xylophone", PENTA[Math.min(10, Math.max(0, sim.combo))]);
					crumble(x, y, sim.evStr[i], sim.evCol[i], 1.8f, 7);
					floats.add(new Object[] {x, y - 6, "+" + sim.evVal[i], 28, 0xFFFFFFFF});
				}
				case ShmupSim.EV_BOSS_BREAK -> {
					Sfx.play("minecraft:entity.generic.explode", 1.2f);
					crumble(x, y, sim.evStr[i], sim.evCol[i], 5.2f, 26);
					if (sim.evVal[i] > 0) floats.add(new Object[] {x, y - 14, "+" + sim.evVal[i], 40, 0xFFFFE060});
					flashFx = 6;
				}
				case ShmupSim.EV_LINE_CLEAR -> {
					Sfx.play("minecraft:entity.player.levelup", 1.4f);
					floats.add(new Object[] {x, y - 14, "CLEAR +1000", 44, 0xFF90FFB0});
				}
				case ShmupSim.EV_HURT -> {
					Sfx.play("minecraft:entity.player.hurt", 1.1f);
					floats.add(new Object[] {x, y - 12, "-" + sim.evVal[i], 36, 0xFFFF6060});
				}
				case ShmupSim.EV_BOMB -> {
					Sfx.play("minecraft:entity.generic.explode", 0.9f);
					bombFx = 28;
				}
				case ShmupSim.EV_BOSS -> Sfx.play("minecraft:entity.ender_dragon.growl", 0.9f);
				case ShmupSim.EV_POWER -> Sfx.play("minecraft:block.note_block.pling", 1.7f);
				case ShmupSim.EV_BOSS_DOWN -> Sfx.play("minecraft:entity.firework_rocket.blast", 1.0f);
				case ShmupSim.EV_END -> Sfx.play("minecraft:ui.toast.challenge_complete", 1.0f);
				default -> {}
			}
		}
		// BGM：やさしいアルペジオ
		if (sim.bossState < 4 && sim.t % 5 == 0) {
			boolean boss = sim.bossState >= 1;
			int bar = (sim.t / 40) % 4, step = (sim.t / 5) % 8;
			int[] ch = CHORDS[bar];
			int note = ch[new int[] {0, 1, 2, 3, 2, 1, 2, 3}[step]];
			Sfx.play("minecraft:block.note_block.chime", pitch(note + (boss ? -5 : 0)));
			if (step % 4 == 0) Sfx.play("minecraft:block.note_block.bass", pitch(ch[0] - 12 + 6));
			if (boss && step % 2 == 0) Sfx.play("minecraft:block.note_block.basedrum", 0.8f);
		}
	}

	private void crumble(double x, double y, String s, int col, float scale, int n) {
		ghosts.add(new Object[] {x, y, s == null ? "" : s, col, 14, scale});
		for (int i = 0; i < n; i++) {
			double a = vr.nextDouble() * 6.283;
			double sp = 0.6 + vr.nextDouble() * (scale > 3 ? 3.5 : 1.8);
			shards.add(new double[] {x + (vr.nextDouble() - 0.5) * 8 * (scale / 1.8), y + (vr.nextDouble() - 0.5) * 8, Math.cos(a) * sp, Math.sin(a) * sp - 1,
				26 + vr.nextInt(14), col, scale > 3 ? 3 : 2});
		}
	}

	// ---------------------------------------------------------------- 描画

	private void hints() {
		if (sim.gate.open) return;
		for (int i = 0; i < sim.evN; i++) {
			switch (sim.evCode[i]) {
				case ShmupSim.EV_BOMB -> amaguri.zenbumori.farm.client.HintBar.offer("shmup.bomb", "ボム：画面の弾を全部消して、敵に大ダメージ。使える数は ◆ の数だけ");
				case ShmupSim.EV_HURT -> amaguri.zenbumori.farm.client.HintBar.offer("shmup.hurt", "被弾！ ★が減ってスコアも下がる。でも、やられてもエンドロールは続くよ");
				case ShmupSim.EV_POWER -> amaguri.zenbumori.farm.client.HintBar.offer("shmup.power", "パワーアップ！ ショットが強くなった（POWER ゲージ）");
				case ShmupSim.EV_BOSS -> amaguri.zenbumori.farm.client.HintBar.offer("shmup.boss", "WARNING！ 最後の「THE END」が来た。弾幕をよけながら撃ち崩そう");
				case ShmupSim.EV_LINE_CLEAR -> amaguri.zenbumori.farm.client.HintBar.offer("shmup.clear", "1 列ぜんぶ崩すと、クリアボーナスが入る");
				default -> {}
			}
		}
		if (sim.slow) amaguri.zenbumori.farm.client.HintBar.offer("shmup.slow", "ゆっくり移動（Shift）：細かく動けるので、弾のすき間をぬけやすい");
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		renderGame(g, font, w, h, partial);
		if (sim.gate.open) {
			amaguri.zenbumori.farm.client.HelpCard.render(g, font, w, h, amaguri.zenbumori.farm.client.HelpPages.of("shmup", null), sim.gate.shortMode, sim.gate.t);
		} else {
			amaguri.zenbumori.farm.client.HintBar.draw(g, font, w, 14);
			amaguri.zenbumori.farm.client.HelpCard.objective(g, font, w, 2, "もくてき：弾をよけて、最後の「THE END」まで進もう！");
		}
	}

	private void renderGame(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		frame++;
		float fieldH = h - 10f;
		float s = fieldH / ShmupSim.FH;
		float fieldW = ShmupSim.FW * s;
		int fx0 = Math.round((w - fieldW) / 2f), fy0 = 5;
		int fw = Math.round(fieldW), fh = Math.round(fieldH);
		drawSide(g, w, h, fx0, fw);
		g.fill(fx0 - 3, fy0 - 3, fx0 + fw + 3, fy0 + fh + 3, 0xFF1A1030);
		g.fill(fx0 - 2, fy0 - 2, fx0 + fw + 2, fy0 + fh + 2, 0xFFFFD070);
		g.fill(fx0 - 1, fy0 - 1, fx0 + fw + 1, fy0 + fh + 1, 0xFF3A2860);
		g.enableScissor(fx0, fy0, fx0 + fw, fy0 + fh);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(fx0, fy0);
		pose.scale(s, s);
		drawField(g, font, partial);
		pose.popMatrix();
		g.disableScissor();
		drawPanels(g, font, w, h, fx0, fw);
	}

	private void drawSide(GuiGraphicsExtractor g, int w, int h, int fx0, int fw) {
		Art.Tex side = Art.get("fight/shmup_side");
		g.fillGradient(0, 0, w, h, 0xFF140C26, 0xFF2A1848);
		if (side == null) return;
		int tw = Math.max(24, Math.round(72 * h / 270f));
		for (int x = fx0 - tw; x > -tw; x -= tw) Draw.image(g, side, x, 0, tw, h);
		for (int x = fx0 + fw; x < w; x += tw) {
			Draw.regionFlipped(g, side, x, 0, tw, h, 0, 0, side.w(), side.h());
		}
	}

	private void drawField(GuiGraphicsExtractor g, Font font, float partial) {
		int FW = ShmupSim.FW, FH = ShmupSim.FH;
		// 背景（ゆっくり流れる夜空）
		g.fillGradient(0, 0, FW, FH, 0xFF10082A, 0xFF241446);
		for (double[] st : stars) {
			int y = (int) ((st[1] + sim.t * st[2] * 0.8) % FH);
			int c = st[2] > 1.0 ? 0xFFFFFFFF : st[2] > 0.6 ? 0xFFB0B0E0 : 0xFF706090;
			g.fill((int) st[0], y, (int) st[0] + 1, y + 1, c);
		}
		if (sim.bossState == 1 || (sim.bossState == 2 && sim.t < ShmupSim.BOSS_START + 200)) {
			int a = (int) (60 + 40 * Math.sin(frame * 0.3));
			g.fill(0, 0, FW, FH, (a << 24) | 0x600010);
		}
		// スタッフロール（映画のように中央を下から上へ。撃てない・消えない）
		for (int i = 0; i < sim.rollText.size(); i++) {
			float y = FH + 10 + sim.rollOff.get(i) - (float) sim.rollY;
			if (y < -20 || y > FH + 6) continue;
			float fade = Math.min(1f, Math.min(y / 40f, (FH - y) / 40f));
			int a = Math.max(0, Math.min(255, (int) (fade * 255)));
			boolean head = sim.rollHead.get(i);
			String txt = sim.rollText.get(i);
			float sc = head ? 1.2f : 1.8f;
			if (head) {
				Draw.centered(g, font, txt, FW / 2f, y, (a << 24) | 0xFFD070, sc);
				int hw = (int) (font.width(txt) * sc / 2) + 6;
				g.fill(FW / 2 - hw, (int) y + 11, FW / 2 + hw, (int) y + 12, (a / 2 << 24) | 0xFFD070);
			} else {
				Draw.centered(g, font, txt, FW / 2f, y, (a << 24) | 0xFFFFFF, sc);
			}
		}
		// 別の敵（呪いのかけら・目玉）
		for (ShmupSim.Enemy en : sim.enemies) if (en.hp > 0) drawEnemy(g, en);
		// ボスの文字
		for (ShmupSim.Line ln : sim.lines) {
			for (ShmupSim.Ch c : ln.chars) {
				if (!c.alive) continue;
				float sc = c.boss ? 5.2f : c.cell < 10 ? 1.5f : 1.8f;
				int col = c.flash > 0 ? 0xFFFFFFFF : c.color;
				if (c.boss) {
					// 大きな文字はふち取り
					int edge = 0xFF301030;
					for (int[] o : new int[][] {{-2, 0}, {2, 0}, {0, -2}, {0, 2}}) Draw.centered(g, font, c.s, (float) c.x + o[0], (float) c.y - 4 * sc + o[1], edge, sc);
					// 体力のゲージ（文字の下）
					int bw = 26;
					g.fill((int) c.x - bw / 2, (int) c.y + 22, (int) c.x + bw / 2, (int) c.y + 25, 0xFF301020);
					g.fill((int) c.x - bw / 2, (int) c.y + 22, (int) c.x - bw / 2 + bw * c.hp / c.maxHp, (int) c.y + 25, 0xFFFF5070);
				}
				Draw.centered(g, font, c.s, (float) c.x, (float) c.y - 4 * sc, col, sc);
			}
		}
		// 崩れる文字の残像
		for (var it = ghosts.iterator(); it.hasNext();) {
			Object[] gh = it.next();
			int life = (Integer) gh[4] - 1;
			if (life <= 0) {
				it.remove();
				continue;
			}
			gh[4] = life;
			float sc = (Float) gh[5] * (1f + (14 - life) * 0.07f);
			int a = Math.min(255, life * 18);
			Draw.centered(g, font, (String) gh[2], ((Double) gh[0]).floatValue(), ((Double) gh[1]).floatValue() - 4 * sc, (a << 24) | ((Integer) gh[3] & 0xFFFFFF), sc);
		}
		for (var it = shards.iterator(); it.hasNext();) {
			double[] p = it.next();
			p[0] += p[2];
			p[1] += p[3];
			p[3] += 0.08;
			if (--p[4] <= 0) {
				it.remove();
				continue;
			}
			int a = (int) Math.min(255, p[4] * 12);
			int sz = (int) p[6];
			g.fill((int) p[0], (int) p[1], (int) p[0] + sz, (int) p[1] + sz, (a << 24) | ((int) p[5] & 0xFFFFFF));
		}
		// 弾
		Art.Tex sp = Art.get("fight/shmup");
		for (ShmupSim.Bullet b : sim.bullets) drawBullet(g, sp, b);
		// 自機のショット
		if (sp != null) {
			for (ShmupSim.Shot sh : sim.shots) {
				if (sh.kind == 0) Draw.region(g, sp, (int) sh.x - 4, (int) sh.y - 6, 9, 12, 85, 25, 10, 13);
				else Draw.region(g, sp, (int) sh.x - 5, (int) sh.y - 4, 11, 8, 104, 26, 11, 8);
			}
		}
		// 自機
		drawPlayer(g, sp, partial);
		// ボム
		if (bombFx > 0) {
			bombFx--;
			int r = (28 - bombFx) * 9;
			int a = bombFx * 7;
			g.fill(0, 0, FW, FH, (Math.min(120, bombFx * 5) << 24) | 0xFFFFE0);
			ring(g, (int) sim.px, (int) sim.py, r, (a << 24) | 0xFFC0E0);
		}
		if (flashFx > 0) {
			g.fill(0, 0, FW, FH, ((flashFx-- * 20) << 24) | 0xFFFFFF);
		}
		for (var it = floats.iterator(); it.hasNext();) {
			Object[] f = it.next();
			int life = (Integer) f[3] - 1;
			if (life <= 0) {
				it.remove();
				continue;
			}
			f[3] = life;
			f[1] = ((Double) f[1]) - 0.35;
			int a = Math.min(255, life * 14);
			Draw.centered(g, font, (String) f[2], ((Double) f[0]).floatValue(), ((Double) f[1]).floatValue(), (a << 24) | ((Integer) f[4] & 0xFFFFFF), 0.9f);
		}
		if (sim.hurtFlash > 0) g.fill(0, 0, FW, FH, ((sim.hurtFlash * 4) << 24) | 0xFF2020);
		// スペルカード風の宣言（ボスの攻撃が変わるたび）
		if (sim.spellT > 0 && sim.bossState == 2) {
			float e = Math.min(1f, (110 - sim.spellT) / 8f);
			int a = Math.min(255, sim.spellT * 12);
			int w2 = (int) (FW * e);
			g.fill(FW - w2, 6, FW, 20, (Math.min(200, a) << 24) | 0x601030);
			g.fill(FW - w2, 20, FW, 21, (a << 24) | 0xFFD070);
			String nm = sim.spellName;
			Draw.text(g, font, nm, FW - font.width(nm) * 0.9f - 6, 9, (a << 24) | 0xFFFFFF, 0.9f);
		}
		// バナー
		if (sim.bannerT > 0) {
			int a = Math.min(255, sim.bannerT * 10);
			float sc = sim.banner.length() > 10 ? 1.6f : 2.4f;
			Draw.centered(g, font, sim.banner, FW / 2f + 1, 101, (a << 24) | 0x301040, sc);
			Draw.centered(g, font, sim.banner, FW / 2f, 100, (a << 24) | (sim.banner.startsWith("WARN") ? 0xFF4060 : 0xFFE060), sc);
		}
		// おしまい
		if (sim.bossState == 4) {
			float e = Math.min(1f, sim.endT / 30f);
			g.fill(0, 0, FW, FH, ((int) (e * 150) << 24) | 0x080418);
			float sc = 3.4f + (1 - e) * 3f;
			for (int[] o : new int[][] {{-2, 0}, {2, 0}, {0, -2}, {0, 2}}) Draw.centered(g, font, "THE END", FW / 2f + o[0], 104 + o[1], 0xFF602000, sc);
			Draw.centered(g, font, "THE END", FW / 2f, 104, 0xFFFFE060, sc);
			if (sim.endT > 40) Draw.centered(g, font, "SCORE  " + sim.score, FW / 2f, 160, 0xFFFFFFFF, 1.5f);
		}
	}

	private static final String[] SHARD = {
		"....X....", "...XXX...", "..XXXXX..", "..XXHXX..", ".XXXHXXX.", ".XXXXXXX.", "..XXXXX..", "..XXXXX..", "...XXX...", "....X...."};

	private void drawEnemy(GuiGraphicsExtractor g, ShmupSim.Enemy en) {
		int cx = (int) Math.round(en.x), cy = (int) Math.round(en.y);
		boolean fl = en.flash > 0;
		if (en.kind == 0) {
			int u = 2, x0 = cx - 9, y0 = cy - 10;
			int fill = fl ? 0xFFFFFFFF : 0xFFA060F0, hi = fl ? 0xFFFFFFFF : 0xFFE0C0FF, edge = 0xFF40186A;
			for (int pass = 0; pass < 2; pass++) {
				for (int r = 0; r < SHARD.length; r++) {
					for (int c = 0; c < 9; c++) {
						char ch = SHARD[r].charAt(c);
						if (ch == '.') continue;
						int x = x0 + c * u, y = y0 + r * u;
						if (pass == 0) g.fill(x - 1, y - 1, x + u + 1, y + u + 1, edge);
						else g.fill(x, y, x + u, y + u, ch == 'H' ? hi : fill);
					}
				}
			}
			g.fill(cx - 2, cy - 1, cx + 2, cy + 1, 0xFFFF4060);
		} else {
			int rr = 12;
			for (int dy = -rr; dy <= rr; dy++) {
				int hw = (int) Math.sqrt(rr * rr - dy * dy);
				g.fill(cx - hw - 1, cy + dy, cx + hw + 1, cy + dy + 1, 0xFF501020);
				g.fill(cx - hw, cy + dy, cx + hw, cy + dy + 1, fl ? 0xFFFFFFFF : 0xFFF8F0F0);
			}
			int ix = (int) Math.max(-5, Math.min(5, (sim.px - en.x) / 12));
			g.fill(cx + ix - 5, cy - 5, cx + ix + 5, cy + 5, 0xFFE02050);
			g.fill(cx + ix - 2, cy - 2, cx + ix + 2, cy + 2, 0xFF200010);
			g.fill(cx - 10, cy - 2, cx - 6, cy - 1, 0xFFE08090);
			g.fill(cx + 7, cy + 3, cx + 10, cy + 4, 0xFFE08090);
		}
	}

	private void ring(GuiGraphicsExtractor g, int cx, int cy, int r, int col) {
		int n = Math.max(24, r);
		for (int i = 0; i < n; i++) {
			double a = i * 6.2832 / n;
			int x = cx + (int) (Math.cos(a) * r), y = cy + (int) (Math.sin(a) * r);
			g.fill(x - 1, y - 1, x + 2, y + 2, col);
		}
	}

	private void drawBullet(GuiGraphicsExtractor g, Art.Tex sp, ShmupSim.Bullet b) {
		if (sp == null) {
			g.fill((int) (b.x - b.r), (int) (b.y - b.r), (int) (b.x + b.r), (int) (b.y + b.r), 0xFFFF6060);
			return;
		}
		if (b.shape == 0) {
			Draw.region(g, sp, (int) b.x - 6, (int) b.y - 6, 12, 12, (b.kind & 7) * 8, 26, 8, 8);
		} else if (b.shape == 1) {
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate((float) b.x, (float) b.y);
			pose.rotate((float) -Math.atan2(b.vx, b.vy));
			Draw.region(g, sp, -3, -6, 6, 12, (b.kind & 7) * 5, 36, 4, 8);
			pose.popMatrix();
		} else {
			Draw.region(g, sp, (int) b.x - 10, (int) b.y - 10, 20, 20, (b.kind & 3) * 16, 46, 16, 16);
		}
	}

	private static final String[] HEART = {
		"..XXX...XXX..",
		".XXXXX.XXXXX.",
		"XXXXXXXXXXXXX",
		"XXXXXXXXXXXXX",
		"XXXXXXXXXXXXX",
		".XXXXXXXXXXX.",
		"..XXXXXXXXX..",
		"...XXXXXXX...",
		"....XXXXX....",
		".....XXX.....",
		"......X......"};

	/** ハート型の機体（図形）。cx,cy は中心、u は 1 マスの大きさ。 */
	private void heart(GuiGraphicsExtractor g, int cx, int cy, int u, int fill, int hi, int edge) {
		int x0 = cx - 13 * u / 2, y0 = cy - 11 * u / 2;
		for (int pass = 0; pass < 3; pass++) {
			for (int r = 0; r < HEART.length; r++) {
				for (int c = 0; c < 13; c++) {
					if (HEART[r].charAt(c) != 'X') continue;
					int x = x0 + c * u, y = y0 + r * u;
					if (pass == 0) g.fill(x - 1, y - 1, x + u + 1, y + u + 1, edge);
					else if (pass == 1) g.fill(x, y, x + u, y + u, (r < 3 && c < 6) ? hi : fill);
				}
			}
		}
	}

	private void drawPlayer(GuiGraphicsExtractor g, Art.Tex sp, float partial) {
		if (sim.bossState == 4 && sim.endT > 10) return;
		int cx = (int) Math.round(sim.px), cy = (int) Math.round(sim.py);
		boolean blink = sim.inv > 0 && sim.inv < 80 && (frame / 2) % 2 == 0;
		if (!blink) {
			// 噴射
			int fl = 3 + (frame % 3) * 2;
			g.fill(cx - 3, cy + 12, cx + 3, cy + 12 + fl, 0xFFFFE070);
			g.fill(cx - 1, cy + 12, cx + 1, cy + 12 + fl + 2, 0xFFFFFFFF);
			int tilt = sim.px < sim.prevPx - 0.1 ? -2 : sim.px > sim.prevPx + 0.1 ? 2 : 0;
			heart(g, cx, cy, 2, 0xFFFF5C8C, 0xFFFF9CB8, 0xFF7A1840);
			// 翼
			g.fill(cx - 17 + tilt, cy - 2, cx - 13, cy + 3, 0xFFB8D8FF);
			g.fill(cx + 13, cy - 2, cx + 17 + tilt, cy + 3, 0xFFB8D8FF);
			// 操縦席の窓（ヒロインの顔）
			g.fill(cx - 6, cy - 7, cx + 6, cy + 5, 0xFF305080);
			g.fill(cx - 5, cy - 6, cx + 5, cy + 4, 0xFFD8F0FF);
			amaguri.zenbumori.client.SkinPortrait.face(g, "heroine", cx - 4, cy - 5, 8);
		}
		if (sim.slow && sp != null) {
			ring(g, cx, cy, 5, 0xFFFFFFFF);
			Draw.region(g, sp, cx - 3, cy - 3, 7, 7, 96, 26, 5, 5);
		}
	}

	// ---------------------------------------------------------------- 左右の表示

	private void drawPanels(GuiGraphicsExtractor g, Font font, int w, int h, int fx0, int fw) {
		float u = h / 270f;
		var pose = g.pose();
		int pw = fx0 - 8;
		// 左：スコア・ヒロイン
		pose.pushMatrix();
		pose.scale(u, u);
		float vw = pw / u;
		float x0 = 8 / u;
		Draw.text(g, font, "SCORE", x0 + 4, 12, 0xFFFFD070, 1f);
		Draw.text(g, font, String.format("%08d", Math.max(0, sim.score)), x0 + 4, 24, 0xFFFFFFFF, 1.6f);
		if (sim.combo >= 2 && sim.comboT > 0) {
			Draw.text(g, font, sim.combo + " COMBO!", x0 + 4, 46, 0xFFFFA060, 1.3f);
		}
		Art.Tex sp = Art.get("fight/shmup");
		float bob = (float) Math.sin(frame * 0.12) * 2;
		Draw.box(g, (int) (vw / 2 - 20), (int) (84 + bob), 40, 40, 0xFFD8F0FF, 0xFFFFD070);
		amaguri.zenbumori.client.SkinPortrait.face(g, "heroine", vw / 2 - 18, 86 + bob, 36);
		Draw.centered(g, font, sim.heroine, vw / 2f, 140, 0xFFFFE0F0, 1.3f);
		Draw.centered(g, font, "ヒロイン", vw / 2f, 154, 0xFFB090C0, 0.9f);
		for (int i = 0; i < 3; i++) Draw.text(g, font, "★", x0 + 4 + i * 12, 165, i < sim.lives() ? 0xFFFFE060 : 0xFF403050, 1.2f);
		Draw.text(g, font, "POWER", x0 + 4, 180, 0xFFFFD070, 1f);
		for (int i = 0; i < 4; i++) g.fill((int) (x0 + 4 + i * 14), 188, (int) (x0 + 14 + i * 14), 194, i < sim.power ? 0xFFFF80B0 : 0xFF403050);
		Draw.text(g, font, "BOMB", x0 + 4, 204, 0xFFFFD070, 1f);
		for (int i = 0; i < 3; i++) Draw.text(g, font, i < sim.bombs ? "◆" : "◇", x0 + 4 + i * 12, 216, i < sim.bombs ? 0xFF80E0FF : 0xFF405070, 1.3f);
		pose.popMatrix();
		// 右：時間・操作
		int rx = fx0 + fw + 8;
		pose.pushMatrix();
		pose.translate(rx, 0);
		pose.scale(u, u);
		float rw = (w - rx) / u - 6;
		Draw.text(g, font, "TIME", 4, 12, 0xFFFFD070, 1f);
		int remain = Math.max(0, (ShmupSim.BOSS_LIMIT - sim.t) / 20);
		Draw.text(g, font, String.format("%d:%02d", remain / 60, remain % 60), 4, 24, 0xFFFFFFFF, 1.6f);
		Draw.text(g, font, "撃破", 4, 52, 0xFFFFD070, 1f);
		Draw.text(g, font, sim.kills + " たい", 4, 64, 0xFFFFFFFF, 1.2f);
		// 進み具合
		float prog = Math.min(1f, sim.t / (float) ShmupSim.BOSS_LIMIT);
		g.fill(4, 90, 12, 200, 0xFF302048);
		g.fill(4, 90 + (int) (110 * (1 - prog)), 12, 200, 0xFFFF80B0);
		g.fill(4, 90, 12, 91, 0xFFFFE060);
		Draw.text(g, font, "THE END", 16, 88, 0xFFFFE060, 0.9f);
		List<String> help = new ArrayList<>();
		help.add("←↑↓→: いどう");
		help.add("Shift: ゆっくり");
		help.add("Z / V: ボム");
		help.add("ショットは自動");
		int hy = 214;
		for (String line : help) {
			Draw.text(g, font, line, 4, hy, 0xFFC8C0E0, 0.9f);
			hy += 9;
		}
		pose.popMatrix();
	}
}
