package amaguri.zenbumori.farm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 作物（カブ・トマト・ナス・スイカ）。age 0〜3、水やり済み（wet）だと約 40 秒で育ち切る。育ち切ったら右クリックで収穫。 */
public class FarmCropBlock extends Block {
	public enum Kind implements StringRepresentable {
		TURNIP("turnip"), TOMATO("tomato"), EGGPLANT("eggplant"), MELON("melon");

		private final String id;

		Kind(String id) {
			this.id = id;
		}

		@Override
		public String getSerializedName() {
			return id;
		}
	}

	public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
	public static final IntegerProperty AGE = IntegerProperty.create("age", 0, FarmRules.MAX_AGE);
	public static final BooleanProperty WET = BooleanProperty.create("wet");
	private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 12, 14);

	public FarmCropBlock(Properties props) {
		super(props);
		this.registerDefaultState(this.stateDefinition.any().setValue(KIND, Kind.TURNIP).setValue(AGE, 0).setValue(WET, false));
	}

	public static BlockState make(int kind, int age, boolean wet) {
		return FarmBlocks.CROP.defaultBlockState().setValue(KIND, Kind.values()[kind]).setValue(AGE, age).setValue(WET, wet);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(KIND, AGE, WET);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPE;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (level instanceof ServerLevel sl && state.getValue(WET) && state.getValue(AGE) < FarmRules.MAX_AGE) {
			sl.scheduleTick(pos, this, FarmRules.STAGE_TICKS);
		}
	}

	/** 水やり済みなら 1 段階ずつ育つ（STAGE_TICKS ごと）。 */
	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int age = state.getValue(AGE);
		int next = FarmRules.nextAge(age, state.getValue(WET));
		if (next == age) return;
		level.setBlock(pos, state.setValue(AGE, next), 3);
		double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
		if (next >= FarmRules.MAX_AGE) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 6, 0.3, 0.3, 0.3, 0.0);
			level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6F, 1.5F);
		} else {
			level.sendParticles(ParticleTypes.COMPOSTER, x, y, z, 2, 0.25, 0.2, 0.25, 0.0);
			level.scheduleTick(pos, this, FarmRules.STAGE_TICKS);
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl) {
			if (state.getValue(AGE) >= FarmRules.MAX_AGE) Farming.harvest(sp, sl, pos);
			else sp.sendOverlayMessage(net.minecraft.network.chat.Component.literal(state.getValue(WET) ? "まだ育っている途中だよ" : "水をあげると育つよ（じょうろ）"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}
}
