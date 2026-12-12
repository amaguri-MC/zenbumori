package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 進行の状態（章・ヒロインの名前・代表者・目標）。 */
public record StatePayload(String chapter, String heroineName, String rep, String objective) implements CustomPacketPayload {
	public static final Type<StatePayload> TYPE = new Type<>(Zenbumori.id("state"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.STRING_UTF8, StatePayload::chapter,
		ByteBufCodecs.STRING_UTF8, StatePayload::heroineName,
		ByteBufCodecs.STRING_UTF8, StatePayload::rep,
		ByteBufCodecs.STRING_UTF8, StatePayload::objective,
		StatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
