package amaguri.zenbumori.farm;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** 耕した土。水やり済み（wet）だと濃い色になり、上の作物が育つ。 */
public class FarmSoilBlock extends Block {
	public static final BooleanProperty WET = BooleanProperty.create("wet");

	public FarmSoilBlock(Properties props) {
		super(props);
		this.registerDefaultState(this.stateDefinition.any().setValue(WET, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(WET);
	}
}
