package amaguri.zenbumori.fps;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/** FPS 章のアイテム。 */
public final class FpsItems {
	public static final ResourceKey<Item> BLASTER_KEY = ResourceKey.create(Registries.ITEM, Zenbumori.id("fps_love_blaster"));
	/** ラブブラスター。 */
	public static final Item BLASTER = Registry.register(BuiltInRegistries.ITEM, BLASTER_KEY,
		new LoveBlasterItem(new Item.Properties().setId(BLASTER_KEY).stacksTo(1)
			.component(DataComponents.ITEM_NAME, Component.literal("ラブブラスター"))));

	private FpsItems() {}

	/** クラスを読み込んで登録を走らせる。 */
	public static void init() {}
}
