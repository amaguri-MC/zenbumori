package amaguri.zenbumori.card.client;

import amaguri.zenbumori.card.CardEngine;
import amaguri.zenbumori.card.CardEngine.Def;
import amaguri.zenbumori.client.Art;
import amaguri.zenbumori.client.Draw;
import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.SkinPortrait;
import amaguri.zenbumori.client.game.GameView;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.sounds.SoundEvents;

/**
 * 呪いのカードデュエルの見た目。480x270 の仮想座標で描いて画面に合わせて拡大する。
 * 暗い盤面（黒い布・魔法陣・ろうそく）、カードは名前の帯・属性の印・星・絵の窓・効果文・攻撃力/体力の体裁。
 */
public final class CardView implements GameView {
	static final int VW = 480, VH = 270;
	static final int GOLD = 0xFF967430, GOLD_L = 0xFFDCBA60, INKC = 0xFF080609;
	static final int[] BODY_TOP = {0xFF3A2244, 0xFF16343A, 0xFF4A1A26};
	static final int[] BODY_BOT = {0xFF1A0E22, 0xFF0A1A1E, 0xFF220A12};
	static final int HEROINE_CARD = 30; // 亡霊の怨念（スキンを貼るカード）
	static final String GHOST_SKIN = "ghost";
	static final String ENEMY_NAME = "館の亡霊";
	static final String[] KIND = {"モンスター", "魔法", "罠"};

	private final CardSim s;
	private Font font;
	private float t;
	// 効果音用の前回の値
	private int prevPhase = -1, prevZone, prevIdx, prevTgt, prevPackState;
	private boolean prevTargeting;

	public CardView(CardSim s) {
		this.s = s;
	}

	// ================= 効果音 =================
	@Override
	public void afterTick() {
		for (int i = s.fx.size() - 1; i >= 0; i--) {
			CardSim.Fx f = s.fx.get(i);
			if (f.tick() != s.time) break;
			sound(f);
		}
		if (s.phase != prevPhase) {
			switch (s.phase) {
				case CardSim.PH_CHALLENGE -> {
					Sfx.play(SoundEvents.ELDER_GUARDIAN_CURSE, 0.6f, 0.7f);
					Sfx.play(SoundEvents.WARDEN_HEARTBEAT, 0.7f);
				}
				case CardSim.PH_HOWTO -> Sfx.play(SoundEvents.BOOK_PAGE_TURN, 1.0f);
				case CardSim.PH_PACKS -> Sfx.play(SoundEvents.ENCHANTMENT_TABLE_USE, 0.8f);
				case CardSim.PH_DECK -> Sfx.play(SoundEvents.PLAYER_LEVELUP, 0.8f);
				case CardSim.PH_INTRO -> Sfx.play(SoundEvents.ELDER_GUARDIAN_CURSE, 0.7f, 0.6f);
				case CardSim.PH_END -> {
					if (s.won) Sfx.play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
					else Sfx.play(SoundEvents.WITHER_SPAWN, 0.6f, 0.5f);
				}
				default -> {}
			}
			prevPhase = s.phase;
		}
		if (s.hintTick == s.time) Sfx.play(SoundEvents.NOTE_BLOCK_CHIME, 1.5f);
		if (s.phase == CardSim.PH_BOXES) {
			if (s.phaseT < 55 && s.phaseT % 9 == 0) Sfx.play(SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 1.5f + (s.phaseT % 18) * 0.02f, 0.25f);
			if (s.phaseT == 55) Sfx.play(SoundEvents.BEACON_ACTIVATE, 1.4f);
			if (s.phaseT == 80) Sfx.play(SoundEvents.AMETHYST_BLOCK_BREAK, 0.8f);
		}
		if (s.phase == CardSim.PH_DUEL && s.e.turn == 0) {
			if (s.zone != prevZone || s.idx != prevIdx || s.tgtIdx != prevTgt || s.targeting != prevTargeting)
				Sfx.play(SoundEvents.UI_BUTTON_CLICK, s.targeting ? 1.6f : 2.0f);
			if (s.turnT > 0 && s.turnT <= 200 && s.turnT % 20 == 0 && s.lock == 0) Sfx.play(SoundEvents.NOTE_BLOCK_HAT, 1.4f);
		}
		prevZone = s.zone;
		prevIdx = s.idx;
		prevTgt = s.tgtIdx;
		prevTargeting = s.targeting;
		prevPackState = s.packState;
	}

	private void sound(CardSim.Fx f) {
		switch (f.kind()) {
			case CardEngine.EV_DRAW -> {
				if (f.side() == 0) Sfx.play(SoundEvents.BOOK_PAGE_TURN, 1.2f);
			}
			case CardEngine.EV_SUMMON -> {
				if (f.side() == 0) Sfx.play(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f);
				else Sfx.play(SoundEvents.VEX_CHARGE, 0.7f);
			}
			case CardEngine.EV_CAST -> Sfx.play(SoundEvents.ILLUSIONER_CAST_SPELL, 1.2f);
			case CardEngine.EV_TRAP_SET -> Sfx.play(SoundEvents.BOOK_PUT, 0.7f);
			case CardEngine.EV_TRAP_FIRE -> {
				if (f.side() == 1) Sfx.play(SoundEvents.ELDER_GUARDIAN_CURSE, 1.3f, 0.6f);
				else Sfx.play(SoundEvents.BEACON_ACTIVATE, 1.5f);
			}
			case CardEngine.EV_DMG_MON -> Sfx.play(SoundEvents.PLAYER_ATTACK_STRONG, 1.0f);
			case CardEngine.EV_DMG_HERO -> Sfx.play(f.side() == 0 ? SoundEvents.PLAYER_HURT : SoundEvents.PLAYER_ATTACK_STRONG, f.side() == 0 ? 0.8f : 0.6f);
			case CardEngine.EV_HEAL -> Sfx.play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f);
			case CardEngine.EV_DEATH -> Sfx.play(SoundEvents.GLASS_BREAK, 0.7f);
			case CardEngine.EV_BUFF -> Sfx.play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f);
			case CardEngine.EV_NEGATE -> Sfx.play(SoundEvents.FIRE_EXTINGUISH, 1.0f);
			case CardEngine.EV_TURN -> {
				if (f.side() == 0) Sfx.play(SoundEvents.NOTE_BLOCK_BELL, 1.0f);
				else Sfx.play(SoundEvents.WARDEN_HEARTBEAT, 1.0f);
			}
			case CardSim.FX_LUNGE -> Sfx.play(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0f);
			case CardSim.FX_PLAY -> {
				if (f.side() == 1) Sfx.play(SoundEvents.EVOKER_PREPARE_SUMMON, 1.2f);
				else Sfx.play(SoundEvents.BOOK_PAGE_TURN, 0.9f);
			}
			case CardSim.FX_DENY -> Sfx.play(SoundEvents.NOTE_BLOCK_BASS, 0.5f);
			case CardSim.FX_TIMEOUT -> Sfx.play(SoundEvents.NOTE_BLOCK_BASS, 0.7f);
			case CardSim.FX_TEAR -> {
				Sfx.play(SoundEvents.WOOL_BREAK, 1.4f);
				Sfx.play(SoundEvents.PAINTING_BREAK, 1.3f);
			}
			case CardSim.FX_FLIP -> {
				switch (f.amount()) {
					case CardEngine.R -> Sfx.play(SoundEvents.NOTE_BLOCK_CHIME, 1.2f);
					case CardEngine.SR -> {
						Sfx.play(SoundEvents.PLAYER_LEVELUP, 1.0f);
						Sfx.play(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2f);
					}
					case CardEngine.CR -> {
						Sfx.play(SoundEvents.ELDER_GUARDIAN_CURSE, 0.8f, 0.7f);
						Sfx.play(SoundEvents.WARDEN_HEARTBEAT, 0.8f);
					}
					default -> Sfx.play(SoundEvents.BOOK_PAGE_TURN, 1.3f);
				}
			}
			default -> {}
		}
	}

	// ================= 描画の入口 =================
	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		this.font = font;
		this.t = s.time + partial;
		g.fill(0, 0, w, h, 0xFF000000);
		float k = Math.min(w / (float) VW, h / (float) VH);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate((w - VW * k) / 2f, (h - VH * k) / 2f);
		// 揺れ（呪いレア・ライフへの大ダメージ）
		float shake = shakeAmount();
		if (shake > 0) pose.translate((float) Math.sin(t * 2.7) * shake * k, (float) Math.cos(t * 3.1) * shake * k);
		pose.scale(k, k);
		switch (s.phase) {
			case CardSim.PH_CHALLENGE -> renderChallenge(g);
			case CardSim.PH_HOWTO -> renderHowto(g);
			case CardSim.PH_BOXES -> renderBoxes(g);
			case CardSim.PH_PACKS -> renderPacks(g);
			case CardSim.PH_DECK -> renderDeck(g);
			case CardSim.PH_INTRO -> {
				renderDuel(g);
				renderIntro(g);
			}
			case CardSim.PH_DUEL -> renderDuel(g);
			default -> {
				renderDuel(g);
				renderEnd(g);
			}
		}
		pose.popMatrix();
	}

	private float shakeAmount() {
		float a = 0;
		for (CardSim.Fx f : s.fx) {
			float age = t - f.tick();
			if (f.kind() == CardSim.FX_FLIP && f.amount() == CardEngine.CR && age < 20) a = Math.max(a, 3 * (1 - age / 20f));
			if (f.kind() == CardEngine.EV_DMG_HERO && f.amount() >= 4 && age < 10) a = Math.max(a, 2 * (1 - age / 10f));
		}
		return a;
	}

	// ================= 小道具 =================
	private void txt(GuiGraphicsExtractor g, String str, float x, float y, int c, float sc) {
		Draw.text(g, font, str, x, y, c, sc);
	}

	private void ctxt(GuiGraphicsExtractor g, String str, float cx, float y, int c, float sc) {
		Draw.centered(g, font, str, cx, y, c, sc);
	}

	private static int alpha(int argb, float a) {
		int al = Math.max(0, Math.min(255, (int) (((argb >>> 24) & 0xFF) * a)));
		return (al << 24) | (argb & 0xFFFFFF);
	}

	private static float ease(float x) {
		x = Math.max(0, Math.min(1, x));
		return 1 - (1 - x) * (1 - x) * (1 - x);
	}

	private void disc(GuiGraphicsExtractor g, int cx, int cy, int r, int c) {
		for (int dy = -r; dy <= r; dy++) {
			int hw = (int) Math.sqrt(r * r - dy * dy);
			g.fill(cx - hw, cy + dy, cx + hw + 1, cy + dy + 1, c);
		}
	}

	/** 楕円の柔らかい光（重ねた円）。 */
	private void glow(GuiGraphicsExtractor g, int cx, int cy, int r, int rgb, float a) {
		for (int i = 0; i < 4; i++) disc(g, cx, cy, r - i * r / 5, alpha(0xFF000000 | rgb, 0.07f * a));
	}

	private void outline(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int c, int th) {
		g.fill(x0 - th, y0 - th, x1 + th, y0, c);
		g.fill(x0 - th, y1, x1 + th, y1 + th, c);
		g.fill(x0 - th, y0, x0, y1, c);
		g.fill(x1, y0, x1 + th, y1, c);
	}

	private Art.Tex tex(String n) {
		return Art.get("card/" + n);
	}

	private void sprite(GuiGraphicsExtractor g, Art.Tex tx, float x, float y, float w, float h, int u, int v, int rw, int rh, int color) {
		if (tx == null) return;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(w / rw, h / rh);
		g.blit(RenderPipelines.GUI_TEXTURED, tx.id(), 0, 0, (float) u, (float) v, rw, rh, rw, rh, tx.w(), tx.h(), color);
		pose.popMatrix();
	}

	private void props(GuiGraphicsExtractor g, float x, float y, float w, float h, int u, int v, int rw, int rh) {
		sprite(g, tex("props"), x, y, w, h, u, v, rw, rh, 0xFFFFFFFF);
	}

	// ================= カード =================
	/** カード 1 枚（幅 w、高さ w*1.4）。atk/hp が負なら元の値。full なら効果文まで。 */
	private void card(GuiGraphicsExtractor g, int id, float x, float y, float w, int atk, int hp, int maxHp, boolean full, int hl) {
		Def d = CardEngine.def(id);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(w / 100f, w / 100f);
		int kind = d.kind();
		// 選択などの光
		if (hl != 0) {
			float p = 0.6f + 0.4f * (float) Math.sin(t * 0.25);
			outline(g, -2, -2, 102, 142, alpha(hl, p), 5);
		}
		if (d.rarity() == CardEngine.CR) {
			float p = 0.5f + 0.5f * (float) Math.sin(t * 0.18);
			outline(g, -1, -1, 101, 141, alpha(0xFFB01020, 0.35f + 0.5f * p), 4);
		}
		g.fill(-1, -1, 101, 141, INKC);
		g.fill(0, 0, 100, 140, GOLD);
		g.fill(1, 1, 99, 2, GOLD_L);
		g.fillGradient(2, 2, 98, 138, BODY_TOP[kind], BODY_BOT[kind]);
		// 紙の古び・角の傷
		sprite(g, tex("props"), 2, 2, 96, 136, 96, 64, 32, 44, 0xB0FFFFFF);
		g.fill(0, 0, 4, 1, 0xFF3A2A10);
		g.fill(0, 0, 1, 5, 0xFF3A2A10);
		g.fill(96, 139, 100, 140, 0xFF3A2A10);
		g.fill(99, 133, 100, 140, 0xFF3A2A10);
		g.fill(97, 0, 100, 2, 0xFF5A4418);
		// 名前の帯
		g.fill(4, 4, 96, 17, 0xFF140C18);
		g.fill(4, 17, 96, 18, GOLD);
		String name = s.cardName(id);
		float ns = Math.min(1.0f, 76f / Math.max(1, font.width(name)));
		txt(g, name, 6, 6 + (1 - ns) * 4, 0xFFECE2C8, ns);
		props(g, 85, 5, 10, 10, 32 + kind * 10, 64, 10, 10);
		// 星（レベル＝ソウル）
		for (int i = 0; i < d.cost(); i++) props(g, 89 - i * 8, 19.5f, 7, 7, 62, 64, 6, 6);
		// 絵の窓（金属の枠）
		g.fill(9, 27, 91, 109, 0xFF5A5668);
		g.fill(10, 28, 90, 29, 0xFF9A96AC);
		g.fill(10, 28, 11, 108, 0xFF9A96AC);
		g.fill(11, 29, 89, 107, 0xFF1E1A24);
		Art.Tex art = tex("art");
		if (art != null) sprite(g, art, 12, 30, 76, 76, (id % 8) * 48, (id / 8) * 48, 48, 48, 0xFFFFFFFF);
		else g.fill(12, 30, 88, 106, 0xFF301830);
		if (id == HEROINE_CARD) {
			// 人物は描かない：館の亡霊のスキンを貼る
			SkinPortrait.full(g, GHOST_SKIN, 50 - 19, 31, 2.3f, false);
			g.fill(12, 30, 88, 106, 0x40800010);
		}
		// ホイル（レア以上）：斜めに走る光
		if (d.rarity() >= CardEngine.R) {
			float speed = d.rarity() == CardEngine.R ? 1.2f : 2.0f;
			float pos = (t * speed + id * 37) % 220 - 60;
			int col = d.rarity() == CardEngine.CR ? 0x40FF3040 : d.rarity() == CardEngine.SR ? 0x48FFF0C0 : 0x30C0E8FF;
			for (int yy = 0; yy < 76; yy += 2) {
				int x0 = (int) (pos - yy * 0.6f);
				int a0 = Math.max(12, x0), a1 = Math.min(88, x0 + 14);
				if (a1 > a0) g.fill(a0, 30 + yy, a1, 32 + yy, col);
			}
		}
		if (d.rarity() == CardEngine.CR) {
			float p = 0.5f + 0.5f * (float) Math.sin(t * 0.18);
			g.fill(12, 30, 88, 106, alpha(0xFF600010, 0.25f * p));
		}
		// 種族と効果文の枠
		g.fill(5, 111, 95, 128, 0xFF181216);
		g.fill(5, 111, 95, 112, GOLD);
		if (full) {
			String kindLine = (kind == CardEngine.MON ? (id >= 19 ? "霊" : "旅の仲間") : KIND[kind]) + " / " + CardEngine.RARITY_NAME[d.rarity()];
			txt(g, kindLine, 7, 113, 0xFFC8AA6E, 0.55f);
			List<String> lines = Draw.wrap(font, s.cardText(id), 150);
			for (int i = 0; i < Math.min(2, lines.size()); i++) txt(g, lines.get(i), 7, 118.5f + i * 4.6f, 0xFFDCD6C8, 0.55f);
		} else {
			String kw = d.guard() ? "守護" : d.haste() ? "速攻" : kind == CardEngine.TRAP ? "罠" : kind == CardEngine.SPELL ? "魔法" : "";
			if (!kw.isEmpty()) txt(g, kw, 7, 114, 0xFFC8AA6E, 0.9f);
		}
		// 攻撃力 / 体力
		if (kind == CardEngine.MON) {
			int a = atk < 0 ? d.atk() : atk, hpv = hp < 0 ? d.hp() : hp, mh = maxHp < 0 ? d.hp() : maxHp;
			g.fill(5, 129, 95, 138, 0xFF0A060A);
			int ac = a > d.atk() ? 0xFF90FF90 : a < d.atk() ? 0xFFFF8080 : 0xFFFFBE5A;
			int hc = hpv < mh ? 0xFFFF6060 : hpv > d.hp() ? 0xFF90FF90 : 0xFF8CDCFF;
			txt(g, "攻" + a, 7, 129.5f, ac, 0.95f);
			String hs = "体" + hpv;
			txt(g, hs, 93 - font.width(hs) * 0.95f, 129.5f, hc, 0.95f);
		}
		pose.popMatrix();
	}

	private void back(GuiGraphicsExtractor g, float x, float y, float w) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(w / 100f, w / 100f);
		g.fill(-1, -1, 101, 141, INKC);
		g.fill(0, 0, 100, 140, GOLD);
		g.fillGradient(3, 3, 97, 137, 0xFF2A1438, 0xFF120818);
		outline(g, 10, 10, 90, 130, 0xFF5A4418, 1);
		props(g, 18, 38, 64, 64, 0, 80, 32, 32);
		pose.popMatrix();
	}

	// ================= 箱 → パック =================
	private void darkBg(GuiGraphicsExtractor g) {
		table(g);
		g.fill(0, 0, VW, VH, 0x70000000);
		candles(g);
	}

	/** 盤面：ユーザーの画像（card/bg_table）。無い間は図形の黒い布と魔法陣の線だけ。 */
	private void table(GuiGraphicsExtractor g) {
		Art.Tex b = Art.get("card/bg_table");
		if (b != null) {
			float sc = Math.max((float) VW / b.w(), (float) VH / b.h());
			int rw = Math.min(b.w(), Math.round(VW / sc)), rh = Math.min(b.h(), Math.round(VH / sc));
			sprite(g, b, 0, 0, VW, VH, (b.w() - rw) / 2, (b.h() - rh) / 2, rw, rh, 0xFFFFFFFF);
			return;
		}
		g.fillGradient(0, 0, VW, VH / 2, 0xFF0A070E, 0xFF1A1224);
		g.fillGradient(0, VH / 2, VW, VH, 0xFF1A1224, 0xFF08060A);
		// 布の織り目
		for (int y = 0; y < VH; y += 3) g.fill(0, y, VW, y + 1, 0x0CFFFFFF);
		for (int x = 0; x < VW; x += 4) g.fill(x, 0, x + 1, VH, 0x0A000000);
		// 周辺減光
		for (int i = 0; i < 6; i++) {
			int c = 0x16000000;
			g.fill(0, 0, VW, 6 + i * 6, c);
			g.fill(0, VH - 6 - i * 6, VW, VH, c);
			g.fill(0, 0, 10 + i * 10, VH, c);
			g.fill(VW - 10 - i * 10, 0, VW, VH, c);
		}
		// 魔法陣の線
		int l1 = 0x903A0C18, l2 = 0xB05A1424;
		ring(g, 240, 128, 124, 72, l1);
		ring(g, 240, 128, 106, 62, l2);
		ring(g, 240, 128, 62, 36, l1);
		float[] px = new float[6], py = new float[6];
		for (int i = 0; i < 6; i++) {
			double a = Math.toRadians(-90 + i * 144);
			px[i] = 240 + (float) (106 * Math.cos(a));
			py[i] = 128 + (float) (62 * Math.sin(a));
		}
		for (int i = 0; i < 5; i++) dotLine(g, px[i], py[i], px[i + 1], py[i + 1], l1);
		for (int i = 0; i < 12; i++) {
			double a = Math.toRadians(i * 30 + t * 0.1);
			int x = 240 + (int) (115 * Math.cos(a)), y = 128 + (int) (67 * Math.sin(a));
			g.fill(x - 1, y - 1, x + 2, y + 2, l2);
		}
		g.fill(60, 128, 420, 129, 0x60401020);
	}

	private void ring(GuiGraphicsExtractor g, int cx, int cy, int rx, int ry, int c) {
		int n = (int) ((rx + ry) * 3.2);
		for (int i = 0; i < n; i++) {
			double a = i * Math.PI * 2 / n;
			int x = cx + (int) Math.round(rx * Math.cos(a)), y = cy + (int) Math.round(ry * Math.sin(a));
			g.fill(x, y, x + 1, y + 1, c);
		}
	}

	private void dotLine(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int c) {
		float len = (float) Math.hypot(x1 - x0, y1 - y0);
		for (float d = 0; d < len; d += 1) {
			int x = (int) (x0 + (x1 - x0) * d / len), y = (int) (y0 + (y1 - y0) * d / len);
			g.fill(x, y, x + 1, y + 1, c);
		}
	}

	private void renderBoxes(GuiGraphicsExtractor g) {
		darkBg(g);
		int n = s.packCount;
		float sp = Math.min(56, 440f / n);
		float x0 = VW / 2f - sp * n / 2f;
		int pt = s.phaseT;
		for (int i = 0; i < n; i++) {
			float cx = x0 + sp * i + sp / 2;
			float cy = 140;
			if (pt < 80) {
				float amp = pt < 55 ? 0.5f + pt / 18f : 3f;
				float dx = (float) Math.sin(t * 1.9 + i * 1.3) * amp, dy = (float) Math.abs(Math.cos(t * 2.3 + i)) * -amp;
				if (pt >= 50) glow(g, (int) cx, (int) cy, 30, 0xFFE0A0, (pt - 50) / 30f);
				props(g, cx - 20 + dx, cy - 20 + dy, 40, 40, 0, 0, 32, 32);
			} else {
				float a = ease((pt - 80) / 25f);
				glow(g, (int) cx, (int) cy, 34, 0xA060FF, 1 - a * 0.6f);
				float bob = (float) Math.sin(t * 0.15 + i) * 2;
				props(g, cx - 18, cy - 27 + bob - (1 - a) * 10, 36, 54, 32, 0, 32, 48);
			}
		}
		if (pt >= 75 && pt < 100) g.fill(0, 0, VW, VH, alpha(0xFFFFFFFF, 1 - (pt - 75) / 25f));
		String cap = pt < 50 ? "拾った「開かない箱」が……ガタガタと震えている" : pt < 80 ? "箱が光りはじめた……！" : "箱が " + n + " 個のカードパックに変わった！";
		box(g, 90, 40, 300, 22);
		ctxt(g, cap, VW / 2f, 47, 0xFFF0E0D0, 1f);
		help(g, "V: とばす");
	}

	private void box(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, 0xC0100810);
		outline(g, x, y, x + w, y + h, 0xFF5A4418, 1);
	}

	private void help(GuiGraphicsExtractor g, String str) {
		g.fill(0, VH - 11, VW, VH, 0xD0000000);
		g.fill(0, VH - 11, VW, VH - 10, 0xFF3A2A18);
		ctxt(g, str, VW / 2f, VH - 9, 0xFFDCDCDC, 0.8f);
	}

	// ================= パック開封 =================
	private void renderPacks(GuiGraphicsExtractor g) {
		darkBg(g);
		g.fill(0, 0, VW, VH, 0x60000000);
		// 待っているパック（下に並ぶ）
		int rest = s.packCount - s.packIdx - 1;
		for (int i = 0; i < rest; i++) props(g, 20 + i * 22, 214, 18, 27, 32, 0, 32, 48);
		txt(g, "のこり " + rest + " パック", 20, 204, 0xFFB0A0C0, 0.8f);
		ctxt(g, "パック開封  " + (s.packIdx + 1) + " / " + s.packCount, VW / 2f, 8, 0xFFE8C870, 1.3f);
		ctxt(g, "目的：パックを開けて、デッキを強くする", VW / 2f, 22, 0xFFB0A0C0, 0.75f);
		float cx = VW / 2f, cy = 120;
		if (s.packState == 0) {
			float bob = (float) Math.sin(t * 0.12) * 3;
			glow(g, (int) cx, (int) cy, 70, 0x8040FF, 0.8f);
			props(g, cx - 32, cy - 48 + bob, 64, 96, 32, 0, 32, 48);
			ctxt(g, "Z: パックを開ける", cx, 180, 0xFFFFF0C0, 1f);
			help(g, "Z: 開ける　V: 全部まとめて開ける");
			return;
		}
		float pt = s.packT + (t - s.time);
		int tear = CardSim.TEAR_T, spread = CardSim.SPREAD_T;
		if (pt < tear + spread) {
			// パックを破る：震え → 上の封が裂けて飛ぶ → 光
			float sh = pt < tear ? pt / tear * 3 : 0;
			float dx = (float) Math.sin(t * 3.1) * sh;
			float fall = pt < tear ? 0 : ease((pt - tear) / spread) * 120;
			glow(g, (int) cx, (int) cy, 80, 0xFFE0A0, Math.min(1, pt / tear));
			props(g, cx - 32 + dx, cy - 48 + 14 + fall, 64, 82, 32, 7, 32, 41);
			float rip = Math.min(1, pt / (tear * 0.8f));
			float lift = pt < tear * 0.8f ? 0 : ease((pt - tear * 0.8f) / 10f);
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(cx - 32 + dx + lift * 40, cy - 48 - lift * 40);
			pose.rotate(lift * 0.9f);
			sprite(g, tex("props"), 0, 0, 64, 14, 32, 0, 32, 7, 0xFFFFFFFF);
			pose.popMatrix();
			g.fill((int) (cx - 32), (int) (cy - 35), (int) (cx - 32 + 64 * rip), (int) (cy - 33), 0xFFFFF0C0);
			if (pt >= tear) {
				// カードが飛び出して並ぶ
				float a = ease((pt - tear) / spread);
				for (int j = 0; j < 5; j++) {
					float tx = packCardX(j), ty = 66;
					back(g, cx - 28 + (tx - (cx - 28)) * a, cy - 40 + (ty - (cy - 40)) * a, 56);
				}
			}
			help(g, "V: 全部まとめて開ける");
			return;
		}
		for (int j = 0; j < 5; j++) {
			int id = s.packs[s.packIdx][j];
			float x = packCardX(j), y = 66;
			if (j >= s.flipped) {
				back(g, x, y + (float) Math.sin(t * 0.2 + j) * 1.5f, 56);
				continue;
			}
			float age = flipAge(j);
			int rar = CardEngine.def(id).rarity();
			// レア度の光
			if (rar >= CardEngine.R) {
				int col = rar == CardEngine.CR ? 0xFF1020 : rar == CardEngine.SR ? 0xFFD060 : 0x80C8FF;
				float a = rar == CardEngine.CR ? 0.8f + 0.4f * (float) Math.sin(t * 0.3) : 1f;
				glow(g, (int) (x + 28), (int) (y + 39), rar == CardEngine.R ? 44 : 56, col, a);
				if (rar >= CardEngine.SR) rays(g, x + 28, y + 39, col, rar == CardEngine.CR ? 0.6f : 1f);
			}
			float f = Math.min(1, age / 8f); // めくり 0..1
			float sx = Math.abs((float) Math.cos(f * Math.PI));
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(x + 28, y);
			pose.scale(Math.max(0.02f, sx), 1);
			pose.translate(-(x + 28), -y);
			float pop = f < 1 ? 0 : (float) Math.max(0, 1 - (age - 8) / 10f) * 4;
			if (f < 0.5f) back(g, x, y, 56);
			else card(g, id, x - pop, y - pop * 1.4f, 56 + pop * 2, -1, -1, -1, false, 0);
			pose.popMatrix();
			if (f >= 0.5f) {
				int rc = rar == CardEngine.CR ? 0xFFFF4050 : rar == CardEngine.SR ? 0xFFFFD860 : rar == CardEngine.R ? 0xFF9AD8FF : 0xFFB0A8A0;
				ctxt(g, CardEngine.RARITY_NAME[rar], x + 28, y + 82, rc, rar >= CardEngine.SR ? 1f : 0.8f);
			}
		}
		// めくった最後のカードを大きく
		if (s.flipped > 0) {
			int id = s.packs[s.packIdx][s.flipped - 1];
			box(g, 120, 168, 240, 30);
			ctxt(g, "「" + s.cardName(id) + "」", VW / 2f, 172, 0xFFFFF0C0, 1f);
			ctxt(g, s.cardText(id), VW / 2f, 184, 0xFFC8C0D0, 0.7f);
		}
		help(g, s.flipped < 5 ? "Z: めくる　V: 全部まとめて開ける" : "Z: つぎへ　V: 全部まとめて開ける");
	}

	private float packCardX(int j) {
		return VW / 2f + (j - 2) * 70 - 28;
	}

	private float flipAge(int j) {
		for (int i = s.fx.size() - 1; i >= 0; i--) {
			CardSim.Fx f = s.fx.get(i);
			if (f.kind() == CardSim.FX_FLIP && f.slot() == j) return t - f.tick();
		}
		return 99;
	}

	private void rays(GuiGraphicsExtractor g, float cx, float cy, int rgb, float a) {
		var pose = g.pose();
		for (int i = 0; i < 8; i++) {
			pose.pushMatrix();
			pose.translate(cx, cy);
			pose.rotate((float) (t * 0.03 + i * Math.PI / 4));
			g.fill(0, -2, 70, 2, alpha(0xFF000000 | rgb, 0.22f * a));
			g.fill(0, -1, 50, 1, alpha(0xFF000000 | rgb, 0.3f * a));
			pose.popMatrix();
		}
	}

	// ================= デッキ一覧 =================
	private void renderDeck(GuiGraphicsExtractor g) {
		darkBg(g);
		g.fill(0, 0, VW, VH, 0x80000000);
		ctxt(g, "デッキ完成！「旅の思い出」（" + s.deck.length + " 枚）", VW / 2f, 10, 0xFFE8C870, 1.3f);
		ctxt(g, "基本デッキ ＋ パック " + s.packCount + " 個のカードから、強い順に 20 枚", VW / 2f, 26, 0xFFB0A0C0, 0.8f);
		int cols = 10;
		float cw = 40, gap = 4;
		float x0 = VW / 2f - (cols * (cw + gap) - gap) / 2f;
		for (int i = 0; i < s.deck.length; i++) {
			float x = x0 + (i % cols) * (cw + gap), y = 42 + (i / cols) * 64;
			float a = ease((s.phaseT + (t - s.time) - i * 1.5f) / 8f);
			if (a <= 0) continue;
			card(g, s.deck[i], x, y + (1 - a) * 12, cw, -1, -1, -1, false, 0);
			if (s.deckNew[i]) {
				g.fill((int) x + 24, (int) y - 3, (int) x + 42, (int) y + 4, 0xFFB01828);
				txt(g, "NEW", x + 26, y - 2, 0xFFFFFFFF, 0.6f);
			}
		}
		box(g, 110, 176, 260, 40);
		ctxt(g, "相手：「" + ENEMY_NAME + "」の呪いのデッキ", VW / 2f, 181, 0xFFE0B0C0, 0.9f);
		ctxt(g, "ライフ " + s.e.sides[1].maxLife + "　/　あなたのライフ 20", VW / 2f, 193, 0xFFC0B8C8, 0.8f);
		if (s.phaseT >= CardSim.DECK_HOLD) {
			ctxt(g, "Z: デュエル開始！", VW / 2f, 204, 0xFFFFF0C0, 0.9f);
			help(g, "Z: デュエル開始");
		}
	}

	// ================= デュエル =================
	static float slotX(int i) {
		return 115 + i * 52;
	}

	static float fieldY(int side) {
		return side == 1 ? 64 : 134;
	}

	static final float FW = 42;

	private float[] heroCenter(int side) {
		return side == 1 ? new float[] {240, 31} : new float[] {34, 230};
	}

	private float[] slotCenter(int side, int slot) {
		if (slot < 0) return heroCenter(side);
		return new float[] {slotX(slot) + FW / 2, fieldY(side) + FW * 0.7f};
	}

	/** 手札 i 枚目の位置 {x, y, 角度, 幅}。 */
	private float[] handPos(int i, int n, boolean sel) {
		float spread = Math.min(40, 220f / Math.max(1, n));
		float off = i - (n - 1) / 2f;
		float x = 236 + off * spread - 24, y = 210 + off * off * 1.6f;
		float ang = off * 0.06f;
		if (sel) return new float[] {x - 4, 176, 0, 56};
		return new float[] {x, y, ang, 48};
	}

	private void candles(GuiGraphicsExtractor g) {
		float[][] cs = {{112, 30}, {368, 30}, {388, 250}};
		for (int i = 0; i < cs.length; i++) {
			int cx = (int) cs[i][0], cy = (int) cs[i][1];
			float fl = 0.85f + 0.15f * (float) Math.sin(t * 0.5 + i * 2) + 0.05f * (float) Math.sin(t * 1.7 + i);
			glow(g, cx, cy - 6, (int) (34 * fl), 0xF09040, 0.9f);
			props(g, cx - 4, cy - 2, 8, 20, 0, 48, 8, 20);
			int fr = (int) ((t / 4 + i) % 3);
			props(g, cx - 4, cy - 11, 8, 10, 8 + fr * 8, 48, 8, 10);
		}
	}

	private CardSim.Fx latest(int kind, int side, int slot, float maxAge) {
		for (int i = s.fx.size() - 1; i >= 0; i--) {
			CardSim.Fx f = s.fx.get(i);
			if (t - f.tick() > maxAge) break;
			if (f.kind() == kind && f.side() == side && (slot == Integer.MIN_VALUE || f.slot() == slot)) return f;
		}
		return null;
	}

	private void renderDuel(GuiGraphicsExtractor g) {
		CardEngine e = s.e;
		table(g);
		candles(g);
		boolean myTurn = s.phase == CardSim.PH_DUEL && e.turn == 0 && e.winner < 0;
		boolean input = myTurn && s.lock == 0 && s.pending == null;

		// ---- 相手 ----
		hero(g, 1);
		for (int i = 0; i < CardEngine.TRAPS; i++) if (e.sides[1].traps[i] >= 0) back(g, 168 + i * 18, 26, 15);
		int eh = e.sides[1].hand.size();
		for (int i = 0; i < eh; i++) back(g, 296 + i * 12, -10 + (float) Math.abs(i - (eh - 1) / 2f) * 1.5f, 18);
		txt(g, "山札 " + e.sides[1].deck.size(), 424, 6, 0xFFC8BED2, 0.75f);
		for (int i = 0; i < e.sides[1].maxSoul; i++) props(g, 424 + (i % 5) * 9, 16 + (i / 5) * 9, 8, 8, i < e.sides[1].soul ? 32 : 44, 48, 12, 12);
		// 残り時間（デュエル全体）
		int left = Math.max(0, (CardSim.DUEL_LIMIT_T - s.duelT) / 20);
		txt(g, String.format("のこり %d:%02d", left / 60, left % 60), 6, 6, left < 60 ? 0xFFFF6060 : 0xFF9A90A8, 0.75f);
		txt(g, "ターン " + Math.max(1, e.turnNo), 6, 15, 0xFF9A90A8, 0.75f);

		// ---- 場の枠 ----
		for (int sd = 0; sd < 2; sd++)
			for (int i = 0; i < CardEngine.SLOTS; i++) {
				int x = (int) slotX(i), y = (int) fieldY(sd);
				g.fill(x, y, x + 42, y + 59, 0x18A02040);
				outline(g, x, y, x + 42, y + 59, 0x40802838, 1);
			}

		// ---- 場のモンスター ----
		int selSide = -9, selSlot = -9; // カーソル（選んでいる物）
		if (input && !s.targeting) {
			if (s.zone == CardSim.Z_FIELD) {
				List<Integer> l = s.fieldSlots(0);
				if (s.idx < l.size()) { selSide = 0; selSlot = l.get(s.idx); }
			} else if (s.zone == CardSim.Z_ENEMY) {
				List<Integer> l = s.enemyRow();
				if (s.idx < l.size()) { selSide = 1; selSlot = l.get(s.idx); }
			}
		}
		int tgtSide = -9, tgtSlot = -9;
		if (s.targeting && s.tgtIdx < s.targets.size()) {
			tgtSlot = s.targets.get(s.tgtIdx);
			tgtSide = s.srcKind == 1 && s.srcIdx < e.sides[0].hand.size() && CardEngine.def(e.sides[0].hand.get(s.srcIdx)).target() == CardEngine.TG_ALLY_MON ? 0 : 1;
		}
		// 体当たり中の物は最後に描く
		CardSim.Fx lunge = null;
		for (int i = s.fx.size() - 1; i >= 0; i--) {
			CardSim.Fx f = s.fx.get(i);
			if (t - f.tick() > 16) break;
			if (f.kind() == CardSim.FX_LUNGE) { lunge = f; break; }
		}
		for (int sd = 1; sd >= 0; sd--) {
			for (int i = 0; i < CardEngine.SLOTS; i++) {
				CardEngine.Mon m = e.sides[sd].field[i];
				CardSim.Fx death = latest(CardEngine.EV_DEATH, sd, i, 22);
				if (death != null && (m == null || latest(CardEngine.EV_SUMMON, sd, i, 22) == null || latest(CardEngine.EV_SUMMON, sd, i, 22).tick() < death.tick())) {
					crumble(g, death.def(), slotX(i), fieldY(sd), t - death.tick());
				}
				if (m == null) continue;
				if (lunge != null && lunge.side() == sd && lunge.slot() == i) continue;
				float x = slotX(i), y = fieldY(sd);
				CardSim.Fx sum = latest(CardEngine.EV_SUMMON, sd, i, 12);
				if (sum != null) {
					float a = ease((t - sum.tick()) / 10f);
					y -= (1 - a) * 14 * (sd == 0 ? -1 : 1);
					glow(g, (int) (x + 21), (int) (y + 29), (int) (40 * (1 - a)) + 1, sd == 0 ? 0x80D0FF : 0xFF3040, 1 - a);
				}
				CardSim.Fx hit = latest(CardEngine.EV_DMG_MON, sd, i, 10);
				if (hit != null) x += (float) Math.sin((t - hit.tick()) * 2.5) * 3 * (1 - (t - hit.tick()) / 10f);
				int hl = 0;
				if (sd == selSide && i == selSlot) hl = 0xFFFFE08C;
				else if (sd == tgtSide && i == tgtSlot) hl = 0xFFFF4040;
				else if (input && sd == 0 && e.canAttack(0, i)) hl = 0xFF60E070;
				card(g, m.def, x, y, FW, m.atk, m.hp, m.maxHp, false, hl);
				if (m.sick && !CardEngine.def(m.def).haste() && sd == e.turn) txt(g, "Zz", x + 30, y - 4 + (float) Math.sin(t * 0.15) * 1.5f, 0xFFB0C8FF, 0.8f);
				if (sd == 1 && i == tgtSlot && tgtSide == 1) reticle(g, x + 21, y + 29);
			}
		}

		// ---- 自分 ----
		hero(g, 0);
		for (int i = 0; i < CardEngine.TRAPS; i++) {
			int tid = e.sides[0].traps[i];
			if (tid < 0) continue;
			back(g, 70 + i * 18, 222, 15);
			props(g, 74 + i * 18, 234, 7, 7, 52, 64, 10, 10);
		}

		// ---- 右：ターン終了・ソウル・山札 ----
		boolean anyMove = myTurn && !s.e.legalActions(0).isEmpty();
		int bc = myTurn ? (anyMove ? 0xFF782030 : 0xFFB83040) : 0xFF3A2A30;
		if (myTurn && !anyMove) glow(g, 437, 121, 40, 0xFF6040, 0.6f + 0.4f * (float) Math.sin(t * 0.2));
		g.fill(401, 109, 473, 133, 0xFF2A0C14);
		g.fillGradient(402, 110, 472, 132, bc, 0xFF300810);
		outline(g, 402, 110, 472, 132, GOLD, 1);
		ctxt(g, myTurn ? "ターン終了" : "相手のターン", 437, 116, myTurn ? 0xFFFFE6DC : 0xFF9A8A90, 1f);
		// ろうそくの導火線（このターンの残り）
		if (myTurn) {
			float r = Math.max(0, s.turnT / (float) CardSim.TURN_LIMIT_T);
			g.fill(404, 135, 470, 138, 0xFF281E1E);
			g.fill(404, 135, 404 + (int) (66 * r), 138, s.turnT < 200 ? 0xFFFF5040 : 0xFFF09640);
			glow(g, 404 + (int) (66 * r), 136, 5, 0xFFC060, 1);
			ctxt(g, "V", 437, 140, 0xFFB4AAA0, 0.7f);
		}
		back(g, 424, 150, 22);
		ctxt(g, "山札 " + e.sides[0].deck.size(), 435, 183, 0xFFC8BED2, 0.75f);
		CardEngine.Side me = e.sides[0];
		for (int i = 0; i < 10; i++) {
			boolean has = i < me.maxSoul, full = i < me.soul;
			float gx = 405 + (i % 5) * 13, gy = 198 + (i / 5) * 13;
			if (full) glow(g, (int) gx + 6, (int) gy + 6, 7, 0x40C8F0, 0.7f);
			if (has || i < 10) props(g, gx, gy, 12, 12, full ? 32 : 44, 48, 12, 12);
			if (!has) g.fill((int) gx + 2, (int) gy + 2, (int) gx + 10, (int) gy + 10, 0x80000000);
		}
		ctxt(g, "ソウル " + me.soul + "/" + me.maxSoul, 437, 226, 0xFF8CDCFF, 0.9f);

		// ---- 手札（扇）----
		int n = me.hand.size();
		int hide = s.pending != null && s.pendingSide == 0 && s.pending[0] == 1 ? s.pending[1] : -1;
		int selH = input && !s.targeting && s.zone == CardSim.Z_HAND ? s.idx : s.targeting && s.srcKind == 1 ? s.srcIdx : -1;
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < n; i++) {
				if (i == hide) continue;
				boolean sel = i == selH;
				if ((pass == 1) != sel) continue;
				float[] p = handPos(i, n, sel);
				var pose = g.pose();
				pose.pushMatrix();
				pose.translate(p[0] + p[3] / 2, p[1] + p[3] * 1.4f);
				pose.rotate(p[2]);
				pose.translate(-(p[0] + p[3] / 2), -(p[1] + p[3] * 1.4f));
				CardSim.Fx dr = latest(CardEngine.EV_DRAW, 0, i, 10);
				float dy = dr == null ? 0 : (1 - ease((t - dr.tick()) / 10f)) * 40;
				CardSim.Fx deny = sel ? latest(CardSim.FX_DENY, 0, i, 10) : null;
				float dx = deny == null ? 0 : (float) Math.sin((t - deny.tick()) * 3) * 3;
				int hl = sel ? 0xFFFFE08C : (myTurn && e.canPlay(0, i) ? 0xFF60E070 : 0);
				card(g, me.hand.get(i), p[0] + dx, p[1] + dy, p[3], -1, -1, -1, false, hl);
				pose.popMatrix();
			}
		}

		// ---- 左：選んでいるカードを大きく ----
		int focus = s.focusCard();
		if (focus >= 0) card(g, focus, 8, 58, 92, focusAtk(0), focusAtk(1), focusAtk(2), true, 0);

		// ---- 狙いの矢印 ----
		if (s.targeting && tgtSlot != -9) {
			float[] from;
			if (s.srcKind == 1) {
				float[] p = handPos(s.srcIdx, n, true);
				from = new float[] {p[0] + p[3] / 2, p[1]};
			} else from = slotCenter(0, s.srcIdx);
			float[] to = slotCenter(tgtSide, tgtSlot);
			arrow(g, from[0], from[1], to[0], to[1], s.srcKind == 1 && tgtSide == 0 ? 0xFF60E0FF : 0xFFFF4040);
			if (tgtSlot < 0 || tgtSide == 0) reticle(g, to[0], to[1]);
		}
		if (input && !s.targeting && selSide == 1 && selSlot == -1) reticle(g, 240, 31);

		// ---- 体当たり ----
		if (lunge != null) {
			CardEngine.Mon m = e.sides[lunge.side()].field[lunge.slot()];
			float age = t - lunge.tick();
			float f = age < 8 ? ease(age / 8f) : 1 - ease((age - 8) / 8f);
			float[] from = {slotX(lunge.slot()), fieldY(lunge.side())};
			float[] to = slotCenter(1 - lunge.side(), lunge.amount());
			float x = from[0] + (to[0] - FW / 2 - from[0]) * f * 0.8f, y = from[1] + (to[1] - FW * 0.7f - from[1]) * f * 0.8f;
			int def = m != null ? m.def : lunge.def();
			card(g, def, x - f * 3, y - f * 4, FW + f * 6, m != null ? m.atk : -1, m != null ? m.hp : -1, m != null ? m.maxHp : -1, false, 0xFFFF6040);
		}

		// ---- 相手のカード・罠の発動（中央に大きく）----
		for (int i = s.fx.size() - 1; i >= 0; i--) {
			CardSim.Fx f = s.fx.get(i);
			float age = t - f.tick();
			if (age > 36) break;
			if (f.kind() == CardSim.FX_PLAY && f.side() == 1 && age < 30) {
				float a = ease(age / 8f), out = age > 24 ? ease((age - 24) / 6f) : 0;
				float w = 70 * a * (1 - out * 0.6f);
				glow(g, 240, 112, 60, 0xFF2030, a * (1 - out));
				if (CardEngine.def(f.def()).kind() == CardEngine.TRAP) back(g, 240 - w / 2, 60 + (1 - a) * -40 + out * -40, w);
				else card(g, f.def(), 240 - w / 2, 60 + (1 - a) * -40, w, -1, -1, -1, false, 0);
				break;
			}
			if (f.kind() == CardEngine.EV_TRAP_FIRE && age < 34) {
				float a = ease(age / 6f), out = age > 28 ? ease((age - 28) / 6f) : 0;
				float w = 76 * a;
				g.fill(0, 0, VW, VH, alpha(0x60000000, 1 - out));
				rays(g, 240, 115, f.side() == 1 ? 0xFF2030 : 0x80D0FF, 1 - out);
				card(g, f.def(), 240 - w / 2, 64 - out * 30, w, -1, -1, -1, false, 0);
				ctxt(g, f.side() == 1 ? "罠発動！" : "罠発動！", 240, 52 - out * 30, f.side() == 1 ? 0xFFFF4050 : 0xFF80E0FF, 1.6f);
				break;
			}
		}
		// ---- 自分のカードが飛んでいく ----
		CardSim.Fx myPlay = latest(CardSim.FX_PLAY, 0, Integer.MIN_VALUE, 12);
		if (myPlay != null && s.pending != null) {
			float a = ease((t - myPlay.tick()) / 10f);
			float[] p = handPos(myPlay.slot(), n, true);
			Def d = CardEngine.def(myPlay.def());
			float[] to = d.kind() == CardEngine.MON ? new float[] {slotX(e.sides[0].freeSlot() < 0 ? 2 : e.sides[0].freeSlot()), fieldY(0)}
				: d.kind() == CardEngine.TRAP ? new float[] {70, 222} : new float[] {219, 90};
			float w = p[3] + (FW - p[3]) * a;
			card(g, myPlay.def(), p[0] + (to[0] - p[0]) * a, p[1] + (to[1] - p[1]) * a, w, -1, -1, -1, false, 0xFF80D0FF);
		}

		// ---- ダメージの数字 ----
		for (CardSim.Fx f : s.fx) {
			float age = t - f.tick();
			if (age > 32) continue;
			boolean heal = f.kind() == CardEngine.EV_HEAL;
			if (f.kind() != CardEngine.EV_DMG_MON && f.kind() != CardEngine.EV_DMG_HERO && !heal) continue;
			if (heal && f.amount() <= 0) continue;
			float[] c = f.kind() == CardEngine.EV_DMG_MON ? slotCenter(f.side(), f.slot()) : heroCenter(f.side());
			if (f.kind() == CardEngine.EV_DMG_HERO && age < 6) g.fill(0, 0, VW, VH, alpha(f.side() == 0 ? 0x40FF0000 : 0x20FF0000, 1 - age / 6f));
			float pop = age < 4 ? 1 + (4 - age) * 0.25f : 1;
			float a = age > 24 ? 1 - (age - 24) / 8f : 1;
			String str = (heal ? "+" : "-") + f.amount();
			ctxt(g, str, c[0] + 1, c[1] - 6 - age * 0.8f + 1, alpha(0xFF000000, a), 1.8f * pop);
			ctxt(g, str, c[0], c[1] - 6 - age * 0.8f, alpha(heal ? 0xFF70FF90 : 0xFFFF3A3A, a), 1.8f * pop);
		}

		// ---- 目的（いつも 1 行）----
		if (s.phase == CardSim.PH_DUEL) txt(g, "目的：館の亡霊のライフを 0 にする", 6, 24, 0xFFC8B4D2, 0.7f);
		// ---- 初めてのヒント ----
		if (s.hintId >= 0 && t - s.hintTick < 110) {
			float age = t - s.hintTick;
			float a = Math.min(1, Math.min(age / 6f, (110 - age) / 10f));
			String hs = CardSim.HINTS[s.hintId];
			int w = (int) (font.width(hs) * 0.8f) + 30;
			int hx = 240 - w / 2, hy = 58 - (int) ((1 - Math.min(1, age / 6f)) * 8);
			g.fill(hx, hy, hx + w, hy + 14, alpha(0xE0101820, a));
			outline(g, hx, hy, hx + w, hy + 14, alpha(0xFF80C8FF, a), 1);
			txt(g, "ヒント", hx + 4, hy + 4, alpha(0xFF80C8FF, a), 0.6f);
			txt(g, hs, hx + 24, hy + 3.5f, alpha(0xFFF0F0F0, a), 0.8f);
		}

		// ---- 伝言 ----
		if (s.time - s.msgTick < 70 && !s.msg.isEmpty()) {
			float a = Math.min(1, (70 - (t - s.msgTick)) / 10f);
			int w = (int) (font.width(s.msg) * 0.8f) + 16;
			g.fill(240 - w / 2, 123, 240 + w / 2, 133, alpha(0xC0000000, a));
			ctxt(g, s.msg, 240, 124.5f, alpha(0xFFFFF0C8, a), 0.8f);
		}

		// ---- ターンの帯 ----
		CardSim.Fx turn = null;
		for (int i = s.fx.size() - 1; i >= 0; i--) {
			CardSim.Fx f = s.fx.get(i);
			if (t - f.tick() > 44) break;
			if (f.kind() == CardEngine.EV_TURN) { turn = f; break; }
		}
		if (turn != null && s.phase == CardSim.PH_DUEL) {
			float age = t - turn.tick();
			float in = ease(age / 8f), out = age > 34 ? ease((age - 34) / 10f) : 0;
			float off = (1 - in) * -VW + out * VW;
			boolean mine = turn.side() == 0;
			int top = mine ? 0xE0203048 : 0xE0480A14, bot = mine ? 0xE00A1020 : 0xE0180408;
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(off, 0);
			g.fill(0, 102, VW, 104, mine ? 0xFF80C0FF : 0xFFFF3040);
			g.fillGradient(0, 104, VW, 146, top, bot);
			g.fill(0, 146, VW, 148, mine ? 0xFF80C0FF : 0xFFFF3040);
			ctxt(g, mine ? "あなたのターン" : "相手のターン", 240, 110, 0xFFFFFFFF, 2.4f);
			ctxt(g, "ターン " + turn.amount(), 240, 134, mine ? 0xFFB0D0FF : 0xFFFFB0B0, 0.9f);
			pose.popMatrix();
		}

		if (s.phase == CardSim.PH_DUEL) {
			if (s.targeting) help(g, "←→: 対象を選ぶ　Z: 決定　X: 取消　V: ターン終了");
			else if (myTurn) help(g, "←→: 選ぶ　↑↓: 手札／場／相手　Z: 出す・攻撃　X: 取消　V: ターン終了");
			else help(g, "相手のターン……");
		}
	}

	/** 大きく見せるカードが場のモンスターなら今の値。i: 0=攻, 1=体, 2=最大体力。 */
	private int focusAtk(int i) {
		if (s.e.turn != 0 && !s.targeting) return -1;
		CardEngine.Mon m = null;
		if (s.targeting && s.srcKind == 2) m = s.e.sides[0].field[s.srcIdx];
		else if (!s.targeting && s.zone == CardSim.Z_FIELD) {
			List<Integer> l = s.fieldSlots(0);
			if (s.idx < l.size()) m = s.e.sides[0].field[l.get(s.idx)];
		} else if (!s.targeting && s.zone == CardSim.Z_ENEMY) {
			List<Integer> l = s.enemyRow();
			if (s.idx < l.size() && l.get(s.idx) >= 0) m = s.e.sides[1].field[l.get(s.idx)];
		}
		if (m == null) return -1;
		return i == 0 ? m.atk : i == 1 ? m.hp : m.maxHp;
	}

	private void hero(GuiGraphicsExtractor g, int side) {
		CardEngine.Side sd = s.e.sides[side];
		float x = side == 1 ? 212 : 8, y = side == 1 ? 4 : 204;
		CardSim.Fx hit = latest(CardEngine.EV_DMG_HERO, side, Integer.MIN_VALUE, 10);
		if (hit != null) x += (float) Math.sin((t - hit.tick()) * 2.6) * 3 * (1 - (t - hit.tick()) / 10f);
		if (side == 1) glow(g, (int) x + 28, (int) y + 28, 40, 0x8090C0, 0.5f + 0.2f * (float) Math.sin(t * 0.1));
		g.fill((int) x, (int) y, (int) x + 56, (int) y + 54, GOLD);
		g.fill((int) x + 1, (int) y + 1, (int) x + 55, (int) y + 53, 0xFF0A080E);
		SkinPortrait.face(g, side == 1 ? GHOST_SKIN : SkinPortrait.skinFor("you"), x + 4, y + 3, 48);
		if (side == 1) g.fill((int) x + 4, (int) y + 3, (int) x + 52, (int) y + 51, 0x40A0C0FF);
		else g.fill((int) x + 4, (int) y + 3, (int) x + 52, (int) y + 51, 0x30000000);
		if (hit != null && t - hit.tick() < 6) g.fill((int) x + 1, (int) y + 1, (int) x + 55, (int) y + 53, 0x80FF2020);
		// ライフの宝石
		int lx = (int) x + (side == 1 ? 56 : 52), ly = (int) y + (side == 1 ? 46 : 46);
		disc(g, lx, ly, 10, 0xFF3A0610);
		disc(g, lx, ly, 9, sd.life <= 5 ? 0xFFD01828 : 0xFF8C1020);
		disc(g, lx - 2, ly - 3, 3, 0x40FFFFFF);
		ctxt(g, String.valueOf(Math.max(0, sd.life)), lx + 0.5f, ly - 4, 0xFFFFFFFF, 1f);
		if (side == 1) {
			String nm = ENEMY_NAME;
			txt(g, nm, 206 - font.width(nm), 8, 0xFFE6C8DC, 1f);
			txt(g, "手札 " + sd.hand.size(), 206 - font.width("手札 " + sd.hand.size()) * 0.75f, 18, 0xFFA898B0, 0.75f);
		} else {
			txt(g, "あなた", 66, 205, 0xFFDCE6F0, 1f);
		}
	}

	private void reticle(GuiGraphicsExtractor g, float cx, float cy) {
		float r = 16 + (float) Math.sin(t * 0.3) * 2;
		int c = 0xFFFF4040;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx, cy);
		pose.rotate(t * 0.05f);
		for (int i = 0; i < 4; i++) {
			pose.rotate((float) (Math.PI / 2));
			g.fill((int) r - 6, -1, (int) r, 1, c);
			g.fill((int) r - 1, -5, (int) r + 1, 5, c);
		}
		pose.popMatrix();
	}

	/** 狙いの矢印（流れる点線＋矢じり）。 */
	private void arrow(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int c) {
		float dx = x1 - x0, dy = y1 - y0;
		float len = (float) Math.sqrt(dx * dx + dy * dy);
		if (len < 1) return;
		// ゆるい弧
		float nx = -dy / len, ny = dx / len;
		float bend = Math.min(30, len * 0.15f);
		float off = (t * 0.6f) % 6;
		for (float d = off; d < len - 10; d += 6) {
			float u = d / len;
			float bx = x0 + dx * u + nx * bend * 4 * u * (1 - u), by = y0 + dy * u + ny * bend * 4 * u * (1 - u);
			int sz = 2 + (int) (u * 2);
			g.fill((int) bx - sz, (int) by - sz, (int) bx + sz, (int) by + sz, alpha(c, 0.55f + 0.45f * u));
		}
		float ang = (float) Math.atan2(dy, dx);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x1, y1);
		pose.rotate(ang);
		for (int i = 0; i < 10; i++) g.fill(-12 + i, -(10 - i) / 2 - 1, -11 + i, (10 - i) / 2 + 1, c);
		pose.popMatrix();
	}

	/** 倒れたカードが崩れて消える。 */
	private void crumble(GuiGraphicsExtractor g, int def, float x, float y, float age) {
		if (age > 22) return;
		float a = age / 22f;
		Art.Tex art = tex("art");
		// 6x8 のかけらに割れて落ちる
		int cols = 6, rows = 8;
		float cw = FW / cols, chh = FW * 1.4f / rows;
		for (int r = 0; r < rows; r++)
			for (int c = 0; c < cols; c++) {
				int hsh = (r * 7 + c * 13 + def * 3) % 11;
				float delay = hsh / 11f * 0.4f;
				float k = Math.max(0, (a - delay) / (1 - delay));
				float px = x + c * cw + (hsh - 5) * k * 2.5f, py = y + r * chh + k * k * 40;
				int col = (r == 0 || r >= rows - 1) ? GOLD : CardEngine.def(def).kind() == 0 ? 0xFF3A2244 : 0xFF16343A;
				if (r >= 2 && r <= 5 && c >= 1 && c <= 4) col = 0xFF2A2030;
				g.fill((int) px, (int) py, (int) (px + cw * (1 - k * 0.5f)), (int) (py + chh * (1 - k * 0.5f)), alpha(col, 1 - k));
			}
		if (a < 0.3f && art != null && def != HEROINE_CARD) sprite(g, art, x + 5, y + 12, 32, 32, (def % 8) * 48, (def / 8) * 48, 48, 48, alpha(0xFFFFFFFF, 1 - a / 0.3f));
		glow(g, (int) (x + FW / 2), (int) (y + 29), 26, 0xC0C0FF, 1 - a);
	}

	/** 遊び方の画面（キーで閉じる。再挑戦の時は 1 行だけ）。 */
	private void renderHowto(GuiGraphicsExtractor g) {
		darkBg(g);
		g.fill(0, 0, VW, VH, 0x90000000);
		float a = ease((s.phaseT + (t - s.time)) / 8f);
		boolean ready = s.phaseT >= CardSim.HOWTO_MIN;
		if (s.opened) {
			box(g, 70, 110, 340, 40);
			ctxt(g, "再挑戦：館の亡霊のライフを 0 にすれば勝ち", 240, 118, alpha(0xFFFFF0C0, a), 1f);
			if (ready) ctxt(g, "Z: はじめる", 240, 134, 0xFFB0A8C0, 0.8f);
			help(g, "Z: はじめる");
			return;
		}
		int x = 50, y = 26, w = 380, h = 214;
		g.fill(x - 2, y - 2, x + w + 2, y + h + 2, GOLD);
		g.fillGradient(x, y, x + w, y + h, 0xF0201028, 0xF00C0610);
		ctxt(g, s.howtoKind == 0 ? "遊び方：パック開封" : "遊び方：デュエル", 240, y + 8, 0xFFE8C870, 1.4f);
		String[][] rows = s.howtoKind == 0 ? new String[][] {
			{"目的", "拾った箱から出たパックを開けて、デッキを強くする"},
			{"操作", "Z: パックを開ける・カードをめくる　V: 全部まとめて開ける"},
			{"レア度", "コモン ＜ レア（青く光る）＜ スーパーレア（金）＜ 呪いレア（赤黒）"},
			{"デッキ", "基本のカードと開けたカードから、強い 20 枚が自動で選ばれる"},
			{"コツ", "館で箱をたくさん拾っているほど、パックが増えて強くなる"},
		} : new String[][] {
			{"目的", "館の亡霊のライフを 0 にすれば勝ち。自分のライフが 0 で負け"},
			{"操作", "←→: 選ぶ　↑↓: 手札／自分の場／相手　Z: 決定　X: 取消"},
			{"", "V: ターン終了（1 ターン 45 秒まで）"},
			{"ソウル", "毎ターン 1 つ増える（最大 10）。カードの星の数だけ使う"},
			{"モンスター", "場に出して戦う。出したターンは攻撃できない"},
			{"魔法・罠", "魔法はすぐ効く。罠は伏せておくと相手の行動で発動"},
			{"守護", "守護のモンスターがいる間は、それを先に倒す"},
			{"コツ", "相打ちで相手の場を減らし、空いたら本体を狙おう"},
		};
		for (int i = 0; i < rows.length; i++) {
			float ry = y + 30 + i * (s.howtoKind == 0 ? 26 : 20);
			if (!rows[i][0].isEmpty()) {
				g.fill(x + 10, (int) ry - 2, x + 70, (int) ry + 10, 0xFF3A1A40);
				ctxt(g, rows[i][0], x + 40, ry, 0xFFE8C870, 0.8f);
			}
			txt(g, rows[i][1], x + 78, ry, alpha(0xFFECE6F0, a), 0.85f);
		}
		if (ready) ctxt(g, "Z: わかった！", 240, y + h - 14, 0xFFFFF0C0, 1f);
		help(g, "Z: 閉じる");
	}

	/** 館の亡霊の登場（3 秒は止める）。 */
	private void renderChallenge(GuiGraphicsExtractor g) {
		darkBg(g);
		float pt = s.phaseT + (t - s.time);
		float a = ease(pt / 20f);
		g.fill(0, 0, VW, VH, alpha(0x90000000, a));
		if (pt < 4) g.fill(0, 0, VW, VH, alpha(0xFFFFFFFF, 1 - pt / 4f));
		glow(g, 240, 92, 80, 0x8090C0, a * (0.8f + 0.2f * (float) Math.sin(t * 0.2)));
		float sz = 64 + (1 - a) * 30;
		float jx = pt < 20 ? (float) Math.sin(t * 3) * 2 : 0;
		g.fill((int) (240 - sz / 2 - 2 + jx), (int) (92 - sz / 2 - 2), (int) (240 + sz / 2 + 2 + jx), (int) (92 + sz / 2 + 2), GOLD);
		SkinPortrait.face(g, GHOST_SKIN, 240 - sz / 2 + jx, 92 - sz / 2, sz);
		g.fill((int) (240 - sz / 2 + jx), (int) (92 - sz / 2), (int) (240 + sz / 2 + jx), (int) (92 + sz / 2), alpha(0x50A0C0FF, a));
		ctxt(g, ENEMY_NAME, 240, 136, alpha(0xFFE6C8DC, a), 1.6f);
		if (pt > 14) {
			float b = ease((pt - 14) / 10f);
			box(g, 60, 158, 360, 34);
			ctxt(g, "「この扉を通りたければ……", 240, 163, alpha(0xFFF0E0E8, b), 1f);
			ctxt(g, "わしの呪いのデッキで勝負せよ……！」", 240, 177, alpha(0xFFFF8090, b), 1.2f);
		}
		if (s.phaseT >= CardSim.CHALLENGE_HOLD) help(g, "Z: つぎへ");
	}

	// ================= 開始・決着 =================
	private void renderIntro(GuiGraphicsExtractor g) {
		float pt = s.phaseT + (t - s.time);
		float a = ease(pt / 12f), out = pt > 56 ? ease((pt - 56) / 14f) : 0;
		g.fill(0, 0, VW, VH, alpha(0xA0000000, 1 - out));
		if (pt < 6) g.fill(0, 0, VW, VH, alpha(0xFFFFFFFF, 1 - pt / 6f));
		rays(g, 240, 110, 0xFF2030, a * (1 - out));
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(240, 104);
		float sc = 3.2f - 0.8f * a;
		pose.scale(sc / 2.4f, sc / 2.4f);
		ctxt(g, "デュエル開始", 0, -12, alpha(0xFFFFE6C8, a * (1 - out)), 2.4f);
		pose.popMatrix();
		ctxt(g, ENEMY_NAME + "「さあ……デュエルの始まりだ」", 240, 132, alpha(0xFFE0B0C0, a * (1 - out)), 0.9f);
	}

	private void renderEnd(GuiGraphicsExtractor g) {
		float pt = s.phaseT + (t - s.time);
		float a = ease(pt / 16f);
		g.fill(0, 0, VW, VH, alpha(s.won ? 0xB0100C04 : 0xC0100004, a));
		if (s.won) rays(g, 240, 110, 0xFFD060, a);
		else for (int i = 0; i < 12; i++) {
			int x = (i * 41 + 17) % VW;
			float len = Math.min(1, Math.max(0, (pt - i * 2) / 30f)) * (60 + (i * 23) % 80);
			g.fill(x, 0, x + 2 + i % 3, (int) len, 0xC0600010);
		}
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(240, 100);
		float sc = 1 + (1 - a) * 0.8f;
		pose.scale(sc, sc);
		ctxt(g, s.won ? "勝利" : "敗北……", 0, -14, alpha(s.won ? 0xFFFFD860 : 0xFFFF3040, a), 3.2f);
		pose.popMatrix();
		ctxt(g, s.endReason, 240, 130, alpha(0xFFE8E0D8, a), 1f);
		ctxt(g, s.won ? "扉の呪いが解けていく……" : "扉はかたく閉ざされたまま……", 240, 146, alpha(0xFFB0A8C0, a), 0.85f);
	}
}
