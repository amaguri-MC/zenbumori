package amaguri.zenbumori.fight.client;

import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.GameClient;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.game.GameView;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * 格闘の描画。sim のポーズ（関節角度）に、代表者のスキンの部位（頭・胴・腕・脚）を切り出して貼る。
 * スキンは 64x64。横から見た絵（キャラの右側面）を使う：頭 (0,8)、胴 (16,20)、右腕 (40,20)、左腕 (32,52)、右脚 (0,20)、左脚 (16,52)。
 * 上着などの重ね着は +16px 下（右腕 (40,36)・左腕 (48,52)・左脚 (0,52)・胴 (16,36)・右脚 (0,36)・頭 (32,8)）。
 */
public final class FightView implements GameView {
	private final FightSim sim;
	private final UUID skinId;
	private Identifier skinTex;
	private int frame;

	public FightView(FightSim sim) {
		amaguri.zenbumori.farm.client.HintBar.reset();
		this.sim = sim;
		UUID u;
		try {
			u = UUID.fromString(sim.skin);
		} catch (IllegalArgumentException ex) {
			u = new UUID(0, 0);
		}
		this.skinId = u;
	}

	private void resolveSkin() {
		Minecraft mc = Minecraft.getInstance();
		PlayerSkin sk = null;
		if (mc.getConnection() != null) {
			PlayerInfo info = mc.getConnection().getPlayerInfo(skinId);
			if (info != null) sk = info.getSkin();
		}
		if (sk == null) sk = DefaultPlayerSkin.get(skinId);
		skinTex = sk.body().texturePath();
	}

	// ---------------------------------------------------------------- 効果音

	@Override
	public void afterTick() {
		hints();
		for (int i = 0; i < sim.evN; i++) {
			switch (sim.ev[i]) {
				case FightSim.EV_HIT -> Sfx.play("minecraft:entity.player.attack.strong", 1.1f);
				case FightSim.EV_HEAVY -> {
					Sfx.play("minecraft:entity.player.attack.knockback", 0.9f);
					Sfx.play("minecraft:entity.generic.big_fall", 1.2f);
				}
				case FightSim.EV_GUARD -> Sfx.play("minecraft:item.shield.block", 1.1f);
				case FightSim.EV_SWING -> Sfx.play("minecraft:entity.player.attack.weak", 1.2f);
				case FightSim.EV_ESWING -> Sfx.play("minecraft:entity.player.attack.sweep", 0.55f);
				case FightSim.EV_FIRE -> Sfx.play("minecraft:entity.blaze.shoot", 1.4f);
				case FightSim.EV_UPPER -> Sfx.play("minecraft:entity.firework_rocket.launch", 1.1f);
				case FightSim.EV_THROW -> Sfx.play("minecraft:entity.generic.big_fall", 0.8f);
				case FightSim.EV_KO -> {
					Sfx.play("minecraft:entity.generic.explode", 0.7f);
					Sfx.play("minecraft:entity.lightning_bolt.impact", 0.8f);
				}
				case FightSim.EV_JUMP -> Sfx.play("minecraft:entity.player.small_fall", 1.5f);
				case FightSim.EV_LAND -> Sfx.play("minecraft:entity.player.small_fall", 0.8f);
				case FightSim.EV_ROUND -> Sfx.play("minecraft:block.note_block.bell", 0.8f);
				case FightSim.EV_FIGHT -> {
					Sfx.play("minecraft:entity.ender_dragon.growl", 1.3f);
					Sfx.play("minecraft:block.note_block.pling", 1.5f);
				}
				case FightSim.EV_WINPOSE -> Sfx.play("minecraft:entity.player.levelup", 1.0f);
				case FightSim.EV_STOMP -> Sfx.play("minecraft:entity.iron_golem.damage", 0.6f);
				case FightSim.EV_WAVE_HIT -> Sfx.play("minecraft:entity.generic.explode", 1.6f);
				case FightSim.EV_COUNT -> Sfx.play("minecraft:block.note_block.pling", 0.7f);
				case FightSim.EV_CONT_OK -> Sfx.play("minecraft:entity.player.levelup", 1.3f);
				case FightSim.EV_COMBO -> Sfx.play("minecraft:entity.experience_orb.pickup", 0.6f + Math.min(1.2f, sim.comboHits * 0.12f));
				case FightSim.EV_TIMEUP -> Sfx.play("minecraft:block.note_block.bell", 0.5f);
				case FightSim.EV_HURT -> Sfx.play("minecraft:entity.player.hurt", 1.0f);
				default -> {}
			}
		}
		// 小さなビート（アーケード風のリズム）
		if (sim.phase == FightSim.PH_FIGHT) {
			int b = sim.tickNo % 40;
			if (b == 0 || b == 20) Sfx.play("minecraft:block.note_block.basedrum", 0.8f);
			if (b == 10 || b == 30) Sfx.play("minecraft:block.note_block.hat", 1.6f);
			if (b == 0) Sfx.play("minecraft:block.note_block.bass", 0.6f);
			if (b == 30) Sfx.play("minecraft:block.note_block.bass", 0.8f);
		}
	}

	// ---------------------------------------------------------------- 描画

	private void hints() {
		if (sim.gate.open) return;
		for (int i = 0; i < sim.evN; i++) {
			switch (sim.ev[i]) {
				case FightSim.EV_GUARD -> amaguri.zenbumori.farm.client.HintBar.offer("fight.guard", "ガード成功！ 相手と反対の方向に入れている間、立ち攻撃を防げる（しゃがみには↓も）");
				case FightSim.EV_THROW -> amaguri.zenbumori.farm.client.HintBar.offer("fight.throw", "つかみ（C）：ガードをくずせる。近づいて C を押そう");
				case FightSim.EV_FIRE -> amaguri.zenbumori.farm.client.HintBar.offer("fight.fire", "ブンシンケン（↓↘→+Z / V）：離れた相手に飛んでいく必殺技");
				case FightSim.EV_UPPER -> amaguri.zenbumori.farm.client.HintBar.offer("fight.upper", "ブンシンアッパー（→↓↘+Z / V+↓）：ジャンプしてくる相手への切り返し");
				case FightSim.EV_COMBO -> amaguri.zenbumori.farm.client.HintBar.offer("fight.combo", "コンボ！ 攻撃を連続で当てるほど、与えるダメージが増える");
				case FightSim.EV_HURT -> amaguri.zenbumori.farm.client.HintBar.offer("fight.hurt", "攻撃を受けた！ 体力ゲージが 0 になるとラウンドを落とす。ガードを使おう");
				case FightSim.EV_TIMEUP -> amaguri.zenbumori.farm.client.HintBar.offer("fight.timeup", "時間切れ：体力が多いほうがラウンドを取る");
				case FightSim.EV_KO -> amaguri.zenbumori.farm.client.HintBar.offer("fight.ko", "K.O.！ 2 ラウンド先に取ったほうの勝ち");
				default -> {}
			}
		}
		if (sim.p.st == FightSim.S_KD) amaguri.zenbumori.farm.client.HintBar.offer("fight.down", "ダウン：倒れている間は動けない。起き上がったらガードで立て直そう");
		if (sim.p.st == FightSim.S_BLOCK || sim.p.st == FightSim.S_CBLOCK) amaguri.zenbumori.farm.client.HintBar.offer("fight.guard2", "ガード中：後ろに入れ続ける間は防げるが、つかみには弱い");
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		renderGame(g, font, w, h, partial);
		if (sim.gate.open) {
			amaguri.zenbumori.farm.client.HelpCard.render(g, font, w, h, amaguri.zenbumori.farm.client.HelpPages.of("fight", null), sim.gate.shortMode, sim.gate.t);
		} else {
			amaguri.zenbumori.farm.client.HintBar.draw(g, font, w, h * 54 / 270);
			amaguri.zenbumori.farm.client.HelpCard.objective(g, font, w, h * 40 / 270, "もくてき：巨大チビを倒せ！　2ラウンド先取（あなた " + sim.wins[0] + " - " + sim.wins[1] + " チビ）");
		}
	}

	private void renderGame(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		frame++;
		resolveSkin();
		// 画面ゆれ（強い攻撃のヒットストップ中）
		int shx = 0, shy = 0;
		if (sim.hitstop >= 2 || (sim.phase == FightSim.PH_KO && sim.phaseT < 10)) {
			shx = (frame % 2 == 0 ? 3 : -3);
			shy = (frame % 3 == 0 ? 2 : -1);
		}
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(shx, shy);
		drawBackground(g, w, h);
		float s = Math.min(w / 400f, h / 225f);
		float offX = (w - 400 * s) / 2f;
		float groundY = h * (234f / 270f);
		// 影
		Art.Tex fx = Art.get("fight/fx");
		shadow(g, fx, sim.e, offX, groundY, s, partial);
		shadow(g, fx, sim.p, offX, groundY, s, partial);
		// 敵のオーラ
		drawAura(g, offX, groundY, s, partial);
		drawFighter(g, sim.e, true, offX, groundY, s, partial);
		drawFighter(g, sim.p, false, offX, groundY, s, partial);
		drawProjs(g, fx, offX, groundY, s, partial);
		drawSparks(g, fx, offX, groundY, s);
		pose.popMatrix();
		drawHud(g, font, w, h);
	}

	private void drawBackground(GuiGraphicsExtractor g, int w, int h) {
		Art.Tex bg = Art.get("fight/bg_stage");
		if (bg == null) {
			int fy = (int) (h * 0.78f);
			g.fillGradient(0, 0, w, fy, 0xFF10122A, 0xFF301850);
			g.fillGradient(0, fy, w, h, 0xFF2E2840, 0xFF181426);
			g.fill(0, fy, w, fy + 2, 0xFF5A4C78);
			return;
		}
		// 画面いっぱいに（はみ出す分は切る）。ゆれても端が出ないよう少し大きく
		float sc = Math.max(w / (float) bg.w(), h / (float) bg.h()) * 1.03f;
		int rw = Math.min(bg.w(), Math.round(w / sc)), rh = Math.min(bg.h(), Math.round(h / sc));
		int u = (bg.w() - rw) / 2, v = (bg.h() - rh) / 2;
		Draw.region(g, bg, -8, -8, w + 16, h + 16, u, v, rw, rh);
	}

	private void shadow(GuiGraphicsExtractor g, Art.Tex fx, FightSim.Fighter f, float offX, float groundY, float s, float partial) {
		if (fx == null) return;
		float x = (float) (f.px + (f.x - f.px) * partial);
		float y = (float) (f.py + (f.y - f.py) * partial);
		float k = Math.max(0.4f, 1f - y / 90f);
		float wd = (float) (f.hw * 3.2) * s * k;
		float ht = wd * 0.25f;
		int tint = (int) (170 * k) << 24 | 0xFFFFFF;
		g.blit(RenderPipelines.GUI_TEXTURED, fx.id(), Math.round(offX + x * s - wd / 2), Math.round(groundY - ht / 2), 64f, 64f,
			Math.round(wd), Math.max(2, Math.round(ht)), 32, 8, fx.w(), fx.h(), tint);
	}

	private void drawAura(GuiGraphicsExtractor g, float offX, float groundY, float s, float partial) {
		Art.Tex au = Art.get("fight/aura");
		FightSim.Fighter e = sim.e;
		float x = (float) (e.px + (e.x - e.px) * partial);
		float y = (float) (e.py + (e.y - e.py) * partial);
		float pulse = 0.8f + 0.2f * (float) Math.sin(frame * 0.35);
		int aw = Math.round(64 * s * (0.95f + 0.1f * pulse)), ah = Math.round(44 * s * pulse + 6 * s);
		int alpha = e.st == FightSim.S_LIE ? 40 : (int) (110 * pulse);
		int sx = Math.round(offX + x * s - aw / 2f), sy = Math.round(groundY - y * s - ah + 6 * s);
		if (au != null) {
			g.blit(RenderPipelines.GUI_TEXTURED, au.id(), sx, sy, 0f, 0f, aw, ah, au.w(), au.h(), au.w(), au.h(), (alpha << 24) | 0xFFFFFF);
		} else {
			g.fill(sx, sy, sx + aw, sy + ah, 0x44FF2010);
		}
	}

	// ---- キャラ（スキンの部位を関節で回して描く）

	/** 左向き（pose.scale が負）のとき true。三角形の向きが裏返って裏面カリングで消えるので、頂点の順を入れ替えて描く。 */
	private boolean mirrored;

	private void part(GuiGraphicsExtractor g, int tint, int dx, int dy, int dw, int dh, int u, int v, int rw, int rh) {
		if (mirrored) {
			// 画像は同じ（dx..dx+dw に u..u+rw）で、頂点の並びだけ逆にする
			g.blit(RenderPipelines.GUI_TEXTURED, skinTex, dx + dw, dy, (float) (u + rw), (float) v, -dw, dh, -rw, rh, 64, 64, tint);
			return;
		}
		g.blit(RenderPipelines.GUI_TEXTURED, skinTex, dx, dy, (float) u, (float) v, dw, dh, rw, rh, 64, 64, tint);
	}

	private static float ip(float[] prev, float[] cur, int i, float partial) {
		return prev[i] + (cur[i] - prev[i]) * partial;
	}

	private void drawFighter(GuiGraphicsExtractor g, FightSim.Fighter f, boolean giant, float offX, float groundY, float s, float partial) {
		float x = (float) (f.px + (f.x - f.px) * partial);
		float y = (float) (f.py + (f.y - f.py) * partial);
		if (f.shake > 0) x += (frame % 2 == 0 ? 1.5f : -1.5f);
		float[] pr = f.prev, cu = f.pose;
		float lean = ip(pr, cu, 0, partial), head = ip(pr, cu, 1, partial), an = ip(pr, cu, 2, partial), af = ip(pr, cu, 3, partial);
		float ln = ip(pr, cu, 4, partial), lf = ip(pr, cu, 5, partial), tilt = ip(pr, cu, 6, partial);
		int tint = giant ? 0xFFFF8878 : 0xFFFFFFFF;
		if (f.flash > 0 && (f.flash & 1) == 0) tint = giant ? 0xFFFFE0E0 : 0xFFFFD0D0;
		if (f.inv > 3 && f.st == FightSim.S_GETUP) tint = (tint & 0x00FFFFFF) | 0xAA000000;
		float k = (giant ? 4f : 2f) * s;
		drawRig(g, tint, offX + x * s, groundY - y * s, f.face, k, lean, head, an, af, ln, lf, tilt);
	}

	/** スキンの部位で人形を組んで描く。sx,sy は足元、k は skin 1px あたりの画面 px。 */
	private void drawRig(GuiGraphicsExtractor g, int tint, float sx, float sy, int face, float k, float lean, float head, float an, float af,
		float ln, float lf, float tilt) {
		var pose = g.pose();
		mirrored = face < 0;
		pose.pushMatrix();
		pose.translate(sx, sy);
		pose.scale(face * k, k);
		double legLift = 12 * Math.max(Math.cos(Math.toRadians(ln)), Math.cos(Math.toRadians(lf)));
		double lying = Math.min(1, Math.abs(tilt) / 90.0);
		float lift = (float) (legLift * (1 - lying) + 5 * lying);
		pose.translate(0, -lift);
		pose.rotate((float) Math.toRadians(tilt));
		// 奥の腕・奥の脚
		pose.pushMatrix();
		pose.rotate((float) Math.toRadians(lean));
		limb(g, shade(tint), 0, -10, -af, 32, 52, 48, 52);
		pose.popMatrix();
		pivotLimb(g, shade(tint), 0, 0, -lf, 16, 52, 0, 52);
		// 胴・頭・腕（前傾で一緒に回る）
		pose.pushMatrix();
		pose.rotate((float) Math.toRadians(lean));
		part(g, tint, -3, -12, 6, 12, 16, 20, 4, 12);
		part(g, tint, -3, -12, 6, 12, 16, 36, 4, 12);
		pose.pushMatrix();
		pose.translate(0, -12);
		pose.rotate((float) Math.toRadians(head));
		part(g, tint, -4, -8, 8, 8, 0, 8, 8, 8);
		part(g, tint, -4, -8, 8, 8, 32, 8, 8, 8);
		pose.popMatrix();
		pose.popMatrix();
		// 手前の脚
		pivotLimb(g, tint, 0, 0, -ln, 0, 20, 0, 36);
		// 手前の腕（肩の位置は前傾に合わせる）
		pose.pushMatrix();
		pose.rotate((float) Math.toRadians(lean));
		limb(g, tint, 0, -10, -an, 40, 20, 40, 36);
		pose.popMatrix();
		pose.popMatrix();
		mirrored = false;
	}

	/** 腕：肩 (px,py) を中心に ang 度回す。 */
	private void limb(GuiGraphicsExtractor g, int tint, float px, float py, float ang, int u, int v, int ou, int ov) {
		pivotLimb(g, tint, px, py, ang, u, v, ou, ov);
	}

	private void pivotLimb(GuiGraphicsExtractor g, int tint, float px, float py, float ang, int u, int v, int ou, int ov) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(px, py);
		pose.rotate((float) Math.toRadians(ang));
		part(g, tint, -2, 0, 4, 12, u, v, 4, 12);
		part(g, tint, -2, 0, 4, 12, ou, ov, 4, 12);
		pose.popMatrix();
	}

	private static int shade(int c) {
		int a = c >>> 24, r = (c >> 16) & 255, gg = (c >> 8) & 255, b = c & 255;
		return a << 24 | (r * 4 / 5) << 16 | (gg * 4 / 5) << 8 | (b * 4 / 5);
	}

	private void drawProjs(GuiGraphicsExtractor g, Art.Tex fx, float offX, float groundY, float s, float partial) {
		for (FightSim.Proj pr : sim.projs) {
			float x = (float) (pr.px + (pr.x - pr.px) * partial);
			float sx = offX + x * s, sy = groundY - (float) pr.y * s;
			int face = pr.vx >= 0 ? 1 : -1;
			if (pr.kind == 0) {
				// 分身の弾：小さな自分が拳を突き出して飛ぶ（残像つき）
				for (int i = 3; i >= 0; i--) {
					int a = i == 0 ? 255 : 130 - i * 30;
					drawRigSmall(g, (a << 24) | 0xFFFFFF, sx - face * i * 9 * s, sy, face, s);
				}
			} else if (fx != null) {
				int ww = Math.round(36 * s), hh = Math.round(18 * s);
				int bx = Math.round(sx - ww / 2f), by = Math.round(sy - hh);
				if (face > 0) {
					g.blit(RenderPipelines.GUI_TEXTURED, fx.id(), bx, by, (float) (32 * ((frame / 3) % 2)), 64f, ww, hh, 32, 16, fx.w(), fx.h(), 0xFFFFFFFF);
				} else {
					// 左向き：UV を右から左へ（負の拡大は裏面として消える）
					g.blit(RenderPipelines.GUI_TEXTURED, fx.id(), bx, by, (float) (32 * ((frame / 3) % 2) + 32), 64f, ww, hh, -32, 16, fx.w(), fx.h(), 0xFFFFFFFF);
				}
			}
		}
	}

	private void drawRigSmall(GuiGraphicsExtractor g, int tint, float sx, float sy, int face, float s) {
		drawRig(g, tint, sx, sy + 15 * s, face, 1.0f * s, 38, 0, 96, 96, 26, -26, 0);
	}

	private void drawSparks(GuiGraphicsExtractor g, Art.Tex fx, float offX, float groundY, float s) {
		if (fx == null) return;
		for (int i = 0; i < FightSim.FX_N; i++) {
			int t = sim.fxT[i];
			if (t < 0) continue;
			int kind = sim.fxK[i];
			int fr = Math.min(3, t / 3);
			float size = (kind == 2 ? 24 : 40) * s;
			int sx = Math.round(offX + (float) sim.fxX[i] * s - size / 2), sy = Math.round(groundY - (float) sim.fxY[i] * s - size / 2);
			if (kind == 2) {
				g.blit(RenderPipelines.GUI_TEXTURED, fx.id(), sx, Math.round(groundY - size / 2f), (float) (fr * 16), 80f, Math.round(size), Math.round(size), 16, 16, fx.w(), fx.h(), 0xFFFFFFFF);
			} else {
				g.blit(RenderPipelines.GUI_TEXTURED, fx.id(), sx, sy, (float) (fr * 32), kind == 1 ? 32f : 0f, Math.round(size), Math.round(size), 32, 32, fx.w(), fx.h(), 0xFFFFFFFF);
			}
		}
	}

	// ---------------------------------------------------------------- HUD

	private static void outlined(GuiGraphicsExtractor g, Font font, String text, float cx, float y, float scale, int fill, int edge) {
		int[][] o = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, 1}, {-1, 1}, {1, -1}};
		float d = Math.max(1f, scale * 0.45f);
		for (int[] p : o) Draw.centered(g, font, text, cx + p[0] * d, y + p[1] * d, edge, scale);
		Draw.centered(g, font, text, cx, y, fill, scale);
	}

	private void drawHud(GuiGraphicsExtractor g, Font font, int w, int h) {
		float u = h / 270f;
		float vw = w / u;
		var pose = g.pose();
		pose.pushMatrix();
		pose.scale(u, u);
		int vwi = Math.round(vw);
		// ---- 体力バー
		int half = vwi / 2;
		int bx0 = 10, bx1 = half - 30;
		bar(g, bx0, 14, bx1 - bx0, 12, sim.p.hp, sim.p.hpTrail, sim.p.maxHp, false);
		bar(g, half + 30, 14, vwi - 10 - (half + 30), 12, sim.e.hp, sim.e.hpTrail, sim.e.maxHp, true);
		String pn = GameClient.repName();
		if (pn == null || pn.equals("?")) pn = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getName().getString() : "PLAYER";
		g.text(font, pn, bx0, 4, 0xFFFFFFFF, true);
		String en = "チビ（巨大）";
		g.text(font, en, vwi - 10 - font.width(en), 4, 0xFFFF8080, true);
		// ラウンドの星
		for (int i = 0; i < 2; i++) {
			star(g, bx1 - 8 - i * 10, 30, sim.wins[0] > i);
			star(g, half + 30 + 8 + i * 10, 30, sim.wins[1] > i);
		}
		// ---- タイマー
		int tcx = half;
		Draw.box(g, tcx - 22, 6, 44, 30, 0xFF1A1030, 0xFFE0C060);
		g.fill(tcx - 21, 7, tcx + 21, 18, 0x22FFFFFF);
		String ts = String.format("%02d", sim.timerSec());
		int tcol = sim.timerSec() <= 10 && frame % 20 < 10 ? 0xFFFF5050 : 0xFFFFE060;
		Draw.centered(g, font, ts, tcx, 11, 0xFF000000, 3.0f);
		Draw.centered(g, font, ts, tcx, 10, tcol, 3.0f);
		// ---- コンボ
		if (sim.comboHits >= 2) {
			float bump = sim.comboTimer > 30 ? 1.3f : 1.0f;
			outlined(g, font, sim.comboHits + " HIT!", 70, 62, 3.2f * bump, 0xFFFFE040, 0xFF8A2000);
			Draw.text(g, font, "ダメージ " + sim.comboDmg, 22, 92, 0xFFFFFFFF, 1f);
		}
		// ---- アナウンス
		int cx = half, cy = 100;
		switch (sim.phase) {
			case FightSim.PH_INTRO -> {
				int pt = sim.phaseT - sim.introOff;
				if (pt <= 0) {
					// 巨大チビの登場（3 秒の間）
					g.fill(0, 0, vwi, 36, 0xCC000000);
					g.fill(0, 234, vwi, 270, 0xCC000000);
					outlined(g, font, "チビ", cx, 70, 3f, 0xFFFFFFFF, 0xFF402020);
					if (sim.phaseT > 20) outlined(g, font, "巨大化！！", cx, 100, 6f * Math.min(1f, (sim.phaseT - 20) / 8f) + 1f, 0xFFFF4030, 0xFF300000);
				} else if (pt <= 45) {
					float sc = 5f - Math.min(2f, sim.phaseT * 0.5f) * 0.0f;
					float e = Math.min(1f, pt / 6f);
					String t = sim.round == 3 ? "FINAL ROUND" : "ROUND " + sim.round;
					outlined(g, font, t, cx, cy - 6, 4f + (1 - e) * 4f, 0xFFFFFFFF, 0xFF402000);
				} else {
					float e = Math.min(1f, (pt - 45) / 5f);
					outlined(g, font, "FIGHT!", cx, cy - 12, 6f + (1 - e) * 6f, 0xFFFFD020, 0xFFC02000);
				}
			}
			case FightSim.PH_KO -> {
				if (sim.timeUp) {
					outlined(g, font, "TIME UP", cx, cy, 6f, 0xFFFFFFFF, 0xFF203060);
				} else {
					if (sim.phaseT < 4) g.fill(0, 0, vwi, 270, 0x88FFFFFF);
					float shk = sim.phaseT < 30 ? (frame % 2 == 0 ? 3 : -3) : 0;
					outlined(g, font, "K.O.", cx + shk, cy - 16, 11f, 0xFFFF3020, 0xFF300000);
				}
			}
			case FightSim.PH_WIN -> {
				if (sim.perfect) outlined(g, font, "PERFECT", cx, cy + 46, 4f, 0xFFFFF060, 0xFFB04000);
				String t = sim.winner == 0 ? "WIN!" : "LOSE...";
				outlined(g, font, sim.winner == 0 ? "YOU WIN" : "チビの勝ち", cx, cy, 5f, sim.winner == 0 ? 0xFFFFE060 : 0xFFC0C0E0, 0xFF301800);
			}
			case FightSim.PH_END -> {
				g.fill(0, 70, vwi, 160, 0x99000000);
				if (sim.wins[0] >= 2) outlined(g, font, "YOU WIN!!", cx, cy - 10, 8f, 0xFFFFE040, 0xFFB03000);
				else outlined(g, font, "YOU LOSE", cx, cy - 10, 8f, 0xFF90A0E0, 0xFF101840);
			}
			case FightSim.PH_CONTINUE -> {
				g.fill(0, 0, vwi, 270, 0xCC000010);
				outlined(g, font, "CONTINUE?", cx, 56, 6f, 0xFFFF6040, 0xFF300000);
				int n = Math.max(0, sim.contSec);
				float pulse = 1f + 0.18f * (float) Math.max(0, 1 - (sim.phaseT % 20) / 8f);
				outlined(g, font, "" + n, cx, 100, 14f * pulse, 0xFFFFFFFF, 0xFF203060);
				Draw.centered(g, font, "Z / V: つづける", cx, 196, 0xFFFFE060, 1.6f);
			}
			default -> {}
		}
		// ---- 必殺技の名前の叫び
		if (sim.callT > 0 && sim.phase == FightSim.PH_FIGHT) {
			String nm = sim.callId == 1 ? "ブンシンケン！" : "ブンシンアッパー！";
			float px = Math.max(60, Math.min(vwi - 60, (float) (sim.p.x / 400 * vwi)));
			outlined(g, font, nm, px, 52, 2.6f + sim.callT * 0.02f, 0xFFFFFFA0, 0xFFC02000);
		}
		// ---- 操作説明
		if (sim.phase != FightSim.PH_CONTINUE) {
			g.fill(0, 252, vwi, 270, 0x99000010);
			String l1 = "←→:いどう ↑:ジャンプ ↓:しゃがみ 後ろ:ガード  Z:パンチ X:キック C:つかみ";
			String l2 = "↓↘→+Z:ブンシンケン  →↓↘+Z:ブンシンアッパー  (V:ブンシンケン  V+↓:アッパー)";
			Draw.centered(g, font, l1, half, 254, 0xFFE0E0F0, 0.9f);
			Draw.centered(g, font, l2, half, 262, 0xFFFFD890, 0.9f);
		}
		pose.popMatrix();
	}

	private void bar(GuiGraphicsExtractor g, int x, int y, int bw, int bh, int hp, int trail, int max, boolean right) {
		g.fill(x - 2, y - 2, x + bw + 2, y + bh + 2, 0xFFE8D8A0);
		g.fill(x - 1, y - 1, x + bw + 1, y + bh + 1, 0xFF2A1810);
		g.fill(x, y, x + bw, y + bh, 0xFF401010);
		int fw = Math.max(0, Math.round(bw * hp / (float) max));
		int tw = Math.max(0, Math.round(bw * trail / (float) max));
		boolean low = hp < max * 0.3f;
		int top = low ? (frame % 10 < 5 ? 0xFFFF7050 : 0xFFFF9060) : 0xFFFFF070;
		int bot = low ? 0xFFD02010 : 0xFFE8A000;
		if (right) {
			g.fill(x + bw - tw, y, x + bw, y + bh, 0xFFE02020);
			g.fillGradient(x + bw - fw, y, x + bw, y + bh, top, bot);
		} else {
			g.fill(x, y, x + tw, y + bh, 0xFFE02020);
			g.fillGradient(x, y, x + fw, y + bh, top, bot);
		}
		g.fill(x, y + 1, x + bw, y + 2, 0x30FFFFFF);
		for (int i = 1; i < 10; i++) {
			int tx = x + bw * i / 10;
			g.fill(tx, y + bh - 3, tx + 1, y + bh, 0x40000000);
		}
	}

	private void star(GuiGraphicsExtractor g, int cx, int cy, boolean on) {
		int c = on ? 0xFFFFD030 : 0xFF403040;
		int e = on ? 0xFFA05000 : 0xFF181020;
		g.fill(cx - 1, cy - 4, cx + 2, cy + 5, e);
		g.fill(cx - 4, cy - 1, cx + 5, cy + 2, e);
		g.fill(cx - 3, cy - 3, cx + 4, cy + 4, e);
		g.fill(cx, cy - 3, cx + 1, cy + 4, c);
		g.fill(cx - 3, cy, cx + 4, cy + 1, c);
		g.fill(cx - 2, cy - 2, cx + 3, cy + 3, c);
	}
}
