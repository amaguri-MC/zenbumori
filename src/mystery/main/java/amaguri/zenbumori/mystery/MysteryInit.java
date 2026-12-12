package amaguri.zenbumori.mystery;

import amaguri.zenbumori.Actors;
import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

/** 担当: mystery。入口（シグネチャは変えない）。 */
public final class MysteryInit {
	private MysteryInit() {}

	public static void init() {
		Director.register(Chapter.MYSTERY, new MysteryLogic());
		// 人物（探偵・助手・出荷係・行商人・分身）を右クリック。tag は全部 "mystery." で始まる
		Actors.onClick("mystery.", MysteryLogic::onActorClick);
		// 証拠の台（Interaction 実体）を右クリック
		UseEntityCallback.EVENT.register(MysteryLogic::onUseEntity);
	}
}
