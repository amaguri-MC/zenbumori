package amaguri.zenbumori.client;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.resources.Identifier;

/**
 * 登場人物の skin の名前 → テクスチャの解決を担当が足せる仕組み。
 * 例：chameleon が "paint:" を登録して、塗った体の動的テクスチャを返す。
 * ActorRenderer は最初に resolve を呼び、null なら自分の規則（player: と textures/entity/actor/）で決める。
 */
public final class ActorSkins {
	private static final Map<String, Function<String, Identifier>> RESOLVERS = new LinkedHashMap<>();

	private ActorSkins() {}

	/** prefix で始まる skin（例 "paint:"）を f で解決する。f には skin の文字列全体が渡る。 */
	public static void register(String prefix, Function<String, Identifier> f) {
		RESOLVERS.put(prefix, f);
	}

	public static Identifier resolve(String skin) {
		if (skin == null) return null;
		for (Map.Entry<String, Function<String, Identifier>> e : RESOLVERS.entrySet()) {
			if (skin.startsWith(e.getKey())) {
				Identifier id = e.getValue().apply(skin);
				if (id != null) return id;
			}
		}
		return null;
	}
}
