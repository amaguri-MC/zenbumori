package amaguri.zenbumori.ikusei.client;

import amaguri.zenbumori.client.Sfx;
import amaguri.zenbumori.client.game.GameSim;
import amaguri.zenbumori.client.game.GameView;
import amaguri.zenbumori.client.game.In;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** "egg" の見た目：本体の液晶の中で卵を温める。 */
public final class EggView implements GameView {
	private final EggSim sim;
	private int seenSfx;

	public EggView(GameSim sim) {
		this.sim = (EggSim) sim;
		this.seenSfx = this.sim.sfxSeq;
	}

	@Override
	public void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		renderGame(g, font, w, h, partial);
		if (sim.gate.open) {
			amaguri.zenbumori.farm.client.HelpCard.render(g, font, w, h, amaguri.zenbumori.farm.client.HelpPages.of("egg", null), sim.gate.shortMode, sim.gate.t);
		} else {
			amaguri.zenbumori.farm.client.HelpCard.objective(g, font, w, 2, "もくてき：ひだり・みぎ を こうごに れんだして あたためよう（" + Math.min(100, sim.heat * 100 / EggSim.HEAT_MAX) + "%）");
		}
	}

	private void renderGame(GuiGraphicsExtractor g, Font font, int w, int h, float partial) {
		int t = sim.t;
		Lcd.background(g, w, h, t);
		Lcd.help(g, font, w, h, "そうさ", new String[] {"A / ←  ひだりボタン", "D / →  みぎボタン", "Z  まんなかボタン", "", "ひだり みぎ こうごに", "れんだして あたためよう"});
		Lcd l = Lcd.of(w, h);
		l.body(g);
		// 上下の帯（アイコンはまだ消えている）
		l.rect(g, 0, Lcd.TOP - 1, Lcd.COLS, 1, Lcd.GHOST);
		l.rect(g, 0, Lcd.TOP + Lcd.MAT_ROWS, Lcd.COLS, 1, Lcd.GHOST);
		int heat = sim.heat;
		// 卵（あたたまるほど小刻みにゆれる）
		int wob = 0;
		if (sim.phase == EggSim.PHASE_WARM && heat > 150) wob = ((t / 2) % 2 == 0 ? 1 : -1) * (heat > 600 ? 2 : 1);
		int ex = 4 + wob, ey = 2 + (sim.phase == EggSim.PHASE_WARM && sim.pressSeq > 0 && t % 4 < 1 ? 1 : 0);
		if (sim.phase == EggSim.PHASE_WARM) {
			// 熱の波
			for (int i = 0; i < Math.min(4, 1 + heat / 250); i++) {
				int fy = 30 - ((t / 3 + i * 5) % 9);
				l.small(g, 18, 3 + i * 9 + (i % 2), fy, false);
			}
			l.spriteShadow(g, sim.crackStage, ex, ey, false);
			// ゲージ
			l.mat(g, 3, 33, 34, 3, Lcd.DARK);
			l.mat(g, 4, 34, 32, 1, Lcd.BG);
			int fill = 32 * Math.min(heat, EggSim.HEAT_MAX) / EggSim.HEAT_MAX;
			if (fill > 0) l.mat(g, 4, 34, fill, 1, Lcd.DARK);
			l.textCentered(g, font, "あたため", 0, Lcd.DARK, 0.8f);
		} else if (sim.phase == EggSim.PHASE_FLASH) {
			int shake = ((t % 2) == 0 ? 1 : -1) * (sim.phaseT > 20 ? 2 : 1);
			l.spriteShadow(g, 3, ex + shake, ey, false);
			if (sim.phaseT > 14) {
				// ひびから光
				int n = (sim.phaseT - 14) / 3;
				for (int i = 0; i < n && i < 10; i++) {
					int a = (i * 37) % 40;
					l.mat(g, 4 + (a % 32), 4 + ((i * 53) % 28), 1, 3, Lcd.DARK);
				}
			}
			if (sim.phaseT > 30) {
				int a = Math.min(255, (sim.phaseT - 30) * 28);
				l.rect(g, 0, Lcd.TOP, Lcd.COLS, Lcd.MAT_ROWS, (a << 24) | 0xFFFFFF);
			}
		} else {
			int p = sim.phaseT;
			l.spriteShadow(g, 4, 4, 5 + 0, false);
			int hop = p < 12 ? p / 2 : Math.max(0, 6 - (p - 12) / 4);
			l.spriteShadow(g, 5 + (t / 8) % 2, 4, 3 - hop / 2, false);
			if ((t / 4) % 2 == 0) {
				l.small(g, 12, 2, 10, false);
				l.small(g, 12, 30, 12, false);
			}
			l.textCentered(g, font, "うまれた！", 1, Lcd.DARK, 0.9f);
			int a = Math.max(0, 255 - p * 14);
			if (a > 0) l.rect(g, 0, Lcd.TOP, Lcd.COLS, Lcd.MAT_ROWS, (a << 24) | 0xFFFFFF);
		}
		l.glass(g);
		int in = sim.lastInput;
		l.buttons(g, new boolean[] {In.has(in, In.LEFT), In.has(in, In.OK), In.has(in, In.RIGHT)});
	}

	@Override
	public void afterTick() {
		if (sim.sfxSeq == seenSfx) return;
		seenSfx = sim.sfxSeq;
		switch (sim.sfxKind) {
			case 1 -> Sfx.play("minecraft:block.note_block.bit", 0.8f + sim.heat / 800f + (sim.pressSide == 2 ? 0.12f : 0f));
			case 2 -> {
				Sfx.play("minecraft:block.note_block.bell", 1.0f + sim.crackStage * 0.2f);
				Sfx.play("minecraft:block.glass.break", 1.6f);
			}
			case 3 -> Sfx.play("minecraft:entity.player.levelup", 0.8f);
			case 4 -> {
				Sfx.play("minecraft:block.note_block.chime", 1.5f);
				Sfx.play("minecraft:entity.chicken.egg", 1.2f);
			}
			default -> {
			}
		}
	}
}
