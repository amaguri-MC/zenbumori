package amaguri.zenbumori.chameleon;

import amaguri.zenbumori.Zenbumori;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 擬態かくれんぼの通信。 */
public final class ChameleonNet {
	private ChameleonNet() {}

	/** C2S: 自分の体の塗りの差分（PaintCodec）。 */
	public record PaintUp(byte[] data) implements CustomPacketPayload {
		public static final Type<PaintUp> TYPE = new Type<>(Zenbumori.id("chameleon_paint_up"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PaintUp> CODEC = StreamCodec.composite(
			ByteBufCodecs.BYTE_ARRAY, PaintUp::data, PaintUp::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** C2S: 操作（0〜3 = ポーズ、10 = 次のポーズ、20/21 = お絵描き画面を開いた/閉じた、30 = 遊び方を閉じた）。 */
	public record Action(int action) implements CustomPacketPayload {
		public static final Type<Action> TYPE = new Type<>(Zenbumori.id("chameleon_action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Action::action, Action::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** S2C: だれかの体の塗り（owner = UUID 文字列、full = 真っ白からの全量か、差分か）。 */
	public record PaintDown(String owner, boolean full, byte[] data) implements CustomPacketPayload {
		public static final Type<PaintDown> TYPE = new Type<>(Zenbumori.id("chameleon_paint_down"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PaintDown> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, PaintDown::owner,
			ByteBufCodecs.BOOL, PaintDown::full,
			ByteBufCodecs.BYTE_ARRAY, PaintDown::data,
			PaintDown::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * S2C: 進行。phase 0 なし・1 前口上・2 準備・3 鬼・4 結果。left/total は残り tick と全体。
	 * meter = 自分の見つかりそう度 0〜100（-1 = 隠れていない・見つかった、-2 = 準備中で遊び方を読んでいる人を待っている）、seen = 今まさに霊に見られている。
	 * alive/hiders = 残り人数/全員。board = 結果発表の表（1 行 1 人「名前\t見落とされた回数\t見つかった順(0=逃げ切り)\t見つかった時の残り秒」）。
	 */
	public record State(int phase, int left, int total, int meter, boolean seen, int alive, int hiders, int pose, String board) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(Zenbumori.id("chameleon_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, State::phase,
			ByteBufCodecs.VAR_INT, State::left,
			ByteBufCodecs.VAR_INT, State::total,
			ByteBufCodecs.VAR_INT, State::meter,
			ByteBufCodecs.BOOL, State::seen,
			ByteBufCodecs.VAR_INT, State::alive,
			ByteBufCodecs.VAR_INT, State::hiders,
			ByteBufCodecs.VAR_INT, State::pose,
			ByteBufCodecs.STRING_UTF8, State::board,
			State::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(PaintUp.TYPE, PaintUp.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PaintDown.TYPE, PaintDown.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
	}
}
