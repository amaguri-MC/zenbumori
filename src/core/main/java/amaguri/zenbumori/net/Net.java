package amaguri.zenbumori.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/** 通信の型登録（中核の分）。担当が自分の payload を足すときは自分の Init で同じように登録する。 */
public final class Net {
	private Net() {}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(OpenGamePayload.TYPE, OpenGamePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CloseGamePayload.TYPE, CloseGamePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(RepChangePayload.TYPE, RepChangePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StatePayload.TYPE, StatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TelopPayload.TYPE, TelopPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(EffectPayload.TYPE, EffectPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PromptPayload.TYPE, PromptPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GameInputPayload.TYPE, GameInputPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GameResultPayload.TYPE, GameResultPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PromptResultPayload.TYPE, PromptResultPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GameInputPayload.TYPE, GameInputPayload.CODEC);
	}
}
