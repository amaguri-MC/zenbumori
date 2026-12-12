package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 両方向: 入力。fromTick 番目から inputs の長さ分（1tick 1バイト）。 */
public record GameInputPayload(int session, int fromTick, byte[] inputs) implements CustomPacketPayload {
	public static final Type<GameInputPayload> TYPE = new Type<>(Zenbumori.id("game_input"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GameInputPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, GameInputPayload::session,
		ByteBufCodecs.VAR_INT, GameInputPayload::fromTick,
		ByteBufCodecs.BYTE_ARRAY, GameInputPayload::inputs,
		GameInputPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
