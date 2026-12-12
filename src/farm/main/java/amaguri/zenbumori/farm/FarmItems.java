package amaguri.zenbumori.farm;

import amaguri.zenbumori.Zenbumori;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

/** farm のアイテム：クワ・じょうろ・種 4 種・作物 4 種・卵。 */
public final class FarmItems {
	private static final List<Item> ALL = new ArrayList<>();

	public static final Item HOE = reg("farm_hoe", "自作のクワ", 1, Rarity.COMMON);
	public static final Item WATERING_CAN = reg("farm_watering_can", "じょうろ", 1, Rarity.COMMON);
	public static final Item[] SEEDS = new Item[4];
	public static final Item[] CROPS = new Item[4];
	public static final Item EGG = reg("farm_egg", "ふしぎな卵", 1, Rarity.EPIC);

	static {
		String[] names = FarmRules.KIND_NAMES;
		for (int i = 0; i < 4; i++) {
			SEEDS[i] = reg("farm_" + FarmRules.KIND_IDS[i] + "_seeds", names[i] + "のたね", 64, Rarity.COMMON);
			CROPS[i] = reg("farm_" + FarmRules.KIND_IDS[i], names[i], 64, Rarity.UNCOMMON);
		}
	}

	private FarmItems() {}

	private static Item reg(String name, String ja, int stack, Rarity rarity) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Zenbumori.id(name));
		Item item = new Item(new Item.Properties().setId(key).stacksTo(stack).rarity(rarity)
			.component(DataComponents.ITEM_NAME, Component.literal(ja))
			.component(DataComponents.CUSTOM_NAME, Component.literal(ja).withStyle(st -> st.withItalic(false))));
		ALL.add(item);
		return Registry.register(BuiltInRegistries.ITEM, key, item);
	}

	/** クラスを読み込んで登録を走らせる。 */
	public static void init() {}

	public static boolean isFarmItem(ItemStack s) {
		return !s.isEmpty() && ALL.contains(s.getItem());
	}

	/** 種の番号（種でなければ -1）。 */
	public static int seedKind(ItemStack s) {
		if (s.isEmpty()) return -1;
		for (int i = 0; i < 4; i++) if (s.getItem() == SEEDS[i]) return i;
		return -1;
	}

	public static int cropKind(ItemStack s) {
		if (s.isEmpty()) return -1;
		for (int i = 0; i < 4; i++) if (s.getItem() == CROPS[i]) return i;
		return -1;
	}

	/** 手に持たせる道具一式（ホットバー 0〜5 に入れる）。 */
	public static void giveKit(Player p) {
		Inventory inv = p.getInventory();
		inv.setItem(0, new ItemStack(HOE));
		inv.setItem(1, new ItemStack(WATERING_CAN));
		for (int i = 0; i < 4; i++) inv.setItem(2 + i, new ItemStack(SEEDS[i], 64));
	}

	public static boolean hasKit(Player p) {
		Inventory inv = p.getInventory();
		return inv.getItem(0).getItem() == HOE && inv.getItem(1).getItem() == WATERING_CAN;
	}

	/** farm のアイテムを全部取り上げる（exit・途中参加の掃除）。取り上げた数を返す。 */
	public static int stripAll(Player p) {
		Inventory inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (isFarmItem(inv.getItem(i))) {
				inv.setItem(i, ItemStack.EMPTY);
				n++;
			}
		}
		return n;
	}

	/** 持っている卵の数。 */
	public static boolean hasEgg(Player p) {
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() == EGG) return true;
		return false;
	}

	/** 持っている作物を種類別に数える。 */
	public static int[] countCrops(Player p) {
		int[] c = new int[4];
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			int k = cropKind(inv.getItem(i));
			if (k >= 0) c[k] += inv.getItem(i).getCount();
		}
		return c;
	}

	/** 作物を全部取り上げる。 */
	public static void removeCrops(Player p) {
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (cropKind(inv.getItem(i)) >= 0) inv.setItem(i, ItemStack.EMPTY);
	}

	public static void removeEgg(Player p) {
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() == EGG) inv.setItem(i, ItemStack.EMPTY);
	}
}
