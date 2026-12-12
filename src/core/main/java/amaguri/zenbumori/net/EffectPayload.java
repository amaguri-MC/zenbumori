package amaguri.zenbumori.net;

import amaguri.zenbumori.Zenbumori;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: 画面効果（ClientEffects に登録された id）。 */
public record EffectPayload(String id, String args) implements CustomPacketPayload {
	public static final Type<EffectPayload> TYPE = new Type<>(Zenbumori.id("effect"));
	public static final StreamCodec<RegistryFriendlyByteBuf, EffectPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.STRING_UTF8, EffectPayload::id,
		ByteBufCodecs.STRING_UTF8, EffectPayload::args,
		EffectPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
