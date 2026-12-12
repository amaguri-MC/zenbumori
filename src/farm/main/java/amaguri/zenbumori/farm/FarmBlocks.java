package amaguri.zenbumori.farm;

import amaguri.zenbumori.Zenbumori;
import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** farm のブロック：耕した土・作物（4 種 × 4 段階）・卵・孵卵器。 */
public final class FarmBlocks {
	public static final Block SOIL = reg("farm_soil", FarmSoilBlock::new,
		BlockBehaviour.Properties.of().strength(0.6F).sound(SoundType.GRAVEL).noLootTable());
	public static final Block CROP = reg("farm_crop", FarmCropBlock::new,
		BlockBehaviour.Properties.of().instabreak().sound(SoundType.CROP).noCollision().noOcclusion().noLootTable());
	public static final Block EGG = reg("farm_egg", FarmEggBlock::new,
		BlockBehaviour.Properties.of().strength(0.5F).sound(SoundType.STONE).noOcclusion().noLootTable().lightLevel(s -> 7));
	public static final Block INCUBATOR = reg("farm_incubator", FarmIncubatorBlock::new,
		BlockBehaviour.Properties.of().strength(2.0F).sound(SoundType.WOOD).noOcclusion().noLootTable().lightLevel(s -> 9));

	private FarmBlocks() {}

	private static Block reg(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Zenbumori.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
	}

	/** クラスを読み込んで登録を走らせる。 */
	public static void init() {}
}
