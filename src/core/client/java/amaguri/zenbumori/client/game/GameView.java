package amaguri.zenbumori.client.game;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 画面ゲームの見た目（クライアント）。状態は GameSim から読むだけで、書き換えない。 */
public interface GameView {
	/** w,h は GUI 座標の画面の広さ。partial は tick 間の補間（0〜1）。 */
	void render(GuiGraphicsExtractor g, Font font, int w, int h, float partial);

	/** sim が 1 tick 進んだ直後（効果音を鳴らす等）。観戦者の追いつき中は呼ばれない。 */
	default void afterTick() {}

	/** 閉じる時（動的テクスチャの解放等）。 */
	default void close() {}
}
