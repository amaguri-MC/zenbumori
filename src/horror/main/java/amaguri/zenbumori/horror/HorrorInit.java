package amaguri.zenbumori.horror;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;

/** 担当: horror。入口（シグネチャは変えない）。 */
public final class HorrorInit {
	private HorrorInit() {}

	public static void init() {
		Director.register(Chapter.HORROR, new HorrorLogic());
		CloneFollow.init();
		// お札（Interaction 実体）の右クリック
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			HorrorLogic l = HorrorLogic.active;
			if (l == null || hand != InteractionHand.MAIN_HAND || level.isClientSide()) return InteractionResult.PASS;
			if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
			return l.onUse(sp, entity);
		});
	}
}
