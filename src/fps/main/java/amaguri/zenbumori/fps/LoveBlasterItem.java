package amaguri.zenbumori.fps;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** ラブブラスター。右クリック（押しっぱなしで連射）で撃つ。判定は全部サーバー（FpsGame.shoot）。 */
public class LoveBlasterItem extends Item {
	public LoveBlasterItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level instanceof ServerLevel && player instanceof ServerPlayer sp) FpsGame.shoot(sp);
		return InteractionResult.SUCCESS;
	}
}
