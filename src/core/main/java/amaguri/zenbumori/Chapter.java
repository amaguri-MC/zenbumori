package amaguri.zenbumori;

/** 章（この順に進む）。担当は CONTRACT.md の表。 */
public enum Chapter {
	IDLE("待機中"),
	INTRO("はじまり"),
	FARM("ファーミング"),
	IKUSEI("育成"),
	CONFESS("告白"),
	BATTLE("バトル"),
	FPS("ジゲンシンカ"),
	HORROR("呪いの館"),
	MYSTERY("推理"),
	RACE("逃走レース"),
	FIGHT("格闘"),
	CREDITS("エンドロール"),
	END("おしまい");

	public final String jaName;

	Chapter(String jaName) {
		this.jaName = jaName;
	}

	public Chapter next() {
		return this == END ? END : values()[ordinal() + 1];
	}

	public static Chapter byName(String s) {
		for (Chapter c : values()) if (c.name().equalsIgnoreCase(s)) return c;
		return null;
	}
}
