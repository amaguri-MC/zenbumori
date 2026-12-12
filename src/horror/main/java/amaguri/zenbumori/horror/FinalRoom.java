package amaguri.zenbumori.horror;

import amaguri.zenbumori.Stage;
import net.minecraft.world.phys.Vec3;

/** 最後の部屋（扉の向こう）の箱。館の相対座標で x 248..293, z -19..19。 */
public final class FinalRoom {
	private FinalRoom() {
	}

	/** 点 p が最後の部屋の中か（扉の位置を越えたか）。地点が無ければ false。 */
	public static boolean contains(Vec3 p) {
		if (!Stage.hasPoint("mansion.final_door") || !Stage.hasPoint("mansion.final_spawn")) return false;
		Vec3 d = Stage.point("mansion.final_door").pos();
		Vec3 f = Stage.point("mansion.final_spawn").pos();
		// 扉は x=246,247 の 2 列。その東（d.x + 1.5 = 248.0）から部屋
		return p.x >= d.x + 1.5 && p.x <= f.x + 46 && Math.abs(p.z - f.z) <= 20 && Math.abs(p.y - f.y) <= 8;
	}
}
