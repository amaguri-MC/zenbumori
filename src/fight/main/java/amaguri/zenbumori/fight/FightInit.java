package amaguri.zenbumori.fight;

import amaguri.zenbumori.Chapter;
import amaguri.zenbumori.ChapterLogic;
import amaguri.zenbumori.Director;
import amaguri.zenbumori.ScreenGames;
import amaguri.zenbumori.Stage;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** 担当: fight。FIGHT（格闘）・CREDITS（弾幕エンドロール）・END（エピローグ）の進行。 */
public final class FightInit {
	/** 負けた回数（flag）。敵の強さに効く（0 回目はほぼ負ける強さ）。 */
	public static final String TRIES = "fight.tries";

	private FightInit() {}

	public static void init() {
		Director.register(Chapter.FIGHT, new FightLogic());
		Director.register(Chapter.CREDITS, new CreditsLogic());
		Director.register(Chapter.END, new EndLogic());
	}

	/** みんなを画面ゲームの間の立ち位置へ。 */
	static void gather(MinecraftServer s) {
		Director.setGameModeAll(s, GameType.ADVENTURE);
		Stage.tpAll(s, "track.watch");
	}

	static void gatherOne(ServerPlayer p) {
		p.setGameMode(GameType.ADVENTURE);
		Stage.tp(p, "track.watch");
	}

	/** ---- FIGHT ---- */
	static final class FightLogic implements ChapterLogic {
		private int stage; // 0=待つ 1=格闘中 2=勝った（進む待ち） 3=負けた（やり直し待ち）
		private long at;

		@Override
		public void enter(MinecraftServer s) {
			stage = 0;
			at = 0;
			// fight.tries は章に入り直しても 0 に戻さない（END で消す）
			gather(s);
			Director.objective(s, "巨大化したチビを倒せ！　2ラウンド先取で勝ち（99秒・時間切れは体力が多いほう）");
			Director.telop(s, "FIGHT", "巨大化したチビが暴れだした！", 0xFF5040, 50);
		}

		@Override
		public void tick(MinecraftServer s) {
			long now = Director.chapterTicks();
			switch (stage) {
				case 0 -> {
					if (now >= 100 && !Director.party(s).isEmpty()) {
						start(s);
						stage = 1;
					}
				}
				case 2 -> {
					if (now >= at) Director.advance(s);
				}
				case 3 -> {
					if (now >= at) {
						start(s);
						stage = 1;
					}
				}
				default -> {}
			}
		}

		private void start(MinecraftServer s) {
			ServerPlayer rep = Director.rep(s);
			Map<String, String> a = new LinkedHashMap<>();
			a.put("skin", rep == null ? "" : rep.getUUID().toString());
			int tr = Director.flag(s, TRIES);
			a.put("tries", Integer.toString(tr));
			a.put("help", tr > 0 ? "short" : "1");
			a.put("name", Director.heroineName(s));
			ScreenGames.start(s, "fight", a, r -> done(s, r));
		}

		private void done(MinecraftServer s, String result) {
			if (Director.chapter(s) != Chapter.FIGHT) return;
			if ("lose".equals(result)) {
				int n = Director.addFlag(s, TRIES, 1);
				Director.telop(s, "コンティニュー？", "もう一度、挑戦しよう！（" + n + "回目）", 0x80A0FF, 50);
				at = Director.chapterTicks() + 60;
				stage = 3;
			} else {
				Director.telop(s, "勝った！", "チビが元の大きさに戻っていく……", 0xFFE060, 70);
				Director.objective(s, "");
				at = Director.chapterTicks() + 80;
				stage = 2;
			}
		}

		@Override
		public void join(ServerPlayer p) {
			gatherOne(p);
		}

		@Override
		public void exit(MinecraftServer s) {
			stage = 0;
		}
	}

	/** ---- CREDITS ---- */
	static final class CreditsLogic implements ChapterLogic {
		private int stage; // 0=待つ 1=遊び中 2=終わり待ち
		private long at;

		@Override
		public void enter(MinecraftServer s) {
			stage = 0;
			gather(s);
			Director.objective(s, "エンドロールを見届けよう：弾をよけて、敵を撃ち落とせ！");
			Director.telop(s, "STAFF ROLL", "エンドロール", 0xFFD070, 50);
		}

		@Override
		public void tick(MinecraftServer s) {
			long now = Director.chapterTicks();
			if (stage == 0 && now >= 50 && !Director.party(s).isEmpty()) {
				ServerPlayer rep = Director.rep(s);
				Map<String, String> a = new LinkedHashMap<>();
				a.put("name", Director.heroineName(s));
				a.put("help", "1");
				a.put("player", rep == null ? "あなた" : rep.getName().getString());
				ScreenGames.start(s, "shmup", a, r -> {
					if (Director.chapter(s) != Chapter.CREDITS) return;
					at = Director.chapterTicks() + 60;
					stage = 2;
				});
				stage = 1;
			} else if (stage == 2 && now >= at) {
				Director.advance(s);
			}
		}

		@Override
		public void join(ServerPlayer p) {
			gatherOne(p);
		}

		@Override
		public void exit(MinecraftServer s) {
			stage = 0;
		}
	}

	/** 2 周目に持ち越すと困る flag・text（Director に消す関数が無いので 0 / 空にする）。 */
	static final String[] RUN_FLAGS = {
		"race.tries", "race.won",
		"card.tries", "card.opened", "card.pack_seed",
		TRIES,
		"horror.keep", "horror.boxes", "horror.clones", "horror.clones_seen",
		"mystery.done", "mystery.ev", "mystery.talk",
		"farm.gold", "farm.golden", "farm.phase",
		"ikusei.bond",
		"story.battle_lose", "story.confess_choice",
	};
	static final String[] RUN_TEXTS = {"horror.gate_log", "horror.lights", "ikusei.dish"};

	static void clearRunFlags(MinecraftServer s) {
		for (String k : RUN_FLAGS) Director.setFlag(s, k, 0);
		for (String k : RUN_TEXTS) Director.setText(s, k, "");
	}

	/** ---- END ---- */
	static final class EndLogic implements ChapterLogic {
		private int stage; // 0=待つ 1=ノベル中 2=おしまい表示中
		private long at;

		@Override
		public void enter(MinecraftServer s) {
			stage = 0;
			gather(s);
			Director.objective(s, "");
		}

		@Override
		public void tick(MinecraftServer s) {
			long now = Director.chapterTicks();
			if (stage == 0 && now >= 30 && !Director.party(s).isEmpty()) {
				stage = 1;
				ScreenGames.novel(s, "story_ending", null, r -> {
					if (Director.chapter(s) != Chapter.END) return;
					Director.telop(s, "おしまい", "ご遊戯ありがとうございました", 0xFFE060, 180);
					Director.setGameModeAll(s, GameType.ADVENTURE);
					Stage.tpAll(s, "farm.spawn");
					at = Director.chapterTicks() + 220;
					stage = 2;
				});
			} else if (stage == 2 && now >= at) {
				// もう一度遊べるように、章をまたぐ flag を全部消してから待機へ戻す
				clearRunFlags(s);
				Director.goTo(s, Chapter.IDLE);
			}
		}

		@Override
		public void join(ServerPlayer p) {
			if (stage == 2) {
				p.setGameMode(GameType.ADVENTURE);
				Stage.tp(p, "farm.spawn");
			} else gatherOne(p);
		}

		@Override
		public void exit(MinecraftServer s) {
			stage = 0;
		}
	}
}
