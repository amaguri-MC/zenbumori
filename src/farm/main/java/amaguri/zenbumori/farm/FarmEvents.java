package amaguri.zenbumori.farm;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.Stage;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/** 右クリックの割り込み（道具・出荷箱・選果台）。アドベンチャーでも動くよう Fabric の UseBlockCallback で処理する。 */
final class FarmEvents {
	private FarmEvents() {}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel lv)) return InteractionResult.PASS;
			MinecraftServer s = lv.getServer();
			if (Director.chapter(s) != Chapter.FARM || lv != Stage.level(s)) return InteractionResult.PASS;
			BlockPos pos = hit.getBlockPos();
			if (near(pos, "farm.shipping_box")) {
				FarmLogic.ship(sp);
				return InteractionResult.SUCCESS_SERVER;
			}
			if (near(pos, "farm.suika_table")) {
				FarmLogic.openSuika(sp);
				return InteractionResult.SUCCESS_SERVER;
			}
			return tool(sp, lv, pos);
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
			MinecraftServer s = sp.level().getServer();
			if (Director.chapter(s) != Chapter.FARM) return InteractionResult.PASS;
			return FarmAnimals.interact(sp, entity, FarmLogic.today()) ? InteractionResult.SUCCESS_SERVER : InteractionResult.PASS;
		});
		// 他の章で farm のアイテムを持ち越さない（FARM の途中で抜けた人が戻ってきた時など）
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> {
			ServerPlayer p = handler.getPlayer();
			if (Director.chapter(server) != Chapter.FARM) FarmItems.stripAll(p);
		}));
	}

	/** 地点（ブロック）のそば（横 ±1・縦 ±2）か。 */
	static boolean near(BlockPos pos, String point) {
		BlockPos b = Stage.point(point).block();
		return Math.abs(pos.getX() - b.getX()) <= 1 && Math.abs(pos.getZ() - b.getZ()) <= 1 && Math.abs(pos.getY() - b.getY()) <= 2;
	}

	private static InteractionResult tool(ServerPlayer sp, ServerLevel lv, BlockPos pos) {
		Item held = sp.getMainHandItem().getItem();
		BlockState st = lv.getBlockState(pos);
		boolean crop = Farming.isCrop(st);
		BlockPos base = crop ? pos.below() : pos;
		if (held == FarmItems.HOE) {
			FarmHints.once(sp, "hoe", "クワ：土を右クリックで 3×3 をまとめて耕す。耕した土に種をまこう（Shift+右クリックで元に戻せる）");
			if (sp.isShiftKeyDown() && (Farming.isSoil(lv.getBlockState(base)) || crop)) {
				Farming.dig(lv, base);
				return InteractionResult.SUCCESS_SERVER;
			}
			if (crop) return InteractionResult.PASS; // 育ち切っていれば作物ブロック側で収穫
			if (Farming.isSoil(st)) {
				sp.sendOverlayMessage(Component.literal("もう耕してあるよ（種をまこう）"));
			} else if (Farming.till(lv, pos) == 0) {
				sp.sendOverlayMessage(Component.literal("ここは耕せないよ（畑の区画の土を耕そう）"));
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		if (held == FarmItems.WATERING_CAN) {
			FarmHints.once(sp, "can", "じょうろ：種をまいた土に右クリックで水をやる。水をやると約40秒で育つよ（収穫したら土は乾く）");
			if (!Farming.isSoil(lv.getBlockState(base))) {
				sp.sendOverlayMessage(Component.literal("耕した土に水をかけよう"));
			} else {
				Farming.water(lv, base);
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		int seed = FarmItems.seedKind(sp.getMainHandItem());
		if (seed >= 0) {
			FarmHints.once(sp, "seed", "種：耕した土に右クリックでまける。まいたら、じょうろで水をやろう");
			if (crop) return InteractionResult.PASS;
			if (!Farming.isSoil(st)) {
				sp.sendOverlayMessage(Component.literal("耕した土に種をまこう（クワで耕す）"));
			} else if (Farming.plant(lv, pos, seed) == 0) {
				sp.sendOverlayMessage(Component.literal("もう植わっているよ"));
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		return InteractionResult.PASS;
	}
}
