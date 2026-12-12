package amaguri.zenbumori.farm;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 行商人ガランが置いていく孵卵器（farm.incubator）。卵を持って右クリックすると置いて、IKUSEI へ。 */
public class FarmIncubatorBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

	public FarmIncubatorBlock(Properties props) {
		super(props);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (player instanceof ServerPlayer sp) FarmLogic.onIncubatorClick(sp);
		return InteractionResult.SUCCESS_SERVER;
	}
}
